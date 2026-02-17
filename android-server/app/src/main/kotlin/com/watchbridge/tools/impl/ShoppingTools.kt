package com.watchbridge.tools.impl

import com.watchbridge.data.AppDatabase
import com.watchbridge.data.memory.ShoppingItemEntity
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class AddShoppingItemTool : Tool {
    override val name = "add_shopping_item"
    override val description = "Adds an item to the shopping list."
    override val parametersSchema = """{"type":"object","properties":{"name":{"type":"string","description":"Item name"},"quantity":{"type":"string","description":"Quantity (e.g. '2 kg', '1 pack')"},"category":{"type":"string","description":"Category (e.g. dairy, produce, other)"}},"required":["name"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val name = args["name"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Missing name")
            val quantity = args["quantity"]?.jsonPrimitive?.content
            val category = args["category"]?.jsonPrimitive?.content ?: "other"

            val dao = AppDatabase.getDatabase(context.appContext).memoryDao()
            val id = dao.insertShoppingItem(ShoppingItemEntity(
                name = name,
                quantity = quantity,
                category = category
            ))

            val qtyStr = if (quantity != null) " ($quantity)" else ""
            ToolResult.success("🛒 Added: $name$qtyStr (ID: $id)")
        } catch (e: Exception) {
            ToolResult.failure("Error: ${e.message}")
        }
    }
}

class ListShoppingTool : Tool {
    override val name = "list_shopping"
    override val description = "Lists active shopping list items."
    override val parametersSchema = """{"type":"object","properties":{},"required":[]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val dao = AppDatabase.getDatabase(context.appContext).memoryDao()
            val items = dao.getActiveShoppingItems()

            if (items.isEmpty()) {
                ToolResult.success("Shopping list is empty 🛒✨")
            } else {
                val grouped = items.groupBy { it.category }
                val lines = grouped.flatMap { (cat, products) ->
                    listOf("📦 $cat:") + products.map { item ->
                        val qty = if (item.quantity != null) " (${item.quantity})" else ""
                        "  • ${item.name}$qty [ID: ${item.id}]"
                    }
                }
                ToolResult.success("Shopping List:\n${lines.joinToString("\n")}")
            }
        } catch (e: Exception) {
            ToolResult.failure("Error: ${e.message}")
        }
    }
}

class MarkBoughtTool : Tool {
    override val name = "mark_bought"
    override val description = "Marks a shopping item as bought."
    override val parametersSchema = """{"type":"object","properties":{"id":{"type":"integer","description":"Item ID to mark bought"}},"required":["id"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val id = args["id"]?.jsonPrimitive?.content?.toLongOrNull()
                ?: return ToolResult.failure("Brak ID produktu")

            val dao = AppDatabase.getDatabase(context.appContext).memoryDao()
            dao.markBought(id)

            ToolResult.success("✅ Produkt #$id oznaczony jako kupiony")
        } catch (e: Exception) {
            ToolResult.failure("Błąd: ${e.message}")
        }
    }
}
