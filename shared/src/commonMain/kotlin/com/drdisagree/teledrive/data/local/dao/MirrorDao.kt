package com.drdisagree.teledrive.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.drdisagree.teledrive.data.local.entity.MirrorMessageMapEntity
import com.drdisagree.teledrive.data.local.entity.MirrorOutboxEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface MirrorDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOutbox(entry: MirrorOutboxEntity): Long

    @Query("SELECT * FROM mirror_outbox WHERE state = 'PENDING' ORDER BY id ASC LIMIT :limit")
    suspend fun pendingBatch(limit: Int = 20): List<MirrorOutboxEntity>

    @Query("SELECT COUNT(*) FROM mirror_outbox WHERE state = 'PENDING'")
    suspend fun pendingCount(): Int

    @Query("SELECT COUNT(*) FROM mirror_outbox WHERE state = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM mirror_outbox WHERE sourceChatId = :chatId AND state = 'PENDING'")
    fun observePendingCountForChat(chatId: Long): Flow<Int>

    @Query("DELETE FROM mirror_outbox WHERE id = :id")
    suspend fun deleteOutbox(id: Long)

    @Query("DELETE FROM mirror_outbox WHERE sourceChatId = :sourceChatId")
    suspend fun deleteOutboxForSource(sourceChatId: Long)

    @Query(
        """UPDATE mirror_outbox
           SET attempts = attempts + 1,
               lastError = :error,
               state = :state
           WHERE id = :id"""
    )
    suspend fun markAttempt(id: Long, state: String, error: String?)

    @Query("SELECT EXISTS(SELECT 1 FROM mirror_outbox WHERE sourceChatId = :sourceChatId AND targetChatId = :targetChatId AND fileId = :fileId AND state = 'PENDING')")
    suspend fun hasPendingFile(sourceChatId: Long, targetChatId: Long, fileId: String): Boolean

    @Query("DELETE FROM mirror_outbox WHERE sourceChatId = :sourceChatId AND kind = :kind AND state = 'PENDING'")
    suspend fun deletePendingByKind(sourceChatId: Long, kind: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessageMap(entries: List<MirrorMessageMapEntity>)

    @Query("SELECT * FROM mirror_message_map WHERE sourceChatId = :sourceChatId AND targetChatId = :targetChatId")
    suspend fun messageMapFor(sourceChatId: Long, targetChatId: Long): List<MirrorMessageMapEntity>

    @Query("SELECT targetMessageId FROM mirror_message_map WHERE sourceChatId = :sourceChatId AND sourceMessageId = :sourceMessageId AND targetChatId = :targetChatId")
    suspend fun mappedTargetMessageId(sourceChatId: Long, sourceMessageId: Long, targetChatId: Long): Long?
}
