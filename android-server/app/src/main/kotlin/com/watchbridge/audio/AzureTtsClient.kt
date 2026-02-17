package com.watchbridge.audio

import android.content.Context
import android.util.Log
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class AzureTtsClient(
    private val apiKey: String,
    private val region: String,
    private val context: Context? = null
) {
    companion object {
        private const val TAG = "AzureTtsClient"
    }

    private val client = HttpClient(OkHttp) {
        expectSuccess = true
    }

    suspend fun synthesize(text: String, voiceName: String, style: String? = null): ByteArray? {
        if (apiKey.isBlank() || region.isBlank()) {
            Log.e(TAG, "Azure TTS denied: Missing API Key or Region")
            return null
        }

        return withContext(Dispatchers.IO) {
            try {
                // SSML Construction
                val ssml = buildSsml(text, voiceName, style)
                val url = "https://$region.tts.speech.microsoft.com/cognitiveservices/v1"
                
                val response = client.post(url) {
                    header("Ocp-Apim-Subscription-Key", apiKey)
                    header("X-Microsoft-OutputFormat", "audio-16khz-128kbitrate-mono-mp3")
                    header("User-Agent", "WatchBridge")
                    header("Content-Type", "application/ssml+xml") // specific needed by Azure
                    setBody(ssml)
                }

                if (response.status.value !in 200..299) {
                     val err = "Azure TTS HTTP ${response.status}: ${response.body<String>()}"
                     Log.e(TAG, err)
                     // Log to context file if possible
                     try {
                         if (context != null) {
                             File(context.filesDir, "azure_tts_error.txt").appendText("HTTP Error: $err\n")
                         }
                     } catch (ignored: Exception) {}
                     throw RuntimeException(err)
                }
                
                response.body<ByteArray>()
            } catch (e: Exception) {
                val errorMsg = "TTS Synthesis failed: ${e.message}"
                Log.e(TAG, errorMsg, e)
                try {
                     // Log to file for debugging
                     val logFile = if (context != null) File(context.filesDir, "azure_tts_error.txt") else File("/data/data/com.watchbridge/files/azure_tts_error.txt")
                     logFile.parentFile?.mkdirs()
                     logFile.appendText("${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(java.util.Date())}: $errorMsg\n${e.stackTraceToString()}\n")
                } catch (ignored: Exception) {
                    Log.e(TAG, "Failed to write error log", ignored)
                }
                null
            }
        }
    }

    private fun buildSsml(text: String, voiceName: String, style: String?): String {
        // XML Escape
        val escapedText = text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

        // Wraps in mstts:express-as if style is present
        val content = if (!style.isNullOrBlank()) {
            """<mstts:express-as style="$style">$escapedText</mstts:express-as>"""
        } else {
            escapedText
        }

        return """
            <speak version='1.0' xml:lang='en-US' xmlns:mstts='https://www.w3.org/2001/mstts'>
                <voice xml:lang='en-US' xml:gender='Female' name='$voiceName'>
                    $content
                </voice>
            </speak>
        """.trimIndent()
    }
}
