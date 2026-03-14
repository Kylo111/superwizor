package com.watchbridge.tools.impl

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Navigate to a destination using Google Maps.
 */
class NavigateToTool : Tool {
    override val name = "navigate_to"
    override val description = "Launches Google Maps navigation to the specified destination."
    override val parametersSchema = """{"type":"object","properties":{"destination":{"type":"string","description":"Target address or place name"},"mode":{"type":"string","description":"Mode: driving|walking|bicycling|transit (default: driving)"}},"required":["destination"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val destination = args["destination"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Missing destination")
            val mode = args["mode"]?.jsonPrimitive?.content ?: "driving"

            val modeCode = when (mode) {
                "walking" -> "w"
                "bicycling" -> "b"
                "transit" -> "r"
                else -> "d"
            }

            Log.i("NavigateToTool", "Launches Navigation Proxy to: $destination (mode: $modeCode)")
            
            val resultDeferred = CompletableDeferred<ToolResult>()
            
            Handler(Looper.getMainLooper()).post {
                try {
                    // Use NavigationProxyActivity to handle wake-up logic
                    val proxyIntent = Intent(context.appContext, com.watchbridge.ui.NavigationProxyActivity::class.java).apply {
                        putExtra("destination", destination)
                        putExtra("mode_code", modeCode)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    }

                    // Try direct launch first (Requires SYSTEM_ALERT_WINDOW — we have it)
                    var directSuccess = false
                    try {
                        Log.i("NavigateToTool", "Attempting direct startActivity for Proxy")
                        context.appContext.startActivity(proxyIntent)
                        directSuccess = true
                    } catch (e: Exception) {
                        Log.w("NavigateToTool", "Direct startActivity failed: ${e.message}. Trying PendingIntent.")
                    }
                    
                    if (!directSuccess) {
                        // Fallback: PendingIntent with BAL opt-in (Android 14+)
                        val options = android.app.ActivityOptions.makeBasic()
                        if (Build.VERSION.SDK_INT >= 34) {
                            try {
                                val method = android.app.ActivityOptions::class.java.getMethod(
                                    "setPendingIntentBackgroundActivityStartMode", 
                                    Int::class.javaPrimitiveType
                                )
                                method.invoke(options, 1) // MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                            } catch (ignore: Exception) {}
                        }

                        val pendingIntent = PendingIntent.getActivity(
                            context.appContext,
                            System.currentTimeMillis().toInt(),
                            proxyIntent,
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                            options.toBundle()
                        )
                        
                        pendingIntent.send()
                    }
                    
                    Toast.makeText(context.appContext, "Navigation: $destination", Toast.LENGTH_SHORT).show()
                    resultDeferred.complete(ToolResult.success("🗺 Started navigation to: $destination. If it didn't open, ensure screen is on."))
                } catch (e: Exception) {
                    Log.e("NavigateToTool", "Critical error launch: ${e.message}", e)
                    resultDeferred.complete(ToolResult.failure("Launch error: ${e.message}"))
                }
            }

            resultDeferred.await()
        } catch (e: Exception) {
            ToolResult.failure("Navigation error: ${e.message}")
        }
    }
}

/**
 * Get directions via Google Directions API (for public transport).
 */
class GetDirectionsTool : Tool {
    override val name = "get_directions"
    override val description = "Gets directions using Google Directions API (useful for public transport logic)."
    override val parametersSchema = """{"type":"object","properties":{"origin":{"type":"string","description":"Start address or 'current'"},"destination":{"type":"string","description":"Target address"},"mode":{"type":"string","description":"Mode: transit|driving|walking|bicycling (default: transit)"},"departure_time":{"type":"string","description":"Optional: departure time HH:MM (default: now)"}},"required":["origin","destination"]}"""

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
    }

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = json.parseToJsonElement(arguments).jsonObject
            val origin = args["origin"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Missing origin")
            val destination = args["destination"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Missing destination")
            val mode = args["mode"]?.jsonPrimitive?.content ?: "transit"
            val departureTimeParam = args["departure_time"]?.jsonPrimitive?.content

            val apiKey = context.settings.googleDirectionsApiKey
            if (apiKey.isBlank()) {
                return ToolResult.failure("Missing Google Directions API Key")
            }

            // Parse departure_time: "HH:MM" → Unix timestamp, or default to "now"
            val departureTimeValue = if (!departureTimeParam.isNullOrBlank()) {
                try {
                    val parts = departureTimeParam.split(":")
                    if (parts.size == 2) {
                        val cal = java.util.Calendar.getInstance()
                        cal.set(java.util.Calendar.HOUR_OF_DAY, parts[0].toInt())
                        cal.set(java.util.Calendar.MINUTE, parts[1].toInt())
                        cal.set(java.util.Calendar.SECOND, 0)
                        // If the time is in the past today, move to tomorrow
                        if (cal.timeInMillis < System.currentTimeMillis()) {
                            cal.add(java.util.Calendar.DAY_OF_YEAR, 1)
                        }
                        (cal.timeInMillis / 1000).toString()
                    } else {
                        "now"
                    }
                } catch (_: Exception) {
                    "now"
                }
            } else {
                "now"
            }

            val url = "https://maps.googleapis.com/maps/api/directions/json?" +
                "origin=${Uri.encode(origin)}" +
                "&destination=${Uri.encode(destination)}" +
                "&mode=$mode" +
                "&language=pl" +
                "&departure_time=$departureTimeValue" +
                "&alternatives=true" +
                "&key=$apiKey"

            val response: JsonObject = client.get(url).body()
            val routes = response["routes"]?.jsonArray

            if (routes.isNullOrEmpty()) {
                val status = response["status"]?.jsonPrimitive?.content
                return ToolResult.failure("No route found ($status)")
            }

            val result = buildString {
                routes.forEachIndexed { idx, route ->
                    val leg = route.jsonObject["legs"]?.jsonArray?.get(0)?.jsonObject
                        ?: return@forEachIndexed

                    val duration = leg["duration"]?.jsonObject?.get("text")?.jsonPrimitive?.content ?: "?"
                    val distance = leg["distance"]?.jsonObject?.get("text")?.jsonPrimitive?.content ?: "?"
                    val startAddr = leg["start_address"]?.jsonPrimitive?.content ?: origin
                    val endAddr = leg["end_address"]?.jsonPrimitive?.content ?: destination

                    val departureTime = leg["departure_time"]?.jsonObject?.get("text")?.jsonPrimitive?.content
                    val arrivalTime = leg["arrival_time"]?.jsonObject?.get("text")?.jsonPrimitive?.content

                    val steps = leg["steps"]?.jsonArray?.mapNotNull { step ->
                        val stepObj = step.jsonObject
                        val instruction = stepObj["html_instructions"]?.jsonPrimitive?.content
                            ?.replace(Regex("<[^>]*>"), "") // strip HTML
                        val stepDuration = stepObj["duration"]?.jsonObject?.get("text")?.jsonPrimitive?.content
                        val transitDetails = stepObj["transit_details"]?.jsonObject
                        val line = transitDetails?.get("line")?.jsonObject
                        val lineName = line?.get("short_name")?.jsonPrimitive?.content
                            ?: line?.get("name")?.jsonPrimitive?.content

                        val stepDepartTime = transitDetails?.get("departure_time")?.jsonObject?.get("text")?.jsonPrimitive?.content
                        val stepArriveTime = transitDetails?.get("arrival_time")?.jsonObject?.get("text")?.jsonPrimitive?.content
                        val departStop = transitDetails?.get("departure_stop")?.jsonObject?.get("name")?.jsonPrimitive?.content
                        val arriveStop = transitDetails?.get("arrival_stop")?.jsonObject?.get("name")?.jsonPrimitive?.content
                        val numStops = transitDetails?.get("num_stops")?.jsonPrimitive?.content

                        if (lineName != null) {
                            val timeInfo = if (stepDepartTime != null && stepArriveTime != null) " [$stepDepartTime → $stepArriveTime]" else ""
                            val stopsInfo = if (numStops != null) " ($numStops stops)" else ""
                            val fromTo = if (departStop != null && arriveStop != null) " from $departStop to $arriveStop" else ""
                            "🚌 $lineName:$timeInfo$fromTo$stopsInfo ($stepDuration)"
                        } else {
                            "🚶 $instruction ($stepDuration)"
                        }
                    }

                    if (idx > 0) appendLine()
                    appendLine("🗺 Option ${idx + 1}: $startAddr → $endAddr")
                    if (departureTime != null) appendLine("🕐 Dep: $departureTime")
                    if (arrivalTime != null) appendLine("🏁 Arr: $arrivalTime")
                    appendLine("⏱ Duration: $duration | 📏 Distance: $distance")
                    if (steps != null) {
                        appendLine("Steps:")
                        steps.forEach { appendLine("  $it") }
                    }
                }
            }

            ToolResult.success(result.trim())
        } catch (e: Exception) {
            ToolResult.failure("Error: ${e.message}")
        }
    }
}

/**
 * Search nearby places using Google Places Text Search API.
 */
class SearchPlacesTool : Tool {
    override val name = "search_places"
    override val description = "Searches for nearby places (restaurants, shops, etc.) using Google Places API."
    override val parametersSchema = """{"type":"object","properties":{"query":{"type":"string","description":"Search query e.g. 'pharmacy'"},"location":{"type":"string","description":"Target location: 'lat,lng' or city name (optional)"},"radius":{"type":"integer","description":"Search radius in meters (default 5000)"}},"required":["query"]}"""

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
    }

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val query = args["query"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak zapytania")
            val location = args["location"]?.jsonPrimitive?.content
            val radius = args["radius"]?.jsonPrimitive?.content?.toIntOrNull() ?: 5000

            val apiKey = context.settings.googleDirectionsApiKey
            if (apiKey.isBlank()) {
                return ToolResult.failure("Brak klucza Google API — skonfiguruj w Ustawieniach")
            }

            var finalQuery = query
            var finalLocation: String? = null
            
            // Check if location is lat,lng (allow optional spaces)
            if (location != null) {
                if (location.matches(Regex("^-?\\d+(\\.\\d+)?\\s*,\\s*-?\\d+(\\.\\d+)?$"))) {
                    finalLocation = location
                } else {
                    // It's a text address (e.g. city name) -> append to query
                    finalQuery = "$query w $location"
                }
            }

            var url = "https://maps.googleapis.com/maps/api/place/textsearch/json?" +
                "query=${Uri.encode(finalQuery)}" +
                "&language=pl" +
                "&key=$apiKey"

            if (finalLocation != null) {
                url += "&location=${Uri.encode(finalLocation)}&radius=$radius"
            }

            val response: JsonObject = client.get(url).body()
            val results = response["results"]?.jsonArray

            if (results.isNullOrEmpty()) {
                return ToolResult.success("Nie znaleziono miejsc dla \"$query\"")
            }

            val places = results.take(5).map { place ->
                val p = place.jsonObject
                val name = p["name"]?.jsonPrimitive?.content ?: "—"
                val address = p["formatted_address"]?.jsonPrimitive?.content ?: ""
                val rating = p["rating"]?.jsonPrimitive?.content
                val openNow = p["opening_hours"]?.jsonObject?.get("open_now")?.jsonPrimitive?.content

                val ratingStr = if (rating != null) " ⭐$rating" else ""
                val openStr = when (openNow) {
                    "true" -> " 🟢otwarte"
                    "false" -> " 🔴zamknięte"
                    else -> ""
                }
                "📍 $name$ratingStr$openStr\n   $address"
            }

            ToolResult.success("Znalezione miejsca:\n${places.joinToString("\n\n")}")
        } catch (e: Exception) {
            ToolResult.failure("Błąd wyszukiwania: ${e.message}")
        }
    }
}
