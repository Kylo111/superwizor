package com.watchbridge.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.widget.Toast

/**
 * A trampoline activity to bypass Background Activity Start restrictions.
 * The Service starts this Activity (allowed because of SYSTEM_ALERT_WINDOW),
 * and this Activity (now in foreground) starts Google Maps.
 */
class NavigationProxyActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        try {
            val destination = intent.getStringExtra("destination")
            val modeCode = intent.getStringExtra("mode_code") ?: "d"
            
            Log.i("NavigationProxy", "Proxy launching navigation to: $destination")

            if (destination != null) {
                val uri = Uri.parse("google.navigation:q=${Uri.encode(destination)}&mode=$modeCode")
                val mapIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage("com.google.android.apps.maps")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                
                startActivity(mapIntent)
            } else {
                Log.e("NavigationProxy", "Destination is null")
            }
        } catch (e: Exception) {
            Log.e("NavigationProxy", "Failed to launch maps", e)
            Toast.makeText(this, "Błąd uruchamiania map: ${e.message}", Toast.LENGTH_SHORT).show()
        } finally {
            // Give window manager time to process TURN_SCREEN_ON flags
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                finish()
                overridePendingTransition(0, 0)
            }, 1500)
        }
    }
}
