package com.telefam.forrum.data.chat

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatConversationDao {
    @Query("SELECT * FROM chat_conversations WHERE ownerUserId = :ownerUserId AND NOT (requestStatus = 'PENDING' AND COALESCE(requestedById, '') != :ownerUserId) AND requestStatus != 'DECLINED' ORDER BY lastMessageTsEpochMs DESC")
    fun observeAll(ownerUserId: String): Flow<List<ChatConversationEntity>>

    @Query("SELECT * FROM chat_conversations WHERE ownerUserId = :ownerUserId AND requestStatus = 'PENDING' AND COALESCE(requestedById, '') != :ownerUserId ORDER BY lastMessageTsEpochMs DESC")
    fun observeIncomingRequests(ownerUserId: String): Flow<List<ChatConversationEntity>>

    @Query("SELECT COALESCE(SUM(unreadCount), 0) FROM chat_conversations WHERE ownerUserId = :ownerUserId AND NOT (requestStatus = 'PENDING' AND COALESCE(requestedById, '') != :ownerUserId) AND requestStatus != 'DECLINED'")
    fun observeTotalUnread(ownerUserId: String): Flow<Int>

    @Query("SELECT * FROM chat_conversations WHERE conversationId = :conversationId AND ownerUserId = :ownerUserId LIMIT 1")
    suspend fun getById(ownerUserId: String, conversationId: String): ChatConversationEntity?

    @Query("SELECT * FROM chat_conversations WHERE peerUserId = :peerUserId AND ownerUserId = :ownerUserId LIMIT 1")
    suspend fun getByPeerId(ownerUserId: String, peerUserId: String): ChatConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<ChatConversationEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: ChatConversationEntity)

    @Query("UPDATE chat_conversations SET unreadCount = 0 WHERE conversationId = :conversationId AND ownerUserId = :ownerUserId")
    suspend fun clearUnread(ownerUserId: String, conversationId: String)

    @Query("UPDATE chat_conversations SET isMuted = :muted WHERE conversationId = :conversationId AND ownerUserId = :ownerUserId")
    suspend fun setMuted(ownerUserId: String, conversationId: String, muted: Boolean)

    @Query("UPDATE chat_conversations SET disappearingTtlSec = :ttlSec WHERE conversationId = :conversationId AND ownerUserId = :ownerUserId")
    suspend fun setDisappearingTtl(ownerUserId: String, conversationId: String, ttlSec: Int)

    @Query("UPDATE chat_conversations SET isBlockedByViewer = :blocked, peerAvatarUrl = CASE WHEN :blocked THEN NULL ELSE peerAvatarUrl END WHERE peerUserId = :peerUserId AND ownerUserId = :ownerUserId")
    suspend fun setBlockedByViewer(ownerUserId: String, peerUserId: String, blocked: Boolean)

    @Query("UPDATE chat_conversations SET requestStatus = :status WHERE conversationId = :conversationId AND ownerUserId = :ownerUserId")
    suspend fun updateRequestStatus(ownerUserId: String, conversationId: String, status: String)

    @Query("UPDATE chat_conversations SET peerLastReadAtEpochMs = MAX(peerLastReadAtEpochMs, :readUpToEpochMs), peerLastDeliveredAtEpochMs = MAX(peerLastDeliveredAtEpochMs, :readUpToEpochMs) WHERE conversationId = :conversationId AND ownerUserId = :ownerUserId")
    suspend fun updatePeerReadTs(ownerUserId: String, conversationId: String, readUpToEpochMs: Long)

    @Query("UPDATE chat_conversations SET peerLastDeliveredAtEpochMs = MAX(peerLastDeliveredAtEpochMs, :deliveredUpToEpochMs) WHERE conversationId = :conversationId AND ownerUserId = :ownerUserId")
    suspend fun updatePeerDeliveredTs(ownerUserId: String, conversationId: String, deliveredUpToEpochMs: Long)

    @Query("UPDATE chat_conversations SET unreadCount = :unreadCount WHERE conversationId = :conversationId AND ownerUserId = :ownerUserId")
    suspend fun setUnreadCount(ownerUserId: String, conversationId: String, unreadCount: Int)

    @Query("UPDATE chat_conversations SET pinnedMessagesJson = :pinsJson WHERE conversationId = :conversationId AND ownerUserId = :ownerUserId")
    suspend fun updatePinnedMessages(ownerUserId: String, conversationId: String, pinsJson: String)

    @Query("DELETE FROM chat_conversations WHERE conversationId = :conversationId AND ownerUserId = :ownerUserId")
    suspend fun deleteById(ownerUserId: String, conversationId: String)

    @Query("DELETE FROM chat_conversations WHERE ownerUserId = :ownerUserId")
    suspend fun deleteForOwner(ownerUserId: String)
}

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages WHERE conversationId = :conversationId AND ownerUserId = :ownerUserId ORDER BY timestampEpochMs ASC")
    fun observeMessages(ownerUserId: String, conversationId: String): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages WHERE conversationId = :conversationId AND ownerUserId = :ownerUserId ORDER BY timestampEpochMs DESC LIMIT :limit OFFSET :offset")
    suspend fun getPaged(ownerUserId: String, conversationId: String, limit: Int, offset: Int): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE clientMessageId = :clientMessageId LIMIT 1")
    suspend fun getByClientId(clientMessageId: String): ChatMessageEntity?

    @Query("SELECT * FROM chat_messages WHERE serverMessageId = :serverMessageId LIMIT 1")
    suspend fun getByServerId(serverMessageId: String): ChatMessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(message: ChatMessageEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(messages: List<ChatMessageEntity>)

    @Query("UPDATE chat_messages SET deliveryState = :state, serverMessageId = COALESCE(:serverId, serverMessageId), timestampEpochMs = COALESCE(:serverTs, timestampEpochMs) WHERE clientMessageId = :clientMessageId")
    suspend fun updateDelivery(clientMessageId: String, state: String, serverId: String?, serverTs: Long?)

    @Query("UPDATE chat_messages SET viewOnceConsumed = 1, bodyText = '', mediaUrl = NULL, localMediaPath = NULL WHERE clientMessageId = :clientMessageId OR serverMessageId = :clientMessageId")
    suspend fun shredViewOnce(clientMessageId: String)

    @Query("UPDATE chat_messages SET reactionsJson = :reactionsJson WHERE clientMessageId = :clientMessageId")
    suspend fun updateReactions(clientMessageId: String, reactionsJson: String)

    @Query("UPDATE chat_messages SET bodyText = :newText, editedAtEpochMs = :editedAtEpochMs WHERE clientMessageId = :clientMessageId")
    suspend fun updateEditedText(clientMessageId: String, newText: String, editedAtEpochMs: Long)

    @Query("UPDATE chat_messages SET editedAtEpochMs = :editedAtEpochMs WHERE clientMessageId = :clientMessageId")
    suspend fun updateEditedTimestamp(clientMessageId: String, editedAtEpochMs: Long)

    @Query("DELETE FROM chat_messages WHERE clientMessageId = :clientMessageId AND ownerUserId = :ownerUserId")
    suspend fun deleteMessage(ownerUserId: String, clientMessageId: String)

    @Query("DELETE FROM chat_messages WHERE expiresAtEpochMs IS NOT NULL AND expiresAtEpochMs < :nowMs")
    suspend fun pruneExpired(nowMs: Long)

    @Query("SELECT * FROM chat_messages WHERE ownerUserId = :ownerUserId ORDER BY timestampEpochMs DESC LIMIT 500")
    suspend fun exportRecent(ownerUserId: String): List<ChatMessageEntity>

    @Query("DELETE FROM chat_messages WHERE ownerUserId = :ownerUserId")
    suspend fun deleteForOwner(ownerUserId: String)
}

