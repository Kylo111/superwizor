package com.watchbridge

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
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
import io.ktor.server.request.receiveText
import io.ktor.server.response.respond
import io.ktor.server.routing.post
import io.ktor.server.routing.get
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
    private lateinit var toolRegistry: com.watchbridge.tools.ToolRegistry
    private lateinit var settingsManager: SettingsManager
    private lateinit var memoryManager: MemoryManager
    private var server: io.ktor.server.engine.ApplicationEngine? = null
    private var wakeLock: PowerManager.WakeLock? = null
//     private var mediaPlayer: android.media.MediaPlayer? = null
//
    companion object {
        private const val TAG = "WatchBridgeService"
        const val CHANNEL_ID = "watch_bridge_channel_v2"
        const val NEW_MESSAGE_CHANNEL_ID = "new_message_channel_v2"
        const val MEDIA_CHANNEL_ID = "watch_bridge_media_channel" // New channel for media
        const val NOTIFICATION_ID = 1
        const val MEDIA_NOTIFICATION_ID = 100 // Separate ID for media
        const val SERVER_PORT = 8080
        const val ACTION_REPLY = "com.watchbridge.ACTION_REPLY"
        const val ACTION_PLAY_AUDIO = "com.watchbridge.ACTION_PLAY_AUDIO"
        const val ACTION_PAUSE_AUDIO = "com.watchbridge.ACTION_PAUSE_AUDIO"
        const val ACTION_RESUME_AUDIO = "com.watchbridge.ACTION_RESUME_AUDIO"
        const val ACTION_STOP_AUDIO = "com.watchbridge.ACTION_STOP_AUDIO"
        const val EXTRA_FILE_PATH = "extra_file_path"
        const val KEY_TEXT_REPLY = "key_text_reply"
        private const val WAKELOCK_TIMEOUT_MS = 120L * 60 * 1000 // 2 hours
        private const val RESTART_DELAY_MS = 5_000L
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_REPLY -> {
                val remoteInput = androidx.core.app.RemoteInput.getResultsFromIntent(intent)
                val replyText = remoteInput?.getCharSequence(KEY_TEXT_REPLY)?.toString()
                if (!replyText.isNullOrBlank()) {
                    serviceScope.launch {
                        val result = orchestratorEngine.processCommand(replyText)
                        showOrchestratorNotification(result.response)
                    }
                }
            }
            ACTION_PLAY_AUDIO -> {
                val filePath = intent.getStringExtra(EXTRA_FILE_PATH)
                if (!filePath.isNullOrBlank()) {
                    playAudio(filePath)
                }
            }
            ACTION_PAUSE_AUDIO -> pauseAudio()
            ACTION_RESUME_AUDIO -> resumeAudio()
            ACTION_STOP_AUDIO -> stopAudio()
        }

        try {
            updateForegroundNotification()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update foreground notification — FGS limit likely exhausted", e)
            logToFile("FGS startForeground failed: ${e.message}")
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private var currentAudioPath: String? = null
    private var isPaused: Boolean = false
    private var mediaPlayer: android.media.MediaPlayer? = null

    private fun playAudio(filePath: String) {
        try {
            logToFile("Playing audio: $filePath")
            Log.i(TAG, "Playing audio: $filePath")
            currentAudioPath = filePath
            mediaPlayer?.release()
            mediaPlayer = android.media.MediaPlayer().apply {
                setDataSource(filePath)
                setAudioAttributes(
                    android.media.AudioAttributes.Builder()
                        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                prepare()
                start()
                setOnCompletionListener {
                    Log.i(TAG, "Audio playback completed")
                    stopAudio()
                }
            }
            isPaused = false
            updateForegroundNotification()
            refreshWakeLock()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to play audio", e)
            logToFile("Failed to play audio: ${e.message}")
        }
    }
    
    private fun pauseAudio() {
        mediaPlayer?.let {
            if (it.isPlaying) {
                it.pause()
                isPaused = true
                updateForegroundNotification()
            }
        }
    }
    
    private fun resumeAudio() {
        mediaPlayer?.let {
            if (!it.isPlaying && isPaused) {
                it.start()
                isPaused = false
                updateForegroundNotification()
            }
        }
    }
    
    private fun stopAudio() {
        try {
            mediaPlayer?.release()
            mediaPlayer = null
            currentAudioPath = null
            isPaused = false
            updateForegroundNotification()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping audio", e)
        }
    }

    private fun updateForegroundNotification() {
        val isPlaying = mediaPlayer?.isPlaying == true
        val isMediaActive = currentAudioPath != null

        val notification = if (isMediaActive) {
            val title = currentAudioPath?.substringAfterLast("/") ?: "Odtwarzanie audio"
            val text = if (isPlaying) "Odtwarzanie..." else "Wstrzymano"
            
            // Actions
            val pauseResumeIntent = Intent(this, WatchBridgeService::class.java).apply {
                action = if (isPlaying) ACTION_PAUSE_AUDIO else ACTION_RESUME_AUDIO
            }
            val pauseResumePending = PendingIntent.getService(this, 101, pauseResumeIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val pauseResumeAction = NotificationCompat.Action.Builder(
                if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (isPlaying) "Pauza" else "Wznów",
                pauseResumePending
            ).build()
            
            val stopIntent = Intent(this, WatchBridgeService::class.java).apply { action = ACTION_STOP_AUDIO }
            val stopPending = PendingIntent.getService(this, 102, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val stopAction = NotificationCompat.Action.Builder(android.R.drawable.ic_delete, "Stop", stopPending).build()

            val openIntent = Intent(this, com.watchbridge.ui.ChatActivity::class.java)
            val openPending = PendingIntent.getActivity(this, 103, openIntent, PendingIntent.FLAG_IMMUTABLE)

            NotificationCompat.Builder(this, MEDIA_CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentIntent(openPending)
                .addAction(pauseResumeAction)
                .addAction(stopAction)
                .setOngoing(true)
                .setStyle(androidx.media.app.NotificationCompat.MediaStyle().setShowActionsInCompactView(0, 1))
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        } else {
            val pendingIntent = PendingIntent.getActivity(
                this,
                0,
                Intent(this, com.watchbridge.ui.ChatActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE
            )

            NotificationCompat.Builder(this, CHANNEL_ID)
                .setContentTitle("Watch Bridge")
                .setContentText("Listening for watch messages on port $SERVER_PORT")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .build()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (currentAudioPath != null)
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            else
                ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            startForeground(NOTIFICATION_ID, notification, type)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun startServer() {
        try {
            logToFile("Starting Ktor server on port $SERVER_PORT...")
            Log.i(TAG, "Starting Ktor server on port $SERVER_PORT...")
            server = embeddedServer(Netty, port = SERVER_PORT, configure = {
                // LLM calls + tool rounds can take 30-60s
                responseWriteTimeoutSeconds = 120
                requestReadTimeoutSeconds = 30
            }) {
                install(ContentNegotiation) {
                    json(Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                        encodeDefaults = true
                        prettyPrint = true
                    })
                }
                install(CORS) {
                    anyHost()
                    allowHeader(io.ktor.http.HttpHeaders.ContentType)
                }

                routing {
                    get("/ping") {
                         call.respond(HttpStatusCode.OK, "pong")
                    }

                    post("/api/briefing/trigger") {
                        try {
                            val payloadJson = call.receiveText()
                            Log.i(TAG, "Triggering Morning Briefing with payload: $payloadJson")
                            logToFile("Triggering Morning Briefing. Payload saved to morning_report_last.json")
                            
                            // Save raw JSON for future testing/debugging
                            try {
                                val file = java.io.File(filesDir, "morning_report_last.json")
                                file.writeText(payloadJson)
                                logToFile("Raw payload: $payloadJson")
                            } catch (e: Exception) {
                                Log.e(TAG, "Failed to save payload file", e)
                            }

                            serviceScope.launch {
                                refreshWakeLock()
                                showOrchestratorNotification("Poranny briefing się ładuje...")
                                
                                val tool = toolRegistry.getTool("morning_briefing")
                                if (tool != null) {
                                    val escapedPayload = payloadJson.replace("\"", "\\\"").replace("\n", "")
                                    val args = "{\"payload_json\": \"$escapedPayload\", \"autoplay\": true}"
                                    val context = com.watchbridge.tools.ToolContext(applicationContext, settingsManager.getSettings())
                                    val result = tool.execute(args, context)
                                    val outputMessage = if (result.success) result.output else result.error ?: "Unknown error"
                                    showOrchestratorNotification(outputMessage)
                                } else {
                                    showOrchestratorNotification("Morning Briefing Tool not found.")
                                    Log.e(TAG, "Morning Briefing Tool not found in registry")
                                }
                            }
                            call.respond(HttpStatusCode.OK, mapOf("status" to "Briefing started"))
                        } catch (e: Exception) {
                            val err = "Error handling /api/briefing/trigger: ${e.message}"
                            Log.e(TAG, err, e)
                            logToFile(err)
                            call.respond(HttpStatusCode.BadRequest, mapOf("error" to (e.message ?: "Unknown error")))
                        }
                    }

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
                            
                            val msgLog = "Received message: ${message.message.take(50)}"
                            Log.i(TAG, msgLog)
                            logToFile(msgLog)

                            serviceScope.launch {
                                try {
                                    refreshWakeLock()
                                    messageRepository.insert(message)
                                    // Also process via Orchestrator so it appears in ChatActivity history
                                    if (message.message.isNotBlank()) {
                                        logToFile("Sending to Orchestrator: ${message.message.take(20)}...")
                                        val result = orchestratorEngine.processCommand(message.message)
                                        logToFile("Orchestrator finished. Response len: ${result.response.length}")
                                        showOrchestratorNotification(result.response)
                                    }
                                } catch (e: Exception) {
                                    logToFile("Error inside serviceScope launch: ${e.message}")
                                }
                            }

                            call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
                        } catch (e: Exception) {
                            val err = "Error handling /api/messages: ${e.message}"
                            Log.e(TAG, "Error handling /api/messages", e)
                            logToFile(err)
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

                            Log.i(TAG, "Received command: $command")
                            logToFile("Received command: ${command.take(20)}")
                            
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
                            val err = "Error handling /api/command: ${e.message}"
                            Log.e(TAG, "Error handling /api/command", e)
                            logToFile(err)
                            call.respond(
                                HttpStatusCode.InternalServerError,
                                mapOf("error" to (e.message ?: "Unknown error"))
                            )
                        }
                    }
                }
            }.start(wait = false)
            Log.i(TAG, "Ktor server started successfully")
            logToFile("Ktor server started successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start Ktor server", e)
            logToFile("Failed to start Ktor server: ${e.message}")
        }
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
    private fun logToFile(message: String) {
        try {
            val file = java.io.File(filesDir, "watch_bridge_service.log")
            file.appendText("${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(java.util.Date())}: $message\n")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to write to log file", e)
        }
    }
    private fun refreshWakeLock() {
        wakeLock?.let { wl ->
            if (wl.isHeld) wl.release()
            wl.acquire(WAKELOCK_TIMEOUT_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        try {
            logToFile("Service starting...")
            val database = AppDatabase.getDatabase(this)
            messageRepository = MessageRepository(database.messageDao())

            // Initialize async infrastructure
            asyncTaskManager = AsyncTaskManager()
            schedulerManager = SchedulerManager(applicationContext)

            // Initialize Orchestrator
            val memoryRepository = MemoryRepository(database.memoryDao())
            settingsManager = SettingsManager(this)
            memoryManager = MemoryManager(memoryRepository)
            
            toolRegistry = ToolRegistryFactory.create(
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

            // Schedule periodic keep-alive alarm (setAlarmClock — survives Doze + MIUI)
            ServiceGuardReceiver.schedule(this)
            logToFile("Service started successfully (guard alarm scheduled)")
        } catch (e: Throwable) {
            logToFile("CRITICAL ERROR in onCreate: ${e.message}")
            Log.e(TAG, "CRITICAL ERROR in onCreate", e)
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "FGS timeout received for type=$fgsType, startId=$startId — stopping self")
        logToFile("FGS timeout — stopping self gracefully")
        stopSelf()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        Log.w(TAG, "onTaskRemoved — scheduling self-restart")
        scheduleRestart()
    }

    override fun onDestroy() {
        Log.w(TAG, "onDestroy — scheduling self-restart")
        server?.stop(1000, 2000)
        wakeLock?.let { if (it.isHeld) it.release() }
        // Don't cancel the guard alarm — let it restart us if we die
        scheduleRestart()
        super.onDestroy()
    }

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

            val mediaChannel = NotificationChannel(
                MEDIA_CHANNEL_ID,
                "Media Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Controls for audio playback"
            }

            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager.createNotificationChannel(channel)
            notificationManager.createNotificationChannel(newMessageChannel)
            notificationManager.createNotificationChannel(mediaChannel)
        }
    }
}