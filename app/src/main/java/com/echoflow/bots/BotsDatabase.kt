package com.echoflow.bots

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface BotDao {
    @Query("SELECT * FROM bots ORDER BY pinned DESC, updatedAt DESC")
    fun observeAll(): Flow<List<Bot>>

    @Query("SELECT * FROM bots ORDER BY pinned DESC, updatedAt DESC")
    suspend fun all(): List<Bot>

    @Query("SELECT * FROM bots WHERE id = :id")
    suspend fun get(id: String): Bot?

    @Query("SELECT * FROM bots WHERE id = :id")
    fun observe(id: String): Flow<Bot?>

    @Upsert suspend fun upsert(bot: Bot)

    @Query("DELETE FROM bots WHERE id = :id")
    suspend fun delete(id: String)

    @Query("UPDATE bots SET memory = :memory, updatedAt = :now WHERE id = :id")
    suspend fun setMemory(id: String, memory: String, now: Long = System.currentTimeMillis())
}

@Dao
interface BotChatDao {
    @Query("SELECT * FROM bot_chats ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<BotChat>>

    @Query("SELECT * FROM bot_chats WHERE id = :id")
    suspend fun get(id: String): BotChat?

    @Query("SELECT * FROM bot_chats WHERE id = :id")
    fun observe(id: String): Flow<BotChat?>

    @Query("SELECT * FROM bot_chats ORDER BY updatedAt DESC")
    suspend fun all(): List<BotChat>

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insert(chat: BotChat)
    @Update suspend fun update(chat: BotChat)
    @Delete suspend fun delete(chat: BotChat)

    @Query("UPDATE bot_chats SET preview = :preview, updatedAt = :now, unread = :unread WHERE id = :id")
    suspend fun touch(id: String, preview: String, unread: Boolean, now: Long = System.currentTimeMillis())

    @Query("UPDATE bot_chats SET unread = 0 WHERE id = :id")
    suspend fun markRead(id: String)
}

@Dao
interface BotMessageDao {
    @Query("SELECT * FROM bot_messages WHERE chatId = :chatId ORDER BY createdAt ASC")
    fun observe(chatId: String): Flow<List<BotMessage>>

    @Query("SELECT * FROM bot_messages WHERE chatId = :chatId ORDER BY createdAt ASC")
    suspend fun list(chatId: String): List<BotMessage>

    @Query("SELECT * FROM bot_messages WHERE id = :id")
    suspend fun get(id: String): BotMessage?

    @Upsert suspend fun upsert(message: BotMessage)

    @Query("DELETE FROM bot_messages WHERE chatId = :chatId")
    suspend fun deleteChat(chatId: String)

    /** Replies left mid-flight by a killed process; shown as stopped rather than spinning forever. */
    @Query("UPDATE bot_messages SET status = 'stopped' WHERE status IN ('working', 'waiting')")
    suspend fun stopOrphans()
}

/**
 * Bots live in their own database so the feature never touches the chat schema's long migration
 * chain, and so clearing bots can't disturb conversations.
 */
@Database(entities = [Bot::class, BotChat::class, BotMessage::class], version = 2, exportSchema = true)
abstract class BotsDatabase : RoomDatabase() {
    abstract fun bots(): BotDao
    abstract fun chats(): BotChatDao
    abstract fun messages(): BotMessageDao

    companion object {
        /** Adds the browser switch; existing bots get the browser, like new ones. */
        internal val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE bots ADD COLUMN useBrowser INTEGER NOT NULL DEFAULT 1")
            }
        }

        @Volatile private var instance: BotsDatabase? = null
        fun get(context: Context): BotsDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, BotsDatabase::class.java, "bots_database")
                .addMigrations(MIGRATION_1_2)
                .build().also { instance = it }
        }
    }
}
