package com.watchbridge.tools.impl

import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Weather tool using Open-Meteo free API (no API key required).
 */
class GetWeatherTool : Tool {
    override val name = "get_weather"
    override val description = "Pobiera aktualną pogodę i prognozę dla podanej lokalizacji (współrzędne lub nazwa miasta)."
    override val parametersSchema = """{"type":"object","properties":{"latitude":{"type":"number","description":"Szerokość geograficzna"},"longitude":{"type":"number","description":"Długość geograficzna"},"city":{"type":"string","description":"Alternatywnie: nazwa miasta (jeśli brak współrzędnych)"}},"required":[]}"""

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
    }

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = json.parseToJsonElement(arguments).jsonObject
            var lat = args["latitude"]?.jsonPrimitive?.float?.toDouble()
            var lon = args["longitude"]?.jsonPrimitive?.float?.toDouble()
            val city = args["city"]?.jsonPrimitive?.content

            // Geocode city to coordinates if needed
            if ((lat == null || lon == null) && city != null) {
                val geo = geocodeCity(city)
                if (geo != null) {
                    lat = geo.first
                    lon = geo.second
                } else {
                    return ToolResult.failure("Nie udało się znaleźć miasta: $city")
                }
            }

            if (lat == null || lon == null) {
                return ToolResult.failure("Podaj współrzędne lub nazwę miasta")
            }

            val url = "https://api.open-meteo.com/v1/forecast?" +
                "latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,wind_speed_10m,weather_code" +
                "&daily=temperature_2m_max,temperature_2m_min,weather_code&timezone=auto&forecast_days=3"

            val response: JsonObject = client.get(url).body()

            val current = response["current"]?.jsonObject
            val daily = response["daily"]?.jsonObject

            val temp = current?.get("temperature_2m")?.jsonPrimitive?.content ?: "?"
            val feels = current?.get("apparent_temperature")?.jsonPrimitive?.content ?: "?"
            val humidity = current?.get("relative_humidity_2m")?.jsonPrimitive?.content ?: "?"
            val wind = current?.get("wind_speed_10m")?.jsonPrimitive?.content ?: "?"
            val weatherCode = current?.get("weather_code")?.jsonPrimitive?.int ?: 0

            val locationLabel = city ?: "$lat, $lon"
            val description = weatherCodeToDescription(weatherCode)

            val result = buildString {
                appendLine("🌤 Pogoda — $locationLabel")
                appendLine("$description")
                appendLine("Temperatura: ${temp}°C (odczuwalna: ${feels}°C)")
                appendLine("Wilgotność: $humidity% | Wiatr: ${wind} km/h")

                if (daily != null) {
                    val dates = daily["time"]?.jsonArray
                    val maxTemps = daily["temperature_2m_max"]?.jsonArray
                    val minTemps = daily["temperature_2m_min"]?.jsonArray
                    val codes = daily["weather_code"]?.jsonArray

                    if (dates != null && dates.size > 1) {
                        appendLine("\nPrognoza:")
                        for (i in 1 until minOf(dates.size, 3)) {
                            val date = dates[i].jsonPrimitive.content
                            val max = maxTemps?.get(i)?.jsonPrimitive?.content ?: "?"
                            val min = minTemps?.get(i)?.jsonPrimitive?.content ?: "?"
                            val code = codes?.get(i)?.jsonPrimitive?.int ?: 0
                            appendLine("$date: ${weatherCodeToDescription(code)}, $min–${max}°C")
                        }
                    }
                }
            }

            ToolResult.success(result.trim())
        } catch (e: Exception) {
            ToolResult.failure("Błąd pobierania pogody: ${e.message}")
        }
    }

    private suspend fun geocodeCity(city: String): Pair<Double, Double>? {
        return try {
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=$city&count=1&language=pl"
            val response: JsonObject = client.get(url).body()
            val results = response["results"]?.jsonArray
            if (results.isNullOrEmpty()) return null
            val first = results[0].jsonObject
            val lat = first["latitude"]?.jsonPrimitive?.float?.toDouble() ?: return null
            val lon = first["longitude"]?.jsonPrimitive?.float?.toDouble() ?: return null
            Pair(lat, lon)
        } catch (e: Exception) {
            null
        }
    }

    private fun weatherCodeToDescription(code: Int): String {
        return when (code) {
            0 -> "☀️ Czyste niebo"
            1, 2, 3 -> "🌤 Częściowe zachmurzenie"
            45, 48 -> "🌫 Mgła"
            51, 53, 55 -> "🌦 Mżawka"
            61, 63, 65 -> "🌧 Deszcz"
            66, 67 -> "🌧❄ Marznący deszcz"
            71, 73, 75 -> "🌨 Śnieg"
            77 -> "❄ Grad śnieżny"
            80, 81, 82 -> "🌧 Przelotne opady"
            85, 86 -> "🌨 Przelotny śnieg"
            95 -> "⛈ Burza"
            96, 99 -> "⛈ Burza z gradem"
            else -> "🌤 Pogoda (kod: $code)"
        }
    }
}
