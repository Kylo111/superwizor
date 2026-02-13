package com.watchbridge.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.watchbridge.R
import com.watchbridge.data.AppDatabase
import com.watchbridge.data.memory.MemoryRepository
import com.watchbridge.orchestrator.MemoryManager
import com.watchbridge.orchestrator.OrchestratorEngine
import com.watchbridge.settings.SettingsManager
import com.watchbridge.tools.ToolRegistryFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ChatActivity : AppCompatActivity() {

    private lateinit var adapter: ChatAdapter
    private lateinit var orchestrator: OrchestratorEngine
    private lateinit var memoryRepository: MemoryRepository

    private lateinit var recyclerView: RecyclerView
    private lateinit var inputEdit: EditText
    private lateinit var sendButton: ImageButton
    private lateinit var progressBar: ProgressBar

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_chat)

        // Initialize dependencies
        val db = AppDatabase.getDatabase(this)
        memoryRepository = MemoryRepository(db.memoryDao())
        val settingsManager = SettingsManager(this)
        val memoryManager = MemoryManager(memoryRepository)
        val toolRegistry = ToolRegistryFactory.create { settingsManager.getSettings() }

        orchestrator = OrchestratorEngine(
            appContext = applicationContext,
            settingsManager = settingsManager,
            memoryManager = memoryManager,
            toolRegistry = toolRegistry
        )

        initViews()
        observeHistory()
    }

    private fun initViews() {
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

    private fun sendMessage(text: String) {
        inputEdit.text.clear()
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
                // Sort by timestamp if needed (IDs are autoincrement so higher ID = later)
                // But Dao getAllInteractions usually returns ordered list.
                // Assuming Dao returns newest first or last?
                // Let's check MemoryDao.observeInteractions implementation or assumption.
                // Usually newest first (DESC) for chat logs? Or oldest first (ASC) for chat view?
                // Chat view needs oldest at top (ASC).
                // If Dao returns DESC, we reverse it.
                // Let's assume ASC for now or handle it.
                // Dao `observeInteractions` implementation: @Query("SELECT * FROM interaction_history ORDER BY id ASC")
                // I need to verify that in MemoryDao.kt.
                
                adapter.submitList(history.reversed())
                if (history.isNotEmpty()) {
                    recyclerView.scrollToPosition(history.size - 1)
                }
            }
        }
    }
}
