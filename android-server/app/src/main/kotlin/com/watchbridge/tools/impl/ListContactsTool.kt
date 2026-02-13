package com.watchbridge.tools.impl

import android.Manifest
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.core.content.ContextCompat
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class ListContactsTool : Tool {
    override val name = "list_contacts"
    override val description = "Wyszukuje kontakty z książki telefonicznej po nazwie. Zwraca imię, numer telefonu i email."
    override val parametersSchema = """{"type":"object","properties":{"query":{"type":"string","description":"Nazwa kontaktu do wyszukania (pełna lub częściowa)"}},"required":["query"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val query = args["query"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak zapytania")

            if (ContextCompat.checkSelfPermission(context.appContext, Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED) {
                return ToolResult.failure("Brak uprawnienia READ_CONTACTS")
            }

            val resolver = context.appContext.contentResolver
            val contacts = mutableListOf<String>()

            val cursor = resolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$query%"),
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME
            )

            cursor?.use {
                while (it.moveToNext()) {
                    val name = it.getString(0) ?: "—"
                    val number = it.getString(1) ?: "—"
                    contacts.add("$name: $number")
                }
            }

            if (contacts.isEmpty()) {
                ToolResult.success("Nie znaleziono kontaktów pasujących do \"$query\"")
            } else {
                ToolResult.success("Znalezione kontakty:\n${contacts.joinToString("\n")}")
            }
        } catch (e: Exception) {
            ToolResult.failure("Błąd wyszukiwania kontaktów: ${e.message}")
        }
    }
}
