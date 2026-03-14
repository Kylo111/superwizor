package com.watchbridge.util

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log

/**
 * Detects device manufacturer and provides vendor-specific instructions
 * for disabling aggressive battery optimization that kills background services.
 */
object VendorBatteryHelper {

    private const val TAG = "VendorBattery"

    data class VendorInfo(
        val vendorName: String,
        val instructions: String,
        val settingsIntents: List<Intent>
    )

    /**
     * Get vendor-specific battery optimization info for the current device.
     * Returns null if the vendor has no known aggressive optimization.
     */
    fun getVendorInfo(): VendorInfo? {
        val manufacturer = Build.MANUFACTURER.lowercase()
        return when {
            manufacturer in listOf("xiaomi", "poco", "redmi") -> xiaomiInfo()
            manufacturer == "samsung" -> samsungInfo()
            manufacturer in listOf("huawei", "honor") -> huaweiInfo()
            manufacturer in listOf("oneplus", "realme", "oppo") -> oneplusInfo()
            else -> null
        }
    }

    /**
     * Try to open the vendor-specific battery settings.
     * Tries each intent in order until one succeeds.
     * Returns true if any intent was successfully launched.
     */
    fun tryOpenVendorBatterySettings(context: Context): Boolean {
        val info = getVendorInfo() ?: return false
        for (intent in info.settingsIntents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                Log.i(TAG, "Opened vendor settings via: ${intent.component ?: intent.action}")
                return true
            } catch (e: Exception) {
                Log.d(TAG, "Intent failed: ${intent.component ?: intent.action}")
            }
        }
        Log.w(TAG, "No vendor settings intent worked for ${Build.MANUFACTURER}")
        return false
    }

    private fun xiaomiInfo() = VendorInfo(
        vendorName = "Xiaomi / POCO / Redmi (MIUI / HyperOS)",
        instructions = """
            |1. Ustawienia → Aplikacje → Zarządzaj aplikacjami → Watch Bridge
            |   → Autostart: WŁĄCZ
            |
            |2. Ustawienia → Bateria → Oszczędzanie baterii
            |   → Watch Bridge → Brak ograniczeń
            |
            |3. Ustawienia → Aplikacje → Watch Bridge → Inne uprawnienia
            |   → Pokaż na ekranie blokady: WŁĄCZ
            |
            |4. W ostatnich aplikacjach: Przytrzymaj kafelek Watch Bridge
            |   → Zablokuj (ikona kłódki)
        """.trimMargin(),
        settingsIntents = listOf(
            // MIUI AutoStart manager
            Intent().apply {
                component = ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                )
            },
            // HyperOS AutoStart
            Intent().apply {
                component = ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.PermissionsEditorActivity"
                )
            },
            // Battery saver settings
            Intent().apply {
                component = ComponentName(
                    "com.miui.powerkeeper",
                    "com.miui.powerkeeper.ui.HiddenAppsContainerManagementActivity"
                )
            }
        )
    )

    private fun samsungInfo() = VendorInfo(
        vendorName = "Samsung (One UI)",
        instructions = """
            |1. Ustawienia → Pielęgnacja baterii i urządzenia → Bateria
            |   → Limity użycia w tle → Nigdy nieusypiane aplikacje
            |   → Dodaj Watch Bridge
            |
            |2. Ustawienia → Aplikacje → Watch Bridge
            |   → Bateria → Nie ograniczaj
        """.trimMargin(),
        settingsIntents = listOf(
            Intent().apply {
                component = ComponentName(
                    "com.samsung.android.lool",
                    "com.samsung.android.sm.battery.ui.BatteryActivity"
                )
            },
            Intent().apply {
                component = ComponentName(
                    "com.samsung.android.lool",
                    "com.samsung.android.sm.ui.battery.BatteryActivity"
                )
            }
        )
    )

    private fun huaweiInfo() = VendorInfo(
        vendorName = "Huawei / Honor (EMUI)",
        instructions = """
            |1. Ustawienia → Bateria → Uruchamianie aplikacji
            |   → Watch Bridge → Wyłącz automatyczne zarządzanie
            |   → Włącz: Auto-uruchomienie, Uruchamianie wtórne, Działanie w tle
            |
            |2. Ustawienia → Aplikacje → Uruchom → Watch Bridge
            |   → Zarządzaj ręcznie → Włącz wszystkie opcje
        """.trimMargin(),
        settingsIntents = listOf(
            Intent().apply {
                component = ComponentName(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                )
            },
            Intent().apply {
                component = ComponentName(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.optimize.process.ProtectActivity"
                )
            }
        )
    )

    private fun oneplusInfo() = VendorInfo(
        vendorName = "OnePlus / Realme / OPPO (ColorOS / OxygenOS)",
        instructions = """
            |1. Ustawienia → Bateria → Optymalizacja baterii
            |   → Watch Bridge → Nie optymalizuj
            |
            |2. Ustawienia → Aplikacje → Watch Bridge
            |   → Zezwalaj na działanie w tle: WŁĄCZ
            |   → Automatyczne uruchamianie: WŁĄCZ
            |
            |3. W ostatnich aplikacjach: Przytrzymaj kafelek Watch Bridge
            |   → Zablokuj
        """.trimMargin(),
        settingsIntents = listOf(
            Intent().apply {
                component = ComponentName(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.startupapp.StartupAppListActivity"
                )
            },
            Intent().apply {
                component = ComponentName(
                    "com.oneplus.security",
                    "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"
                )
            }
        )
    )
}
