package com.watchbridge

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.watchbridge.data.AppDatabase
import com.watchbridge.data.MessageEntity
import com.watchbridge.data.MessageRepository
import com.watchbridge.data.memory.MemoryRepository
import com.watchbridge.orchestrator.MemoryManager
import com.watchbridge.orchestrator.OrchestratorEngine
import com.watchbridge.settings.SettingsManager
import com.watchbridge.tools.ToolRegistryFactory
import com.watchbridge.ui.MessagesActivity
import com.watchbridge.workers.AsyncTaskManager
import com.watchbridge.workers.SchedulerManager
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

class WatchBridgeService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var messageRepository: MessageRepository
    private lateinit var orchestratorEngine: OrchestratorEngine
    private lateinit var asyncTaskManager: AsyncTaskManager
    private lateinit var schedulerManager: SchedulerManager
    private var server: io.ktor.server.engine.ApplicationEngine? = null
    private var wakeLock: PowerManager.WakeLock? = null

    companion object {
        private const val TAG = "WatchBridgeService"
        const val CHANNEL_ID = "watch_bridge_channel_v2"
        const val NOTIFICATION_ID = 1
        const val NEW_MESSAGE_CHANNEL_ID = "new_message_channel_v2"
        const val SERVER_PORT = 8080
        const val ACTION_REPLY = "com.watchbridge.ACTION_REPLY"
        const val KEY_TEXT_REPLY = "key_text_reply"
        /** WakeLock timeout — renewed on every incoming request */
        private const val WAKELOCK_TIMEOUT_MS = 30L * 60 * 1000  // 30 minutes
        /** Restart delay when service is killed */
        private const val RESTART_DELAY_MS = 5_000L
    }

    override fun onCreate() {
        super.onCreate()
        val database = AppDatabase.getDatabase(this)
        messageRepository = MessageRepository(database.messageDao())

        // Initialize async infrastructure
        asyncTaskManager = AsyncTaskManager()
        schedulerManager = SchedulerManager(applicationContext)

        // Initialize Orchestrator
        val memoryRepository = MemoryRepository(database.memoryDao())
        val settingsManager = SettingsManager(this)
        val memoryManager = MemoryManager(memoryRepository)
        val toolRegistry = ToolRegistryFactory.create(
            asyncTaskManager = asyncTaskManager,
            schedulerManager = schedulerManager,
            settingsProvider = { settingsManager.getSettings() }
        )

        orchestratorEngine = OrchestratorEngine(
            appContext = applicationContext,
            settingsManager = settingsManager,
            memoryManager = memoryManager,
            toolRegistry = toolRegistry,
            asyncTaskManager = asyncTaskManager,
            schedulerManager = schedulerManager
        )

        createNotificationChannels()
        startServer()

        val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WatchBridge::WakeLock")
        refreshWakeLock()
        Log.i(TAG, "Service created, WakeLock acquired with ${WAKELOCK_TIMEOUT_MS / 60000}min timeout")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_REPLY) {
            val remoteInput = androidx.core.app.RemoteInput.getResultsFromIntent(intent)
            val replyText = remoteInput?.getCharSequence(KEY_TEXT_REPLY)?.toString()

            if (!replyText.isNullOrBlank()) {
                serviceScope.launch {
                    val result = orchestratorEngine.processCommand(replyText)
                    showOrchestratorNotification(result.response)
                }
            }
        }

        val notification = createForegroundNotification()
        startForeground(NOTIFICATION_ID, notification)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Called when the user swipes the app away from Recents.
     * START_STICKY alone is unreliable on many ROMs — explicitly restart.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        Log.w(TAG, "onTaskRemoved — scheduling self-restart")
        scheduleRestart()
    }

    override fun onDestroy() {
        Log.w(TAG, "onDestroy — scheduling self-restart")
        server?.stop(1000, 2000)
        wakeLock?.let { if (it.isHeld) it.release() }
        scheduleRestart()
        super.onDestroy()
    }

    /**
     * Refresh the WakeLock for another [WAKELOCK_TIMEOUT_MS] window.
     * Called on every incoming HTTP request to keep the service alive
     * while it is actively handling watch messages.
     */
    private fun refreshWakeLock() {
        wakeLock?.let { wl ->
            if (wl.isHeld) wl.release()
            wl.acquire(WAKELOCK_TIMEOUT_MS)
        }
    }

    /**
     * Schedule a service restart via AlarmManager.
     * Works even when Android kills the process.
     */
    private fun scheduleRestart() {
        try {
            val restartIntent = Intent(this, WatchBridgeService::class.java)
            val pendingIntent = PendingIntent.getService(
                this, 0, restartIntent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
            )
            val alarmManager = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + RESTART_DELAY_MS,
                pendingIntent
            )
            Log.i(TAG, "Restart alarm scheduled in ${RESTART_DELAY_MS}ms")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule restart alarm", e)
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Watch Bridge Status",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Background service for watch bridge"
            }

            val newMessageChannel = NotificationChannel(
                NEW_MESSAGE_CHANNEL_ID,
                "New Messages",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Notifications for new messages from watch"
            }

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
            notificationManager.createNotificationChannel(newMessageChannel)
        }
    }

    private fun createForegroundNotification(): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MessagesActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Watch Bridge")
            .setContentText("Listening for watch messages on port $SERVER_PORT")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun startServer() {
        server = embeddedServer(Netty, port = SERVER_PORT, configure = {
            // LLM calls + tool rounds can take 30-60s
            responseWriteTimeoutSeconds = 120
            requestReadTimeoutSeconds = 30
        }) {
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                })
            }
            install(CORS) {
                anyHost()
            }

            routing {
                post("/api/messages") {
                    try {
                        val payload = call.receive<JsonObject>()

                        val message = MessageEntity(
                            message = payload["message"]?.jsonPrimitive?.content ?: "",
                            hasPrefix = payload["hasPrefix"]?.jsonPrimitive?.boolean ?: false,
                            prefixId = payload["prefixId"]?.jsonPrimitive?.content,
                            timestamp = payload["timestamp"]?.jsonPrimitive?.long
                                ?: System.currentTimeMillis(),
                            deviceId = payload["deviceId"]?.jsonPrimitive?.content ?: "unknown"
                        )

                        serviceScope.launch {
                            refreshWakeLock()
                            messageRepository.insert(message)
                            // Also process via Orchestrator so it appears in ChatActivity history
                            if (message.message.isNotBlank()) {
                                val result = orchestratorEngine.processCommand(message.message)
                                showOrchestratorNotification(result.response)
                            }
                        }

                        call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
                    } catch (e: Exception) {
                        call.respond(
                            HttpStatusCode.BadRequest,
                            mapOf("error" to (e.message ?: "Unknown error"))
                        )
                    }
                }
                post("/api/command") {
                    try {
                        refreshWakeLock()
                        val payload = call.receive<JsonObject>()
                        val command = payload["command"]?.jsonPrimitive?.content
                            ?: payload["message"]?.jsonPrimitive?.content
                            ?: ""

                        if (command.isBlank()) {
                            call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Empty command"))
                            return@post
                        }

                        val result = orchestratorEngine.processCommand(command)
                        showOrchestratorNotification(result.response)

                        call.respond(HttpStatusCode.OK, mapOf(
                            "response" to result.response,
                            "tools_used" to result.toolsUsed.joinToString(","),
                            "success" to result.success.toString(),
                            "session_id" to result.sessionId
                        ))
                    } catch (e: Exception) {
                        call.respond(
                            HttpStatusCode.InternalServerError,
                            mapOf("error" to (e.message ?: "Unknown error"))
                        )
                    }
                }
            }
        }.start()
    }

    private fun showOrchestratorNotification(responseText: String) {
        val intent = Intent(this, com.watchbridge.ui.ChatActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            this,
            System.currentTimeMillis().toInt(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // Reply Action
        val replyLabel = "Odpowiedz"
        val remoteInput = androidx.core.app.RemoteInput.Builder(KEY_TEXT_REPLY)
            .setLabel(replyLabel)
            .build()

        val replyIntent = Intent(this, WatchBridgeService::class.java).apply {
            action = ACTION_REPLY
        }
        
        val replyPendingIntent = PendingIntent.getService(
            this,
            NOTIFICATION_ID + 2, // Unique ID for reply
            replyIntent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_input_add,
            replyLabel,
            replyPendingIntent
        ).addRemoteInput(remoteInput).build()

        val notification = NotificationCompat.Builder(this, NEW_MESSAGE_CHANNEL_ID)
            .setContentTitle("Orchestrator")
            .setContentText(
                responseText.take(100) + if (responseText.length > 100) "..." else ""
            )
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setStyle(NotificationCompat.BigTextStyle().bigText(responseText))
            .addAction(replyAction)
            .build()

        val notificationManager =
            getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID + 1, notification)
    }
}