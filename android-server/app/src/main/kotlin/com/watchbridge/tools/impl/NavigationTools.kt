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
    override val description = "Uruchamia nawigację w Google Maps do podanego adresu lub celu."
    override val parametersSchema = """{"type":"object","properties":{"destination":{"type":"string","description":"Adres lub nazwa miejsca docelowego"},"mode":{"type":"string","description":"Tryb: driving|walking|bicycling|transit (domyślnie driving)"}},"required":["destination"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val destination = args["destination"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak celu")
            val mode = args["mode"]?.jsonPrimitive?.content ?: "driving"

            val modeCode = when (mode) {
                "walking" -> "w"
                "bicycling" -> "b"
                "transit" -> "r"
                else -> "d"
            }

            Log.i("NavigateToTool", "Uruchamiam Proxy nawigacji do: $destination (tryb: $modeCode)")
            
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
                    
                    Toast.makeText(context.appContext, "Uruchamiam: $destination", Toast.LENGTH_SHORT).show()
                    resultDeferred.complete(ToolResult.success("🗺 Uruchomiłem nawigację do: $destination. Jeżeli nawigacja się nie uruchomiła, spróbuj jeszcze raz z aktywnym ekranem."))
                } catch (e: Exception) {
                    Log.e("NavigateToTool", "Critical error launch: ${e.message}", e)
                    resultDeferred.complete(ToolResult.failure("Błąd uruchamiania: ${e.message}"))
                }
            }

            resultDeferred.await()
        } catch (e: Exception) {
            ToolResult.failure("Błąd nawigacji: ${e.message}")
        }
    }
}

/**
 * Get directions via Google Directions API (for public transport).
 */
class GetDirectionsTool : Tool {
    override val name = "get_directions"
    override val description = "Pobiera trasę komunikacją miejską (lub innym środkiem) z Google Directions API."
    override val parametersSchema = """{"type":"object","properties":{"origin":{"type":"string","description":"Punkt startowy (adres lub 'current' dla bieżącej lokalizacji)"},"destination":{"type":"string","description":"Punkt docelowy"},"mode":{"type":"string","description":"Tryb: transit|driving|walking|bicycling (domyślnie transit)"},"departure_time":{"type":"string","description":"Opcjonalnie: czas odjazdu w formacie HH:MM (domyślnie teraz)"}},"required":["origin","destination"]}"""

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
    }

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = json.parseToJsonElement(arguments).jsonObject
            val origin = args["origin"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak punktu startowego")
            val destination = args["destination"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak celu")
            val mode = args["mode"]?.jsonPrimitive?.content ?: "transit"

            val apiKey = context.settings.googleDirectionsApiKey
            if (apiKey.isBlank()) {
                return ToolResult.failure("Brak klucza Google Directions API — skonfiguruj w Ustawieniach")
            }

            val url = "https://maps.googleapis.com/maps/api/directions/json?" +
                "origin=${Uri.encode(origin)}" +
                "&destination=${Uri.encode(destination)}" +
                "&mode=$mode" +
                "&language=pl" +
                "&departure_time=now" +
                "&key=$apiKey"

            val response: JsonObject = client.get(url).body()
            val routes = response["routes"]?.jsonArray

            if (routes.isNullOrEmpty()) {
                val status = response["status"]?.jsonPrimitive?.content
                return ToolResult.failure("Nie znaleziono trasy ($status)")
            }

            val leg = routes[0].jsonObject["legs"]?.jsonArray?.get(0)?.jsonObject
                ?: return ToolResult.failure("Brak danych o trasie")

            val duration = leg["duration"]?.jsonObject?.get("text")?.jsonPrimitive?.content ?: "?"
            val distance = leg["distance"]?.jsonObject?.get("text")?.jsonPrimitive?.content ?: "?"
            val startAddr = leg["start_address"]?.jsonPrimitive?.content ?: origin
            val endAddr = leg["end_address"]?.jsonPrimitive?.content ?: destination

            // Extract departure/arrival times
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

                // Extract per-step departure/arrival
                val stepDepartTime = transitDetails?.get("departure_time")?.jsonObject?.get("text")?.jsonPrimitive?.content
                val stepArriveTime = transitDetails?.get("arrival_time")?.jsonObject?.get("text")?.jsonPrimitive?.content
                val departStop = transitDetails?.get("departure_stop")?.jsonObject?.get("name")?.jsonPrimitive?.content
                val arriveStop = transitDetails?.get("arrival_stop")?.jsonObject?.get("name")?.jsonPrimitive?.content
                val numStops = transitDetails?.get("num_stops")?.jsonPrimitive?.content

                if (lineName != null) {
                    val timeInfo = if (stepDepartTime != null && stepArriveTime != null) " [$stepDepartTime → $stepArriveTime]" else ""
                    val stopsInfo = if (numStops != null) " ($numStops przyst.)" else ""
                    val fromTo = if (departStop != null && arriveStop != null) " z $departStop do $arriveStop" else ""
                    "🚌 $lineName:$timeInfo$fromTo$stopsInfo ($stepDuration)"
                } else {
                    "🚶 $instruction ($stepDuration)"
                }
            }

            val result = buildString {
                appendLine("🗺 Trasa: $startAddr → $endAddr")
                if (departureTime != null) appendLine("🕐 Odjazd: $departureTime")
                if (arrivalTime != null) appendLine("🏁 Przyjazd: $arrivalTime")
                appendLine("⏱ Czas podróży: $duration | 📏 Dystans: $distance")
                if (steps != null) {
                    appendLine("\nKroki:")
                    steps.forEach { appendLine("  $it") }
                }
            }

            ToolResult.success(result.trim())
        } catch (e: Exception) {
            ToolResult.failure("Błąd: ${e.message}")
        }
    }
}

/**
 * Search nearby places using Google Places Text Search API.
 */
class SearchPlacesTool : Tool {
    override val name = "search_places"
    override val description = "Wyszukuje miejsca (restauracje, sklepy, apteki, etc.) w okolicy podanej lokalizacji."
    override val parametersSchema = """{"type":"object","properties":{"query":{"type":"string","description":"Zapytanie, np. 'apteka', 'restauracja włoska'"},"location":{"type":"string","description":"Lokalizacja: 'lat,lng' lub nazwa miasta (opcjonalnie)"},"radius":{"type":"integer","description":"Promień wyszukiwania w metrach (domyślnie 5000)"}},"required":["query"]}"""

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
