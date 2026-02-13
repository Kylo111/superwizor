package com.watchbridge.tools.impl

import com.watchbridge.data.AppDatabase
import com.watchbridge.data.memory.TodoItemEntity
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class AddTodoTool : Tool {
    override val name = "add_todo"
    override val description = "Dodaje nowe zadanie do listy TODO."
    override val parametersSchema = """{"type":"object","properties":{"title":{"type":"string","description":"Tytuł zadania"},"description":{"type":"string","description":"Opcjonalny opis"},"priority":{"type":"string","description":"Priorytet: urgent|high|normal|low (domyślnie normal)"},"deadline":{"type":"string","description":"Opcjonalny deadline w formacie YYYY-MM-DD"}},"required":["title"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val title = args["title"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak tytułu")
            val description = args["description"]?.jsonPrimitive?.content
            val priority = args["priority"]?.jsonPrimitive?.content ?: "normal"
            val deadlineStr = args["deadline"]?.jsonPrimitive?.content

            val deadlineMs = deadlineStr?.let {
                java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(it)?.time
            }

            val dao = AppDatabase.getDatabase(context.appContext).memoryDao()
            val id = dao.insertTodo(TodoItemEntity(
                title = title,
                description = description,
                priority = priority,
                deadline = deadlineMs
            ))

            val priorityEmoji = when (priority) {
                "urgent" -> "🔴"
                "high" -> "🟠"
                "normal" -> "🟡"
                "low" -> "🟢"
                else -> "🟡"
            }
            ToolResult.success("$priorityEmoji Dodano zadanie: $title (ID: $id)")
        } catch (e: Exception) {
            ToolResult.failure("Błąd dodawania TODO: ${e.message}")
        }
    }
}

class ListTodosTool : Tool {
    override val name = "list_todos"
    override val description = "Listuje aktywne (niezakończone) zadania z listy TODO."
    override val parametersSchema = """{"type":"object","properties":{"all":{"type":"boolean","description":"Jeśli true — pokaż też zakończone"}},"required":[]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val showAll = args["all"]?.jsonPrimitive?.content?.toBoolean() ?: false

            val dao = AppDatabase.getDatabase(context.appContext).memoryDao()
            val todos = if (showAll) dao.getAllTodos() else dao.getActiveTodos()

            if (todos.isEmpty()) {
                ToolResult.success("Lista TODO jest pusta 🎉")
            } else {
                val lines = todos.map { todo ->
                    val check = if (todo.done) "✅" else "⬜"
                    val pri = when (todo.priority) {
                        "urgent" -> "🔴"
                        "high" -> "🟠"
                        "normal" -> ""
                        "low" -> "🟢"
                        else -> ""
                    }
                    "$check $pri${todo.title} (ID: ${todo.id})"
                }
                ToolResult.success("TODO:\n${lines.joinToString("\n")}")
            }
        } catch (e: Exception) {
            ToolResult.failure("Błąd odczytu TODO: ${e.message}")
        }
    }
}

class CompleteTodoTool : Tool {
    override val name = "complete_todo"
    override val description = "Oznacza zadanie jako zakończone."
    override val parametersSchema = """{"type":"object","properties":{"id":{"type":"integer","description":"ID zadania do zakończenia"}},"required":["id"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val id = args["id"]?.jsonPrimitive?.content?.toLongOrNull()
                ?: return ToolResult.failure("Brak ID zadania")

            val dao = AppDatabase.getDatabase(context.appContext).memoryDao()
            dao.completeTodo(id)

            ToolResult.success("✅ Zadanie #$id oznaczone jako zakończone")
        } catch (e: Exception) {
            ToolResult.failure("Błąd: ${e.message}")
        }
    }
}
