package com.watchbridge

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            try {
                val serviceIntent = Intent(context, WatchBridgeService::class.java)
                context.startForegroundService(serviceIntent)
                // Also restart the guard alarm chain
                ServiceGuardReceiver.schedule(context)
            } catch (e: Exception) {
                Log.e("BootReceiver", "Failed to start WatchBridgeService on boot", e)
            }
        }
    }
}