@Dao
interface ChatOutboxDao {
    @Query("SELECT * FROM chat_outbox WHERE ownerUserId = :ownerUserId ORDER BY createdAtEpochMs ASC")
    suspend fun listPending(ownerUserId: String): List<ChatOutboxEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(entry: ChatOutboxEntity)

    @Query("DELETE FROM chat_outbox WHERE clientMessageId = :clientMessageId")
    suspend fun remove(clientMessageId: String)

    @Query("UPDATE chat_outbox SET attempts = attempts + 1 WHERE clientMessageId = :clientMessageId")
    suspend fun incrementAttempts(clientMessageId: String)

    @Query("SELECT * FROM chat_outbox WHERE clientMessageId = :clientMessageId LIMIT 1")
    suspend fun getByClientId(clientMessageId: String): ChatOutboxEntity?

    @Query("DELETE FROM chat_outbox WHERE ownerUserId = :ownerUserId")
    suspend fun deleteForOwner(ownerUserId: String)
}

@Dao
interface KlipdropCacheDao {
    @Query("SELECT * FROM klipdrop_cache WHERE category = :category AND queryKey = :queryKey ORDER BY cachedAtEpochMs DESC LIMIT 40")
    suspend fun getCached(category: String, queryKey: String): List<KlipdropCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<KlipdropCacheEntity>)

    @Query("DELETE FROM klipdrop_cache WHERE cachedAtEpochMs < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long)
}

@Database(
    entities = [
        ChatConversationEntity::class,
        ChatMessageEntity::class,
        ChatOutboxEntity::class,
        KlipdropCacheEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class TelefamChatDatabase : RoomDatabase() {
    abstract fun conversationDao(): ChatConversationDao
    abstract fun messageDao(): ChatMessageDao
    abstract fun outboxDao(): ChatOutboxDao
    abstract fun klipdropDao(): KlipdropCacheDao

    companion object {
        @Volatile
        private var instance: TelefamChatDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN requestStatus TEXT NOT NULL DEFAULT 'ACCEPTED'")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN requestedById TEXT")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN peerLastReadAtEpochMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN peerLastDeliveredAtEpochMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN showReadReceipts INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN showDeliveryStatus INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN showTyping INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN canScreenshot INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN canShareChats INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN canSaveMedia INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN canCopyMessage INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN showOnline INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN showLastSeen INTEGER NOT NULL DEFAULT 1")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN canForward INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE chat_conversations ADD COLUMN pinnedMessagesJson TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN editedAtEpochMs INTEGER")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN unsentAtEpochMs INTEGER")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN forwardedFromUserId TEXT")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN forwardedFromName TEXT")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN forwardedFromAvatarUrl TEXT")
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN reactionsJson TEXT NOT NULL DEFAULT '[]'")
            }
        }

        fun getInstance(context: Context): TelefamChatDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    TelefamChatDatabase::class.java,
                    "telefam_e2ee_chats.db"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = false)
                    .build()
                    .also { instance = it }
            }
    }
}
