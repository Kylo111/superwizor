package com.watchbridge.ui

import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.watchbridge.R
import com.watchbridge.data.AppDatabase
import com.watchbridge.data.memory.MemoryDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MemoryInspectorActivity : AppCompatActivity() {

    private lateinit var memoryDao: MemoryDao
    private lateinit var progressBar: LinearProgressIndicator
    private lateinit var sectionsContainer: LinearLayout

    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_memory_inspector)

        memoryDao = AppDatabase.getDatabase(this).memoryDao()
        progressBar = findViewById(R.id.progressBar)
        sectionsContainer = findViewById(R.id.sectionsContainer)

        setupToolbar()
        setupCollapsibleSections()
        loadAllData()
    }

    private fun setupToolbar() {
        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        toolbar.setNavigationOnClickListener { finish() }
    }

    private fun setupCollapsibleSections() {
        setupSection(R.id.headerUserCard, R.id.contentUserCard, R.id.arrowUserCard)
        setupSection(R.id.headerReflective, R.id.contentReflective, R.id.arrowReflective)
        setupSection(R.id.headerMeta, R.id.contentMeta, R.id.arrowMeta)
        setupSection(R.id.headerHistory, R.id.contentHistory, R.id.arrowHistory)
        setupSection(R.id.headerTodos, R.id.contentTodos, R.id.arrowTodos)
        setupSection(R.id.headerShopping, R.id.contentShopping, R.id.arrowShopping)
    }

    private fun setupSection(headerId: Int, contentId: Int, arrowId: Int) {
        val header = findViewById<View>(headerId)
        val content = findViewById<TextView>(contentId)
        val arrow = findViewById<ImageView>(arrowId)

        header.setOnClickListener {
            if (content.visibility == View.GONE) {
                content.visibility = View.VISIBLE
                arrow.rotation = 180f
            } else {
                content.visibility = View.GONE
                arrow.rotation = 0f
            }
        }
    }

    private fun loadAllData() {
        lifecycleScope.launch {
            try {
                val userCards = withContext(Dispatchers.IO) { memoryDao.getAllUserCards() }
                val reflective = withContext(Dispatchers.IO) { memoryDao.getReflectiveMemory() }
                val metaSummary = withContext(Dispatchers.IO) { memoryDao.getMetaSummary() }
                val interactions = withContext(Dispatchers.IO) { memoryDao.getRecentInteractions(50) }
                val todos = withContext(Dispatchers.IO) { memoryDao.getAllTodos() }
                val shopping = withContext(Dispatchers.IO) { memoryDao.getAllShoppingItems() }

                // ── User Card ──
                val userCardText = if (userCards.isEmpty()) {
                    "(brak danych)"
                } else {
                    userCards
                        .groupBy { it.category }
                        .entries
                        .sortedBy { it.key }
                        .joinToString("\n\n") { (category, items) ->
                            val header = "═══ ${category.uppercase()} ═══"
                            val rows = items.joinToString("\n") { card ->
                                val conf = if (card.confidence == "inferred") " ⚠️inferred" else ""
                                "  ${card.key} = ${card.value}$conf"
                            }
                            "$header\n$rows"
                        }
                }
                findViewById<TextView>(R.id.contentUserCard).text = userCardText
                findViewById<TextView>(R.id.countUserCard).text = "${userCards.size} entries"

                // ── Reflective Memory ──
                val reflectiveText = if (reflective == null) {
                    "(brak danych)"
                } else {
                    val updated = dateFormat.format(Date(reflective.updatedAt))
                    "Version: ${reflective.version}  |  Tokens: ~${reflective.tokenCountEstimate}  |  Updated: $updated\n\n${reflective.content}"
                }
                findViewById<TextView>(R.id.contentReflective).text = reflectiveText
                findViewById<TextView>(R.id.countReflective).text = if (reflective != null) "v${reflective.version}" else "empty"

                // ── Meta Summary ──
                val metaText = if (metaSummary == null) {
                    "(brak danych)"
                } else {
                    val start = dateFormat.format(Date(metaSummary.periodStart))
                    val end = dateFormat.format(Date(metaSummary.periodEnd))
                    "Period: $start → $end\n\n${metaSummary.content}"
                }
                findViewById<TextView>(R.id.contentMeta).text = metaText

                // ── Interaction History ──
                val historyText = if (interactions.isEmpty()) {
                    "(brak danych)"
                } else {
                    interactions.joinToString("\n${"─".repeat(40)}\n") { ix ->
                        val time = dateFormat.format(Date(ix.timestamp))
                        val tools = ix.toolsUsed?.let { " [tools: $it]" } ?: ""
                        val sentiment = if (ix.sentiment != "neutral") " (${ix.sentiment})" else ""
                        val success = if (!ix.success) " ❌FAILED" else ""
                        "[$time]$sentiment$success$tools\n" +
                            "USER: ${ix.userMessage.take(200)}\n" +
                            "AI: ${ix.assistantResponse.take(300)}"
                    }
                }
                findViewById<TextView>(R.id.contentHistory).text = historyText
                findViewById<TextView>(R.id.countHistory).text = "${interactions.size} interactions"

                // ── Todo Items ──
                val todosText = if (todos.isEmpty()) {
                    "(brak danych)"
                } else {
                    todos.joinToString("\n") { todo ->
                        val status = if (todo.done) "✅" else "⬜"
                        val priority = when (todo.priority) {
                            "urgent" -> "🔴"
                            "high" -> "🟠"
                            "normal" -> "🟢"
                            "low" -> "⚪"
                            else -> "?"
                        }
                        val deadline = todo.deadline?.let { " | deadline: ${dateFormat.format(Date(it))}" } ?: ""
                        val desc = todo.description?.let { "\n   $it" } ?: ""
                        "$status $priority ${todo.title}$deadline$desc"
                    }
                }
                findViewById<TextView>(R.id.contentTodos).text = todosText
                findViewById<TextView>(R.id.countTodos).text = "${todos.count { !it.done }} active / ${todos.size} total"

                // ── Shopping Items ──
                val shoppingText = if (shopping.isEmpty()) {
                    "(brak danych)"
                } else {
                    shopping.joinToString("\n") { item ->
                        val status = if (item.bought) "🛒" else "⬜"
                        val qty = item.quantity?.let { " ($it)" } ?: ""
                        val cat = item.category?.let { " [$it]" } ?: ""
                        "$status ${item.name}$qty$cat"
                    }
                }
                findViewById<TextView>(R.id.contentShopping).text = shoppingText
                findViewById<TextView>(R.id.countShopping).text = "${shopping.count { !it.bought }} active / ${shopping.size} total"

                // Show content, hide progress
                progressBar.visibility = View.GONE
                sectionsContainer.visibility = View.VISIBLE

            } catch (e: Exception) {
                progressBar.visibility = View.GONE
                sectionsContainer.visibility = View.VISIBLE
                findViewById<TextView>(R.id.contentUserCard).apply {
                    text = "Error loading data: ${e.message}"
                    visibility = View.VISIBLE
                }
            }
        }
    }
}
