package com.watchbridge.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.watchbridge.data.memory.InteractionHistoryEntity
import com.watchbridge.data.memory.MemoryDao
import com.watchbridge.data.memory.MetaSummaryEntity
import com.watchbridge.data.memory.ReflectiveMemoryEntity
import com.watchbridge.data.memory.ShoppingItemEntity
import com.watchbridge.data.memory.TaskBufferEntity
import com.watchbridge.data.memory.TodoItemEntity
import com.watchbridge.data.memory.UserCardEntity

@Database(
    entities = [
        MessageEntity::class,
        UserCardEntity::class,
        ReflectiveMemoryEntity::class,
        TaskBufferEntity::class,
        InteractionHistoryEntity::class,
        MetaSummaryEntity::class,
        TodoItemEntity::class,
        ShoppingItemEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
    abstract fun memoryDao(): MemoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "watch_bridge_database"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}