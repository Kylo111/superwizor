package com.watchbridge.data.memory

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {

    // ──────────────────── UserCard ────────────────────

    @Query("SELECT * FROM user_card ORDER BY category, key")
    suspend fun getAllUserCards(): List<UserCardEntity>

    @Query("SELECT * FROM user_card WHERE category = :category ORDER BY key")
    suspend fun getUserCardsByCategory(category: String): List<UserCardEntity>

    @Query("SELECT * FROM user_card WHERE key = :key LIMIT 1")
    suspend fun getUserCardByKey(key: String): UserCardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUserCard(entity: UserCardEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUserCards(entities: List<UserCardEntity>)

    @Query("DELETE FROM user_card WHERE key = :key")
    suspend fun deleteUserCard(key: String)

    // ──────────────────── ReflectiveMemory ────────────────────

    @Query("SELECT * FROM reflective_memory WHERE id = 1 LIMIT 1")
    suspend fun getReflectiveMemory(): ReflectiveMemoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReflectiveMemory(entity: ReflectiveMemoryEntity)

    // ──────────────────── TaskBuffer (Session Context) ────────────────────

    @Query("SELECT * FROM task_buffer WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getSessionBuffer(sessionId: String): List<TaskBufferEntity>

    @Query("SELECT * FROM task_buffer ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentBuffer(limit: Int = 20): List<TaskBufferEntity>

    @Insert
    suspend fun insertBufferEntry(entity: TaskBufferEntity): Long

    @Query("DELETE FROM task_buffer WHERE sessionId = :sessionId")
    suspend fun clearSession(sessionId: String)

    @Query("DELETE FROM task_buffer WHERE id NOT IN (SELECT id FROM task_buffer ORDER BY timestamp DESC LIMIT :keep)")
    suspend fun trimBuffer(keep: Int = 50)

    // ──────────────────── InteractionHistory ────────────────────

    @Query("SELECT * FROM interaction_history ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentInteractions(limit: Int = 50): List<InteractionHistoryEntity>

    @Query("SELECT * FROM interaction_history ORDER BY timestamp DESC")
    fun observeInteractions(): Flow<List<InteractionHistoryEntity>>

    @Insert
    suspend fun insertInteraction(entity: InteractionHistoryEntity): Long

    @Query("SELECT COUNT(*) FROM interaction_history")
    suspend fun getInteractionCount(): Int

    @Query("DELETE FROM interaction_history WHERE timestamp < :beforeTimestamp")
    suspend fun deleteOldInteractions(beforeTimestamp: Long)

    // ──────────────────── MetaSummary ────────────────────

    @Query("SELECT * FROM meta_summary WHERE id = 1 LIMIT 1")
    suspend fun getMetaSummary(): MetaSummaryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMetaSummary(entity: MetaSummaryEntity)

    // ──────────────────── TodoItems ────────────────────

    @Query("SELECT * FROM todo_items WHERE done = 0 ORDER BY CASE priority WHEN 'urgent' THEN 0 WHEN 'high' THEN 1 WHEN 'normal' THEN 2 WHEN 'low' THEN 3 END, createdAt DESC")
    suspend fun getActiveTodos(): List<TodoItemEntity>

    @Query("SELECT * FROM todo_items ORDER BY createdAt DESC")
    suspend fun getAllTodos(): List<TodoItemEntity>

    @Insert
    suspend fun insertTodo(entity: TodoItemEntity): Long

    @Update
    suspend fun updateTodo(entity: TodoItemEntity)

    @Query("UPDATE todo_items SET done = 1, completedAt = :completedAt WHERE id = :id")
    suspend fun completeTodo(id: Long, completedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM todo_items WHERE id = :id")
    suspend fun deleteTodo(id: Long)

    // ──────────────────── ShoppingItems ────────────────────

    @Query("SELECT * FROM shopping_items WHERE bought = 0 ORDER BY category, name")
    suspend fun getActiveShoppingItems(): List<ShoppingItemEntity>

    @Query("SELECT * FROM shopping_items ORDER BY createdAt DESC")
    suspend fun getAllShoppingItems(): List<ShoppingItemEntity>

    @Insert
    suspend fun insertShoppingItem(entity: ShoppingItemEntity): Long

    @Update
    suspend fun updateShoppingItem(entity: ShoppingItemEntity)

    @Query("UPDATE shopping_items SET bought = 1 WHERE id = :id")
    suspend fun markBought(id: Long)

    @Query("DELETE FROM shopping_items WHERE bought = 1")
    suspend fun clearBoughtItems()

    @Query("DELETE FROM shopping_items WHERE id = :id")
    suspend fun deleteShoppingItem(id: Long)
}
