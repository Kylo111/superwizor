package com.watchbridge.tools.impl

import android.Manifest
import android.content.pm.PackageManager
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

class SendSmsTool : Tool {
    override val name = "send_sms"
    override val description = "Wysyła wiadomość SMS na podany numer telefonu."
    override val parametersSchema = """{"type":"object","properties":{"phone_number":{"type":"string","description":"Numer telefonu odbiorcy"},"message":{"type":"string","description":"Treść wiadomości SMS"}},"required":["phone_number","message"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val phoneNumber = args["phone_number"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak numeru telefonu")
            val message = args["message"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak treści wiadomości")

            if (ContextCompat.checkSelfPermission(context.appContext, Manifest.permission.SEND_SMS)
                != PackageManager.PERMISSION_GRANTED) {
                return ToolResult.failure("Brak uprawnienia SEND_SMS")
            }

            val smsManager = SmsManager.getDefault()
            val parts = smsManager.divideMessage(message)
            smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)

            ToolResult.success("SMS wysłany do $phoneNumber (${message.length} znaków)")
        } catch (e: Exception) {
            ToolResult.failure("Błąd wysyłania SMS: ${e.message}")
        }
    }
}
