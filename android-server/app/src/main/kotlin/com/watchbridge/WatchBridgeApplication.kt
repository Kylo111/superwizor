package com.watchbridge

import android.app.Application
import com.watchbridge.data.AppDatabase
import com.watchbridge.data.MessageRepository
import com.watchbridge.data.memory.MemoryRepository
import com.watchbridge.workers.ServiceWatchdog

class WatchBridgeApplication : Application() {

    val database by lazy { AppDatabase.getDatabase(this) }
    val messageRepository by lazy { MessageRepository(database.messageDao()) }
    val memoryRepository by lazy { MemoryRepository(database.memoryDao()) }

    override fun onCreate() {
        super.onCreate()
        // Enqueue watchdog — ensures service stays alive even if Android kills it
        ServiceWatchdog.enqueue(this)
    }
}