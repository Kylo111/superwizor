package com.watchbridge.ui

import android.os.Bundle
import android.util.Log
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.watchbridge.R
import com.watchbridge.research.NotionClient
import com.watchbridge.settings.SettingsManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Renders a local Markdown (.md) file in a WebView.
 * Lightweight MD→HTML converter — no external libraries.
 */
class MarkdownViewerActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_FILE_PATH = "extra_file_path"
        private const val TAG = "MarkdownViewer"
    }

    private var isEditMode = false
    private lateinit var filePath: String
    private lateinit var toolbar: MaterialToolbar
    private lateinit var webView: WebView
    private lateinit var editScrollView: ScrollView
    private lateinit var editText: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_markdown_viewer)

        toolbar = findViewById(R.id.viewerToolbar)
        setSupportActionBar(toolbar)
        toolbar.setNavigationOnClickListener { finish() }

        val path = intent.getStringExtra(EXTRA_FILE_PATH)
        if (path.isNullOrBlank()) {
            Toast.makeText(this, "No file path provided", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        filePath = path

        val file = File(filePath)
        if (!file.exists()) {
            Toast.makeText(this, "File not found", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        webView = findViewById(R.id.markdownWebView)
        editScrollView = findViewById(R.id.editScrollView)
        editText = findViewById(R.id.markdownEditText)

        webView.webViewClient = WebViewClient()
        webView.settings.javaScriptEnabled = false

        renderMarkdown()
    }

    private fun renderMarkdown() {
        val file = File(filePath)
        toolbar.title = file.nameWithoutExtension
            .replace("_", " ")
            .replaceFirstChar { it.uppercase() }

        val markdown = try { file.readText() } catch (e: Exception) { "" }
        val html = wrapHtml(markdownToHtml(markdown))
        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_markdown_viewer, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        menu.findItem(R.id.action_edit)?.isVisible = !isEditMode
        menu.findItem(R.id.action_save)?.isVisible = isEditMode
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_edit -> {
                enterEditMode()
                true
            }
            R.id.action_save -> {
                saveChanges()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun enterEditMode() {
        isEditMode = true
        val markdown = File(filePath).readText()
        editText.setText(markdown)
        
        webView.visibility = View.GONE
        editScrollView.visibility = View.VISIBLE
        invalidateOptionsMenu()
    }

    private fun saveChanges() {
        val newContent = editText.text.toString()
        lifecycleScope.launch {
            val success = withContext(Dispatchers.IO) {
                try {
                    // 1. Save locally
                    File(filePath).writeText(newContent)
                    
                    // 2. Sync with Notion
                    syncEditWithNotion(newContent)
                    true
                } catch (e: Exception) {
                    false
                }
            }

            if (success) {
                Toast.makeText(this@MarkdownViewerActivity, "Zapisano", Toast.LENGTH_SHORT).show()
                isEditMode = false
                webView.visibility = View.VISIBLE
                editScrollView.visibility = View.GONE
                renderMarkdown()
                invalidateOptionsMenu()
            } else {
                Toast.makeText(this@MarkdownViewerActivity, "Błąd zapisu", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private suspend fun syncEditWithNotion(newContent: String) {
        val settings = SettingsManager(this@MarkdownViewerActivity).getSettings()
        if (settings.notionApiKey.isBlank() || settings.notionParentPageId.isBlank()) return

        val client = NotionClient(settings.notionApiKey)
        val parentId = settings.notionParentPageId

        val file = File(filePath)
        val projectDirName = file.parentFile?.name ?: ""
        val projectName = projectDirName.replace("_", " ")
            .replaceFirstChar { it.uppercase() }
        val reportTitle = file.nameWithoutExtension
            .replace("_", " ")
            .replaceFirstChar { it.uppercase() }

        val projectPage = client.findPage(parentId, projectName)
        val targetParentId = projectPage?.id ?: parentId
        
        val reportPage = client.findPage(targetParentId, reportTitle)
        if (reportPage != null) {
            client.updatePageContent(reportPage.id, newContent)
        }
    }

    /**
     * Convert markdown text to basic HTML.
     * Supports: headings, bold, italic, inline code, code blocks, links,
     * tables, ordered/numbered lists, horizontal rules, blockquotes, images.
     */
    private fun markdownToHtml(md: String): String {
        val lines = md.lines()
        val out = StringBuilder()
        var inCodeBlock = false
        var inTable = false
        var inUl = false
        var inOl = false

        for (line in lines) {
            // Code blocks
            if (line.trimStart().startsWith("```")) {
                if (inCodeBlock) {
                    out.appendLine("</code></pre>")
                    inCodeBlock = false
                } else {
                    out.appendLine("<pre><code>")
                    inCodeBlock = true
                }
                continue
            }
            if (inCodeBlock) {
                out.appendLine(escapeHtml(line))
                continue
            }

            val trimmed = line.trim()

            // Empty line — close open lists
            if (trimmed.isEmpty()) {
                if (inUl) { out.appendLine("</ul>"); inUl = false }
                if (inOl) { out.appendLine("</ol>"); inOl = false }
                if (inTable) { out.appendLine("</table>"); inTable = false }
                out.appendLine("<br/>")
                continue
            }

            // Headings
            val headingMatch = Regex("""^(#{1,6})\s+(.+)$""").find(trimmed)
            if (headingMatch != null) {
                if (inUl) { out.appendLine("</ul>"); inUl = false }
                if (inOl) { out.appendLine("</ol>"); inOl = false }
                val level = headingMatch.groupValues[1].length
                val text = inlineFormat(headingMatch.groupValues[2])
                out.appendLine("<h$level>$text</h$level>")
                continue
            }

            // Horizontal rule
            if (trimmed.matches(Regex("""^[-*_]{3,}$"""))) {
                out.appendLine("<hr/>")
                continue
            }

            // Table rows
            if (trimmed.contains("|") && !trimmed.startsWith("-")) {
                // Skip separator rows like |---|---|
                if (trimmed.matches(Regex("""^\|?[\s\-:|]+\|?$"""))) continue
                if (!inTable) {
                    out.appendLine("<table>")
                    inTable = true
                }
                val cells = trimmed.trim('|').split("|").map { it.trim() }
                out.append("<tr>")
                cells.forEach { out.append("<td>${inlineFormat(it)}</td>") }
                out.appendLine("</tr>")
                continue
            }
            if (inTable && !trimmed.contains("|")) {
                out.appendLine("</table>")
                inTable = false
            }

            // Blockquotes
            if (trimmed.startsWith("> ")) {
                out.appendLine("<blockquote>${inlineFormat(trimmed.removePrefix("> "))}</blockquote>")
                continue
            }

            // Unordered list
            val ulMatch = Regex("""^[-*+]\s+(.+)$""").find(trimmed)
            if (ulMatch != null) {
                if (inOl) { out.appendLine("</ol>"); inOl = false }
                if (!inUl) { out.appendLine("<ul>"); inUl = true }
                out.appendLine("<li>${inlineFormat(ulMatch.groupValues[1])}</li>")
                continue
            }

            // Ordered list
            val olMatch = Regex("""^\d+\.\s+(.+)$""").find(trimmed)
            if (olMatch != null) {
                if (inUl) { out.appendLine("</ul>"); inUl = false }
                if (!inOl) { out.appendLine("<ol>"); inOl = true }
                out.appendLine("<li>${inlineFormat(olMatch.groupValues[1])}</li>")
                continue
            }

            // Regular paragraph
            out.appendLine("<p>${inlineFormat(trimmed)}</p>")
        }

        // Close any open tags
        if (inUl) out.appendLine("</ul>")
        if (inOl) out.appendLine("</ol>")
        if (inTable) out.appendLine("</table>")
        if (inCodeBlock) out.appendLine("</code></pre>")

        return out.toString()
    }

    /**
     * Apply inline formatting: bold, italic, code, links, images.
     */
    private fun inlineFormat(text: String): String {
        var result = escapeHtml(text)
        // Images: ![alt](url)
        result = result.replace(Regex("""\!\[([^\]]*?)]\(([^)]+)\)""")) {
            "<img src=\"${it.groupValues[2]}\" alt=\"${it.groupValues[1]}\" style=\"max-width:100%\"/>"
        }
        // Links: [text](url)
        result = result.replace(Regex("""\[([^\]]+?)]\(([^)]+)\)""")) {
            "<a href=\"${it.groupValues[2]}\">${it.groupValues[1]}</a>"
        }
        // Bold: **text** or __text__
        result = result.replace(Regex("""\*\*(.+?)\*\*""")) { "<strong>${it.groupValues[1]}</strong>" }
        result = result.replace(Regex("""__(.+?)__""")) { "<strong>${it.groupValues[1]}</strong>" }
        // Italic: *text* or _text_
        result = result.replace(Regex("""\*(.+?)\*""")) { "<em>${it.groupValues[1]}</em>" }
        result = result.replace(Regex("""(?<!\w)_(.+?)_(?!\w)""")) { "<em>${it.groupValues[1]}</em>" }
        // Inline code: `text`
        result = result.replace(Regex("""`([^`]+)`""")) { "<code class=\"inline\">${it.groupValues[1]}</code>" }
        return result
    }

    private fun escapeHtml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
    }

    /**
     * Wrap HTML body in a full document with dark-mode-aware CSS.
     */
    private fun wrapHtml(body: String): String {
        val isDark = (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES

        val bg = if (isDark) "#1a1a2e" else "#ffffff"
        val fg = if (isDark) "#e0e0e0" else "#1a1a2e"
        val accent = if (isDark) "#64b5f6" else "#1565c0"
        val codeBg = if (isDark) "#2d2d44" else "#f5f5f5"
        val tableBorder = if (isDark) "#444" else "#ddd"
        val blockquoteBg = if (isDark) "#2d2d44" else "#f0f7ff"

        return """
<!DOCTYPE html>
<html><head><meta charset="utf-8"/>
<meta name="viewport" content="width=device-width, initial-scale=1.0"/>
<style>
  body {
    background: $bg; color: $fg;
    font-family: -apple-system, 'Segoe UI', Roboto, sans-serif;
    font-size: 15px; line-height: 1.6;
    padding: 16px; margin: 0;
    word-wrap: break-word;
  }
  h1 { font-size: 1.6em; border-bottom: 2px solid $accent; padding-bottom: 6px; }
  h2 { font-size: 1.35em; color: $accent; }
  h3 { font-size: 1.15em; }
  a { color: $accent; text-decoration: underline; }
  pre {
    background: $codeBg; padding: 12px; border-radius: 8px;
    overflow-x: auto; font-size: 13px;
  }
  code { font-family: 'Fira Code', monospace; }
  code.inline { background: $codeBg; padding: 2px 6px; border-radius: 4px; }
  table { border-collapse: collapse; width: 100%; margin: 8px 0; }
  td, th { border: 1px solid $tableBorder; padding: 8px; text-align: left; }
  tr:nth-child(even) { background: ${if (isDark) "#252540" else "#fafafa"}; }
  blockquote {
    background: $blockquoteBg; border-left: 4px solid $accent;
    padding: 8px 12px; margin: 8px 0; border-radius: 0 8px 8px 0;
  }
  ul, ol { padding-left: 24px; }
  li { margin-bottom: 4px; }
  hr { border: none; border-top: 1px solid $tableBorder; margin: 16px 0; }
  img { max-width: 100%; border-radius: 8px; }
</style>
</head><body>
$body
</body></html>
""".trimIndent()
    }
}
