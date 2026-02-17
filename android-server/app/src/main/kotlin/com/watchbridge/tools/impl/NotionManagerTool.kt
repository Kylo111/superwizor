package com.watchbridge.tools.impl

import com.watchbridge.research.NotionClient
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class NotionManagerTool : Tool {

    override val name = "notion_manager"

    override val description = """Manages Notion notes and folders. Supports creating, reading, editing, and deleting pages.
Notion pages are treated as "folders" if they contain other pages.
Root directory is defined in settings.

Actions:
- "list_contents": List pages in a folder (default Root).
- "read_note": Get note content. Requires 'page_id' or 'title' (if in Root).
- "create_note": Create a new note or folder.
- "append_to_note": Append text to the end of a note (e.g. shopping list).
- "delete_note": Archive a note.

IMPORTANT: Use 'page_id' whenever available. Use 'title' only for searching in current context."""

    override val parametersSchema = """{
        "type": "object",
        "properties": {
            "action": {
                "type": "string",
                "enum": ["list_contents", "read_note", "create_note", "append_to_note", "delete_note"],
                "description": "Action to perform."
            },
            "parent_id": {
                "type": "string",
                "description": "Parent page ID (folder). If empty -> uses Root."
            },
            "page_id": {
                "type": "string",
                "description": "Specific page ID to read/edit/delete."
            },
            "title": {
                "type": "string",
                "description": "Title of new note or title to search for."
            },
            "content": {
                "type": "string",
                "description": "Note content (Markdown) or text to append."
            }
        },
        "required": ["action"]
    }"""

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        val settings = context.settings
        if (settings.notionApiKey.isBlank() || settings.notionParentPageId.isBlank()) {
            return ToolResult.failure("Notion nie jest skonfigurowane. Ustaw klucz API i ID strony głównej w ustawieniach.")
        }

        val client = NotionClient(settings.notionApiKey)
        val args = try {
            json.parseToJsonElement(arguments).jsonObject
        } catch (e: Exception) {
            return ToolResult.failure("Błąd parsowania argumentów JSON: ${e.message}")
        }

        val action = args["action"]?.jsonPrimitive?.content ?: return ToolResult.failure("Brak parametru 'action'.")
        val parentId = args["parent_id"]?.jsonPrimitive?.content?.ifBlank { null } ?: settings.notionParentPageId
        val pageId = args["page_id"]?.jsonPrimitive?.content?.ifBlank { null }
        val title = args["title"]?.jsonPrimitive?.content?.ifBlank { null }
        val content = args["content"]?.jsonPrimitive?.content ?: ""

        return when (action) {
            "list_contents" -> {
                val pages = client.listPages(parentId)
                if (pages.isEmpty()) {
                    ToolResult.success("Folder (ID: $parentId) jest pusty.")
                } else {
                    val list = pages.joinToString("\n") { "- [${it.title}] (ID: ${it.id})" }
                    ToolResult.success("Zawartość folderu:\n$list")
                }
            }

            "read_note" -> {
                val targetId = resolvePageId(client, parentId, pageId, title)
                    ?: return ToolResult.failure("Nie znaleziono notatki. Podaj poprawne 'page_id' lub 'title'.")
                
                val noteContent = client.readPageContent(targetId)
                ToolResult.success("Treść notatki (ID: $targetId):\n\n$noteContent")
            }

            "create_note" -> {
                if (title == null) return ToolResult.failure("Wymagany tytuł ('title') do utworzenia notatki.")
                // Check if exists first? Optional, but good practice to avoid duplicates in same folder
                val existing = client.findPage(parentId, title)
                if (existing != null) {
                    return ToolResult.failure("Notatka o tytule '$title' już istnieje w tym folderze (ID: ${existing.id}). Użyj append_to_note lub zmień tytuł.")
                }

                val newId = client.createPage(parentId, title, content)
                if (newId != null) {
                    ToolResult.success("Utworzono notatkę '$title' (ID: $newId).")
                } else {
                    ToolResult.failure("Błąd tworzenia notatki.")
                }
            }

            "append_to_note" -> {
                val targetId = resolvePageId(client, parentId, pageId, title)
                    ?: return ToolResult.failure("Nie znaleziono notatki do edycji.")

                val success = client.appendToPage(targetId, content)
                if (success) {
                    ToolResult.success("Dopisano treść do notatki (ID: $targetId).")
                } else {
                    ToolResult.failure("Błąd podczas dopisywania treści.")
                }
            }

            "delete_note" -> {
                val targetId = resolvePageId(client, parentId, pageId, title)
                    ?: return ToolResult.failure("Nie znaleziono notatki do usunięcia.")

                val success = client.archivePage(targetId)
                if (success) {
                    ToolResult.success("Zarchiwizowano notatkę (ID: $targetId).")
                } else {
                    ToolResult.failure("Błąd archiwizacji.")
                }
            }

            else -> ToolResult.failure("Nieznana akcja: $action")
        }
    }

    private suspend fun resolvePageId(client: NotionClient, parentId: String, pageId: String?, title: String?): String? {
        if (!pageId.isNullOrBlank()) return pageId
        if (!title.isNullOrBlank()) {
            val page = client.findPage(parentId, title)
            return page?.id
        }
        return null
    }
}
