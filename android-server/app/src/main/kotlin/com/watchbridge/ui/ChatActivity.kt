package com.watchbridge.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.textfield.TextInputEditText
import com.watchbridge.R
import com.watchbridge.WatchBridgeService
import com.watchbridge.data.AppDatabase
import com.watchbridge.data.memory.MemoryRepository
import com.watchbridge.orchestrator.MemoryManager
import com.watchbridge.orchestrator.OrchestratorEngine
import com.watchbridge.settings.SettingsManager
import com.watchbridge.tools.ToolRegistryFactory
import com.watchbridge.workers.AsyncTaskManager
import com.watchbridge.workers.SchedulerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChatActivity : AppCompatActivity() {

    private lateinit var adapter: ChatAdapter
    private lateinit var orchestrator: OrchestratorEngine
    private lateinit var memoryRepository: MemoryRepository

    private lateinit var recyclerView: RecyclerView
    private lateinit var inputEdit: TextInputEditText
    private lateinit var sendButton: ImageButton
    private lateinit var progressBar: ProgressBar

    companion object {
        private const val NOTIFICATION_PERMISSION_REQUEST_CODE = 1001
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat)

        // Initialize dependencies
        val db = AppDatabase.getDatabase(this)
        memoryRepository = MemoryRepository(db.memoryDao())
        val settingsManager = SettingsManager(this)
        val memoryManager = MemoryManager(memoryRepository)
        val asyncTaskManager = AsyncTaskManager()
        val schedulerManager = SchedulerManager(applicationContext)
        val toolRegistry = ToolRegistryFactory.create(
            asyncTaskManager = asyncTaskManager,
            schedulerManager = schedulerManager,
            settingsProvider = { settingsManager.getSettings() }
        )

        orchestrator = OrchestratorEngine(
            appContext = applicationContext,
            settingsManager = settingsManager,
            memoryManager = memoryManager,
            toolRegistry = toolRegistry,
            asyncTaskManager = asyncTaskManager,
            schedulerManager = schedulerManager
        )

        initViews()
        checkPermissions()
        startService()
        checkBatteryOptimization()
        observeHistory()
    }

    private fun initViews() {
        // Toolbar with settings menu
        val toolbar = findViewById<MaterialToolbar>(R.id.chatToolbar)
        toolbar.inflateMenu(R.menu.main_menu)
        toolbar.setOnMenuItemClickListener { menuItem ->
            when (menuItem.itemId) {
                R.id.action_reports -> {
                    startActivity(Intent(this, ReportsActivity::class.java))
                    true
                }
                R.id.action_settings -> {
                    startActivity(Intent(this, SettingsActivity::class.java))
                    true
                }
                else -> false
            }
        }

        recyclerView = findViewById(R.id.chatRecyclerView)
        inputEdit = findViewById(R.id.messageInput)
        sendButton = findViewById(R.id.sendButton)
        progressBar = findViewById(R.id.progressBar)

        adapter = ChatAdapter()
        val layoutManager = LinearLayoutManager(this)
        layoutManager.stackFromEnd = true // Start from bottom
        recyclerView.layoutManager = layoutManager
        recyclerView.adapter = adapter

        sendButton.setOnClickListener {
            val text = inputEdit.text.toString().trim()
            if (text.isNotEmpty()) {
                sendMessage(text)
            }
        }
    }

    private fun checkPermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                    NOTIFICATION_PERMISSION_REQUEST_CODE
                )
            }
        }
    }

    private fun startService() {
        val serviceIntent = Intent(this, WatchBridgeService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(this, serviceIntent)
        } else {
            startService(serviceIntent)
        }
    }

    /**
     * Prompt the user to disable battery optimization for this app.
     * Without this, aggressive ROMs (Samsung, Xiaomi, Huawei) may kill
     * the foreground service after a few hours of inactivity.
     */
    @android.annotation.SuppressLint("BatteryLife")
    private fun checkBatteryOptimization() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            try {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:$packageName")
                }
                startActivity(intent)
            } catch (e: Exception) {
                Toast.makeText(
                    this,
                    "Wyłącz optymalizację baterii dla Watch Bridge w ustawieniach systemu.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun sendMessage(text: String) {
        inputEdit.text?.clear()
        progressBar.visibility = View.VISIBLE
        sendButton.isEnabled = false

        lifecycleScope.launch {
            try {
                // Run orchestrator on IO thread
                val result = withContext(Dispatchers.IO) {
                    orchestrator.processCommand(text)
                }

                if (!result.success) {
                    Toast.makeText(this@ChatActivity, "Błąd: ${result.error}", Toast.LENGTH_SHORT).show()
                }

                // Scroll to bottom after new item added via Flow
                recyclerView.postDelayed({
                    if (adapter.itemCount > 0) {
                        recyclerView.smoothScrollToPosition(adapter.itemCount - 1)
                    }
                }, 300)

            } catch (e: Exception) {
                Toast.makeText(this@ChatActivity, "Wyjątek: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                progressBar.visibility = View.GONE
                sendButton.isEnabled = true
            }
        }
    }

    private fun observeHistory() {
        lifecycleScope.launch {
            memoryRepository.observeInteractions().collectLatest { history ->
                adapter.submitList(history.reversed())
                if (history.isNotEmpty()) {
                    recyclerView.scrollToPosition(history.size - 1)
                }
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == NOTIFICATION_PERMISSION_REQUEST_CODE) {
            // Permission handled, continue
        }
    }
}
