package com.watchbridge

import android.app.Application
import com.watchbridge.data.AppDatabase
import com.watchbridge.data.MessageRepository
import com.watchbridge.data.memory.MemoryRepository

class WatchBridgeApplication : Application() {

    val database by lazy { AppDatabase.getDatabase(this) }
    val messageRepository by lazy { MessageRepository(database.messageDao()) }
    val memoryRepository by lazy { MemoryRepository(database.memoryDao()) }
}