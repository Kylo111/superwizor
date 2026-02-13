package com.watchbridge.tools.impl

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import androidx.core.app.ActivityCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.JsonPrimitive
import java.util.Locale

class GetLocationTool : Tool {
    override val name = "get_current_location"
    override val description = "Pobiera aktualną lokalizację urządzenia (szerokość, długość i adres)."
    override val parametersSchema = """{"type":"object","properties":{},"required":[]}"""

    @SuppressLint("MissingPermission")
    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        val appContext = context.appContext

        if (ActivityCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED &&
            ActivityCompat.checkSelfPermission(
                appContext,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            return ToolResult.failure("Brak uprawnień do lokalizacji. Użytkownik musi zezwolić w Ustawieniach.")
        }

        return try {
            val fusedLocationClient = LocationServices.getFusedLocationProviderClient(appContext)
            
            // Try explicit current location first (fresh)
            // Use CancellationToken to avoid hanging forever
            val cancellationTokenSource = CancellationTokenSource()
            
            val location: Location? = try {
                 fusedLocationClient.getCurrentLocation(
                    Priority.PRIORITY_HIGH_ACCURACY,
                    cancellationTokenSource.token
                ).await()
            } catch (e: Exception) {
                // Fallback to last known
                fusedLocationClient.lastLocation.await()
            }

            if (location == null) {
                return ToolResult.failure("Nie udało się pobrać lokalizacji (GPS może być wyłączony).")
            }

            val lat = location.latitude
            val lon = location.longitude
            var addressString = "Brak adresu"

            try {
                val geocoder = Geocoder(appContext, Locale.getDefault())
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(lat, lon, 1)
                if (!addresses.isNullOrEmpty()) {
                    val addr = addresses[0]
                    addressString = addr.getAddressLine(0) ?: "Nieznany adres"
                }
            } catch (e: Exception) {
                addressString = "Błąd dekodowania adresu: ${e.message}"
            }

            val output = """
                Lokalizacja: $lat, $lon
                Adres: $addressString
                Dokładność: ${location.accuracy}m
            """.trimIndent()

            ToolResult.success(output)

        } catch (e: Exception) {
            ToolResult.failure("Błąd pobierania lokalizacji: ${e.message}")
        }
    }
}
