package com.watchbridge.ui

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.MaterialToolbar
import com.watchbridge.R
import com.watchbridge.research.NotionClient
import com.watchbridge.settings.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Displays all saved research reports grouped by project directory.
 * Each project is expandable/collapsible, reports open in MarkdownViewerActivity.
 */
class ReportsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_reports)

        val toolbar = findViewById<MaterialToolbar>(R.id.reportsToolbar)
        toolbar.setNavigationOnClickListener { finish() }

        val recyclerView = findViewById<RecyclerView>(R.id.reportsRecyclerView)
        val emptyView = findViewById<TextView>(R.id.emptyReportsView)

        val items = loadReportItems()

        if (items.isEmpty()) {
            emptyView.visibility = View.VISIBLE
            recyclerView.visibility = View.GONE
        } else {
            emptyView.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
            recyclerView.layoutManager = LinearLayoutManager(this)
            recyclerView.adapter = ReportsAdapter(
                items,
                onReportClick = { filePath ->
                    val intent = Intent(this, MarkdownViewerActivity::class.java)
                    intent.putExtra(MarkdownViewerActivity.EXTRA_FILE_PATH, filePath)
                    startActivity(intent)
                },
                onReportLongClick = { item ->
                    confirmDelete(item)
                },
                onProjectLongClick = { item ->
                    confirmDelete(item)
                }
            )
        }
    }

    private fun confirmDelete(item: ReportListItem) {
        val title = when (item) {
            is ReportListItem.ProjectHeader -> "Usunąć projekt '${item.name}'?"
            is ReportListItem.ReportFile -> "Usunąć raport '${item.title}'?"
        }
        val message = when (item) {
            is ReportListItem.ProjectHeader -> "Spowoduje to usunięcie wszystkich raportów w tym folderze lokalnie i w Notion."
            is ReportListItem.ReportFile -> "Raport zostanie usunięty lokalnie i zarchiwizowany w Notion."
        }

        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Usuń") { _, _ ->
                deleteItem(item)
            }
            .setNegativeButton("Anuluj", null)
            .show()
    }

    private fun deleteItem(item: ReportListItem) {
        lifecycleScope.launch {
            val success = withContext(Dispatchers.IO) {
                try {
                    // 1. Delete locally
                    val file = when (item) {
                        is ReportListItem.ProjectHeader -> File(item.dirPath)
                        is ReportListItem.ReportFile -> File(item.filePath)
                    }
                    
                    if (file.isDirectory) {
                        file.deleteRecursively()
                    } else {
                        file.delete()
                    }

                    // 2. Sync with Notion
                    syncDeletionWithNotion(item)
                    true
                } catch (e: Exception) {
                    false
                }
            }

            if (success) {
                Toast.makeText(this@ReportsActivity, "Usunięto pomyślnie", Toast.LENGTH_SHORT).show()
                refreshList()
            } else {
                Toast.makeText(this@ReportsActivity, "Błąd podczas usuwania", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private suspend fun syncDeletionWithNotion(item: ReportListItem) {
        val settings = SettingsManager(this).getSettings()
        if (settings.notionApiKey.isBlank() || settings.notionParentPageId.isBlank()) return

        val client = NotionClient(settings.notionApiKey)
        val parentId = settings.notionParentPageId

        when (item) {
            is ReportListItem.ProjectHeader -> {
                // Find and archive the project folder in Notion
                val projectPage = client.findPage(parentId, item.name)
                if (projectPage != null) {
                    client.archivePage(projectPage.id)
                }
            }
            is ReportListItem.ReportFile -> {
                // Find project folder first (to be safe, though search might work)
                val file = File(item.filePath)
                val projectDirName = file.parentFile?.name ?: ""
                val projectName = projectDirName.replace("_", " ")
                    .replaceFirstChar { it.uppercase() }
                
                val projectPage = client.findPage(parentId, projectName)
                val targetParentId = projectPage?.id ?: parentId
                
                val reportPage = client.findPage(targetParentId, item.title)
                if (reportPage != null) {
                    client.archivePage(reportPage.id)
                }
            }
        }
    }

    private fun refreshList() {
        val recyclerView = findViewById<RecyclerView>(R.id.reportsRecyclerView)
        val emptyView = findViewById<TextView>(R.id.emptyReportsView)
        val items = loadReportItems()
        if (items.isEmpty()) {
            emptyView.visibility = View.VISIBLE
            recyclerView.visibility = View.GONE
        } else {
            emptyView.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
            (recyclerView.adapter as? ReportsAdapter)?.updateItems(items)
        }
    }

    override fun onResume() {
        super.onResume()
        // Refresh list when coming back
        val recyclerView = findViewById<RecyclerView>(R.id.reportsRecyclerView)
        val emptyView = findViewById<TextView>(R.id.emptyReportsView)
        val items = loadReportItems()
        if (items.isEmpty()) {
            emptyView.visibility = View.VISIBLE
            recyclerView.visibility = View.GONE
        } else {
            emptyView.visibility = View.GONE
            recyclerView.visibility = View.VISIBLE
            (recyclerView.adapter as? ReportsAdapter)?.updateItems(items)
        }
    }

    private fun loadReportItems(): List<ReportListItem> {
        val reportsDir = File(filesDir, "reports")
        if (!reportsDir.exists()) return emptyList()

        val items = mutableListOf<ReportListItem>()

        // List project directories
        val projectDirs = reportsDir.listFiles { f -> f.isDirectory }
            ?.sortedByDescending { it.lastModified() }
            ?: return emptyList()

        for (dir in projectDirs) {
            val reports = dir.listFiles { f -> f.isFile && f.extension == "md" }
                ?.sortedByDescending { it.lastModified() }
                ?: continue
            if (reports.isEmpty()) continue

            val projectName = dir.name.replace("_", " ")
                .replaceFirstChar { it.uppercase() }
            items.add(ReportListItem.ProjectHeader(
                name = projectName,
                count = reports.size,
                dirPath = dir.absolutePath
            ))
            for (report in reports) {
                val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                    .format(Date(report.lastModified()))
                val sizeKb = report.length() / 1024
                items.add(ReportListItem.ReportFile(
                    title = report.nameWithoutExtension
                        .replace("_", " ")
                        .replaceFirstChar { it.uppercase() },
                    meta = "$dateStr  •  ${sizeKb}KB",
                    filePath = report.absolutePath
                ))
            }
        }

        // Also pick up any orphan .md files directly in reports/ (legacy)
        val orphanFiles = reportsDir.listFiles { f -> f.isFile && f.extension == "md" }
            ?.sortedByDescending { it.lastModified() }
        if (orphanFiles != null && orphanFiles.isNotEmpty()) {
            items.add(0, ReportListItem.ProjectHeader(
                name = "Bez projektu",
                count = orphanFiles.size,
                dirPath = reportsDir.absolutePath
            ))
            for (report in orphanFiles) {
                val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
                    .format(Date(report.lastModified()))
                val sizeKb = report.length() / 1024
                items.add(1 + orphanFiles.indexOf(report), ReportListItem.ReportFile(
                    title = report.nameWithoutExtension
                        .replace("_", " ")
                        .replaceFirstChar { it.uppercase() },
                    meta = "$dateStr  •  ${sizeKb}KB",
                    filePath = report.absolutePath
                ))
            }
        }

        return items
    }
}

// ── Data models ──

sealed class ReportListItem {
    data class ProjectHeader(
        val name: String,
        val count: Int,
        val dirPath: String,
        var expanded: Boolean = false
    ) : ReportListItem()

    data class ReportFile(
        val title: String,
        val meta: String,
        val filePath: String
    ) : ReportListItem()
}

// ── Adapter ──

class ReportsAdapter(
    private var allItems: List<ReportListItem>,
    private val onReportClick: (String) -> Unit,
    private val onReportLongClick: (ReportListItem.ReportFile) -> Unit,
    private val onProjectLongClick: (ReportListItem.ProjectHeader) -> Unit
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

    companion object {
        private const val TYPE_PROJECT = 0
        private const val TYPE_REPORT = 1
    }

    // Visible items (respects collapsed state)
    private var visibleItems = computeVisible(allItems)

    override fun getItemViewType(position: Int): Int = when (visibleItems[position]) {
        is ReportListItem.ProjectHeader -> TYPE_PROJECT
        is ReportListItem.ReportFile -> TYPE_REPORT
    }

    override fun getItemCount() = visibleItems.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_PROJECT -> ProjectViewHolder(inflater.inflate(R.layout.item_report_project, parent, false))
            else -> ReportViewHolder(inflater.inflate(R.layout.item_report_file, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = visibleItems[position]) {
            is ReportListItem.ProjectHeader -> (holder as ProjectViewHolder).bind(item)
            is ReportListItem.ReportFile -> (holder as ReportViewHolder).bind(item)
        }
    }

    fun updateItems(newItems: List<ReportListItem>) {
        allItems = newItems
        visibleItems = computeVisible(allItems)
        notifyDataSetChanged()
    }

    private fun computeVisible(items: List<ReportListItem>): List<ReportListItem> {
        val result = mutableListOf<ReportListItem>()
        var currentExpanded = true
        for (item in items) {
            when (item) {
                is ReportListItem.ProjectHeader -> {
                    result.add(item)
                    currentExpanded = item.expanded
                }
                is ReportListItem.ReportFile -> {
                    if (currentExpanded) result.add(item)
                }
            }
        }
        return result
    }

    inner class ProjectViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val nameView: TextView = view.findViewById(R.id.projectName)
        private val countView: TextView = view.findViewById(R.id.projectCount)
        private val expandView: TextView = view.findViewById(R.id.expandIndicator)

        fun bind(item: ReportListItem.ProjectHeader) {
            nameView.text = item.name
            countView.text = "${item.count} raportów"
            expandView.text = if (item.expanded) "▼" else "▶"

            itemView.setOnClickListener {
                item.expanded = !item.expanded
                visibleItems = computeVisible(allItems)
                notifyDataSetChanged()
            }

            itemView.setOnLongClickListener {
                onProjectLongClick(item)
                true
            }
        }
    }

    inner class ReportViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        private val titleView: TextView = view.findViewById(R.id.reportTitle)
        private val metaView: TextView = view.findViewById(R.id.reportMeta)

        fun bind(item: ReportListItem.ReportFile) {
            titleView.text = item.title
            metaView.text = item.meta
            itemView.setOnClickListener { onReportClick(item.filePath) }
            itemView.setOnLongClickListener {
                onReportLongClick(item)
                true
            }
        }
    }
}
