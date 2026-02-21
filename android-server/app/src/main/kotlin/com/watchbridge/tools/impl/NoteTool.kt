package com.watchbridge.tools.impl

import android.content.Context
import android.util.Log
import com.watchbridge.research.NotionClient
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tool for creating simple notes.
 * Saves notes locally in 'Notatki' directory and syncs them to Notion under a specific 'Notatki' page.
 */
class NoteTool : Tool {

    companion object {
        private const val TAG = "NoteTool"
        private const val LOCAL_NOTES_DIR = "Notatki"
        private const val NOTION_NOTES_PAGE_TITLE = "Notatki"
    }

    override val name = "note_tool"

    override val description = """Updates or creates simple text notes.
Use this for quick thoughts, reminders, or draft content.
Notes are saved locally in 'Notatki' folder and synced to Notion.
Do NOT use this for deep research reports."""

    override val parametersSchema = """{
        "type": "object",
        "properties": {
            "title": {
                "type": "string",
                "description": "Title of the note. Will be used as filename."
            },
            "content": {
                "type": "string",
                "description": "Content of the note."
            }
        },
        "required": ["title", "content"]
    }"""

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; encodeDefaults = true }

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        val args = try {
            json.parseToJsonElement(arguments).jsonObject
        } catch (e: Exception) {
            return ToolResult.failure("Invalid JSON arguments: ${e.message}")
        }

        // Auto-generate title if missing or empty
        var title = args["title"]?.jsonPrimitive?.content
        val content = args["content"]?.jsonPrimitive?.content ?: return ToolResult.failure("Missing 'content'")
        
        if (title.isNullOrBlank()) {
             // Generate title from first few words of content
             title = content.take(30)
                 .replace("\n", " ")
                 .trim()
                 .takeWhile { it != '.' && it != '!' && it != '?' }
                 .ifBlank { "Notatka" }
        }

        // 1. Save locally
        val localFile = saveNoteLocally(context.appContext, title!!, content)

        // 2. Sync to Notion (Best Effort)
        val notionResult = syncToNotion(context, title!!, content)

        return ToolResult.success(
            "📝 Note saved.\n" +
            "📁 Local: ${localFile.name}\n" +
            (if (notionResult != null) "🌐 Notion: Synced ($notionResult)" else "⚠️ Notion: Not synced (check settings)")
        )
    }

    private fun saveNoteLocally(context: Context, title: String, content: String): File {
        val sanitizedTitle = title.take(50)
            .replace(Regex("[^a-zA-Z0-9ąćęłńóśźżĄĆĘŁŃÓŚŹŻ _-]"), "")
            .trim()
            .ifBlank { "Untitled_${System.currentTimeMillis()}" }

        // Use EXTERNAL STORAGE for visibility (so user can verify folder existence)
        // Path: Android/data/com.watchbridge/files/reports/Notatki
        val rootDir = context.getExternalFilesDir(null) ?: context.filesDir
        val dir = File(rootDir, "reports/Notatki")
        
        if (!dir.exists()) {
             if (!dir.mkdirs()) {
                 Log.e(TAG, "Failed to create directory structure: ${dir.absolutePath}")
                 // Fallback to internal if external fails
                 val internalDir = File(context.filesDir, "reports/Notatki")
                 internalDir.mkdirs()
                 // But we return the external attempt or fallback? 
                 // Let's stick to trying to return a file that works.
                 if (internalDir.exists()) {
                     val file = File(internalDir, "$sanitizedTitle.txt")
                     file.writeText("Title: $title\n\n$content")
                     return file
                 }
             }
        }

        val file = File(dir, "$sanitizedTitle.txt")
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
        
        val fileContent = "Title: $title\nDate: $timestamp\n\n$content"
        file.writeText(fileContent)
        
        Log.i(TAG, "Saved local note: ${file.absolutePath}")
        return file
    }

    private suspend fun syncToNotion(context: ToolContext, title: String, content: String): String? {
        val settings = context.settings
        if (settings.notionApiKey.isBlank() || settings.notionParentPageId.isBlank()) {
            Log.w(TAG, "Notion credentials missing. Skipping sync.")
            return null
        }

        return try {
            val client = NotionClient(settings.notionApiKey)
            val rootId = settings.notionParentPageId

            // 1. Find or Create "Notatki" parent page
            var notesParentPage = client.findPage(rootId, NOTION_NOTES_PAGE_TITLE)
            if (notesParentPage == null) {
                Log.i(TAG, "Creating 'Notatki' page in Notion...")
                val newId = client.createPage(rootId, NOTION_NOTES_PAGE_TITLE, "")
                if (newId != null) {
                    notesParentPage = NotionClient.NotionPage(newId, NOTION_NOTES_PAGE_TITLE, "")
                } else {
                    Log.e(TAG, "Failed to create 'Notatki' page.")
                    return null
                }
            }

            // 2. Create the note as a child page of "Notatki"
            // We verify if it exists to update it maybe?
            // For now, let's just create a new page to avoid overwriting issues or implement simple update if title matches.
            // User requirement: "Appends the note as a child page".
            
            // Check if note with this title exists in "Notatki" folder
            val existingNote = client.findPage(notesParentPage.id, title)
            
            if (existingNote != null) {
                // Append to existing
               client.appendToPage(existingNote.id, "\n\n---\n*Update (${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())})*\n$content")
               "Updated existing page"
            } else {
                // Create new
                client.createPage(notesParentPage.id, title, content)
                "Created new page"
            }
        } catch (e: Exception) {
            Log.e(TAG, "Notion sync failed", e)
            null
        }
    }
}
