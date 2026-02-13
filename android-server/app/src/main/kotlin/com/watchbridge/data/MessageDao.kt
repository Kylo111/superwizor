package com.watchbridge.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Insert
    suspend fun insert(message: MessageEntity): Long

    @Query("SELECT * FROM messages ORDER BY receivedAt DESC")
    fun getAllMessages(): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY receivedAt DESC LIMIT 1")
    suspend fun getLastMessage(): MessageEntity?

    @Query("SELECT COUNT(*) FROM messages")
    suspend fun getMessageCount(): Int
}