package com.drdisagree.teledrive.core.mirror

import com.drdisagree.teledrive.core.common.SafeLog
import com.drdisagree.teledrive.core.crypto.DriveKeys
import com.drdisagree.teledrive.core.crypto.KeyBackupCodec
import com.drdisagree.teledrive.core.files.AppStoragePaths
import com.drdisagree.teledrive.core.telegram.ChannelPermissions
import com.drdisagree.teledrive.core.telegram.TelegramClient
import com.drdisagree.teledrive.core.telegram.TelegramException
import com.drdisagree.teledrive.core.telegram.TelegramUploadEvent
import com.drdisagree.teledrive.data.local.dao.FileDao
import com.drdisagree.teledrive.data.local.dao.FilePartDao
import com.drdisagree.teledrive.data.local.dao.MirrorDao
import com.drdisagree.teledrive.data.local.dao.StorageChannelDao
import com.drdisagree.teledrive.data.local.entity.MirrorMessageMapEntity
import com.drdisagree.teledrive.data.local.entity.MirrorOutboxEntity
import com.drdisagree.teledrive.data.remote.telegram.RemoteFolderState
import com.drdisagree.teledrive.data.repository.FolderStateSynchronizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

data class MirrorProgress(
    val active: Boolean = false,
    val completed: Int = 0,
    val total: Int = 0,
    val pending: Int = 0
) {
    val fraction: Float
        get() = if (total > 0) (completed.toFloat() / total).coerceIn(0f, 1f) else 0f
}

class MirrorCoordinator(
    private val mirrorDao: MirrorDao,
    private val channelDao: StorageChannelDao,
    private val fileDao: FileDao,
    private val filePartDao: FilePartDao,
    private val telegramClient: TelegramClient,
    private val driveKeys: DriveKeys,
    private val storagePaths: AppStoragePaths,
    private val folderStateSynchronizer: FolderStateSynchronizer? = null,
    private val mirrorScheduler: MirrorScheduler = NoopMirrorScheduler
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val drainMutex = Mutex()

    private val _progress = MutableStateFlow(MirrorProgress())
    val progress: StateFlow<MirrorProgress> = _progress.asStateFlow()

    init {
        folderStateSynchronizer?.setMirrorListener { chatId ->
            onFolderStatePushed(chatId)
        }
    }

    fun observePendingCount(chatId: Long): Flow<Int> = mirrorDao.observePendingCountForChat(chatId)

    suspend fun inspectChannel(chatId: Long): ChannelPermissions? =
        telegramClient.inspectChannelPermissions(chatId)

    suspend fun setSharedAdminEnabled(chatId: Long, enabled: Boolean): Result<ChannelPermissions?> {
        if (!enabled) {
            channelDao.setSharedAdminEnabled(chatId, false)
            return Result.success(null)
        }

        val perms = telegramClient.inspectChannelPermissions(chatId)
            ?: return Result.failure(IllegalStateException("Could not inspect channel permissions"))

        if (!perms.canPostMessages || !perms.canEditMessages || !perms.canDeleteMessages) {
            return Result.failure(
                IllegalStateException("This account needs Post, Edit, and Delete rights in the shared channel")
            )
        }

        channelDao.setSharedAdminEnabled(chatId, true)
        return Result.success(perms)
    }

    suspend fun enableMirror(sourceChatId: Long, targetChatId: Long): Result<Int> {
        if (sourceChatId == targetChatId) {
            return Result.failure(IllegalArgumentException("Mirror target must be a different channel"))
        }
        if (channelDao.isMirrorTarget(sourceChatId)) {
            return Result.failure(IllegalStateException("This channel is already a mirror destination and cannot chain"))
        }
        val targetChannel = channelDao.byId(targetChatId)
        if (targetChannel?.mirrorTargetChatId != null) {
            return Result.failure(IllegalStateException("Selected target channel already mirrors elsewhere"))
        }

        val sourcePerms = telegramClient.inspectChannelPermissions(sourceChatId)
            ?: return Result.failure(IllegalStateException("Could not inspect source channel"))
        if (sourcePerms.hasProtectedContent) {
            return Result.failure(IllegalStateException("Source channel has content protection enabled; forwarding is blocked by Telegram"))
        }

        val targetPerms = telegramClient.inspectChannelPermissions(targetChatId)
            ?: return Result.failure(IllegalStateException("Could not access target channel"))
        if (!targetPerms.canPostMessages) {
            return Result.failure(IllegalStateException("This account does not have Post Messages permission in the mirror channel"))
        }

        if (driveKeys.encryptsUploads(sourceChatId) && !driveKeys.usesOwnKey(sourceChatId)) {
            return Result.failure(
                IllegalStateException("Encrypted mirror drives must use a per-drive key so Account 2 never overwrites its own shared key")
            )
        }

        channelDao.setMirrorConfig(
            chatId = sourceChatId,
            targetChatId = targetChatId,
            status = STATUS_PENDING,
            error = null
        )

        val enqueued = backfillExistingFiles(sourceChatId, targetChatId)
        kick()
        return Result.success(enqueued)
    }

    suspend fun verifyAndBackfill(sourceChatId: Long): Result<Int> {
        val targetChatId = channelDao.byId(sourceChatId)?.mirrorTargetChatId
            ?: return Result.failure(IllegalStateException("Mirror is not enabled on this drive"))

        val targetPerms = telegramClient.inspectChannelPermissions(targetChatId)
            ?: return Result.failure(IllegalStateException("Cannot reach mirror vault channel"))
        if (!targetPerms.canPostMessages) {
            channelDao.setMirrorStatus(sourceChatId, STATUS_ERROR, "Post Messages permission revoked")
            return Result.failure(IllegalStateException("Post Messages permission was revoked on the mirror vault"))
        }

        val added = backfillExistingFiles(sourceChatId, targetChatId)
        kick()
        return Result.success(added)
    }

    suspend fun disableMirror(sourceChatId: Long) {
        mirrorDao.deleteOutboxForSource(sourceChatId)
        channelDao.setMirrorConfig(sourceChatId, null, null, null)
        if (mirrorDao.pendingCount() == 0) {
            mirrorScheduler.cancel()
            _progress.value = MirrorProgress()
        }
    }

    suspend fun onFileUploaded(chatId: Long, fileId: String, primaryMessageId: Long) {
        val targetChatId = channelDao.byId(chatId)?.mirrorTargetChatId ?: return
        if (targetChatId == chatId) return
        if (mirrorDao.hasPendingFile(chatId, targetChatId, fileId)) return

        val parts = filePartDao.partsOf(fileId)
        val messageIds = if (parts.isNotEmpty()) {
            parts.sortedBy { it.partIndex }.map { it.messageId }.distinct()
        } else if (primaryMessageId > 0L) {
            listOf(primaryMessageId)
        } else {
            return
        }

        mirrorDao.insertOutbox(
            MirrorOutboxEntity(
                sourceChatId = chatId,
                targetChatId = targetChatId,
                kind = MirrorOutboxEntity.KIND_FILE,
                fileId = fileId,
                sourceMessageIds = messageIds.joinToString(","),
                createdAt = System.currentTimeMillis()
            )
        )
        kick()
    }

    suspend fun onFolderStatePushed(chatId: Long) {
        val targetChatId = channelDao.byId(chatId)?.mirrorTargetChatId ?: return
        if (targetChatId == chatId) return

        mirrorDao.deletePendingByKind(chatId, MirrorOutboxEntity.KIND_FOLDER_STATE)
        mirrorDao.insertOutbox(
            MirrorOutboxEntity(
                sourceChatId = chatId,
                targetChatId = targetChatId,
                kind = MirrorOutboxEntity.KIND_FOLDER_STATE,
                sourceMessageIds = "",
                createdAt = System.currentTimeMillis()
            )
        )
        kick()
    }

    suspend fun onKeyBackupSaved(chatId: Long, messageId: Long) {
        val targetChatId = channelDao.byId(chatId)?.mirrorTargetChatId ?: return
        if (targetChatId == chatId) return

        mirrorDao.deletePendingByKind(chatId, MirrorOutboxEntity.KIND_KEY_BACKUP)
        mirrorDao.insertOutbox(
            MirrorOutboxEntity(
                sourceChatId = chatId,
                targetChatId = targetChatId,
                kind = MirrorOutboxEntity.KIND_KEY_BACKUP,
                sourceMessageIds = messageId.toString(),
                createdAt = System.currentTimeMillis()
            )
        )
        kick()
    }

    fun kick() {
        mirrorScheduler.schedule()
        scope.launch { drainPending() }
    }

    suspend fun drainPending() {
        drainPendingAndReportDone()
    }

    suspend fun drainPendingAndReportDone(): Boolean = drainMutex.withLock {
        val initialPending = mirrorDao.pendingCount()
        if (initialPending == 0) {
            _progress.value = MirrorProgress()
            return@withLock true
        }

        var completed = 0
        var total = initialPending
        _progress.value = MirrorProgress(active = true, completed = 0, total = total, pending = initialPending)

        try {
            while (true) {
                val batch = mirrorDao.pendingBatch(BATCH_SIZE)
                if (batch.isEmpty()) break

                var madeProgress = false
                for (entry in batch) {
                    try {
                        when (entry.kind) {
                            MirrorOutboxEntity.KIND_FOLDER_STATE -> {
                                mirrorFolderState(entry.sourceChatId, entry.targetChatId)
                            }
                            else -> {
                                val ids = entry.sourceMessageIds
                                    .split(',')
                                    .mapNotNull { it.trim().toLongOrNull() }
                                if (ids.isNotEmpty()) {
                                    val mapped = telegramClient.forwardMessagesCopy(
                                        fromChatId = entry.sourceChatId,
                                        toChatId = entry.targetChatId,
                                        messageIds = ids
                                    )
                                    if (mapped.isNotEmpty()) {
                                        mirrorDao.upsertMessageMap(
                                            mapped.entries.map { (src, dst) ->
                                                MirrorMessageMapEntity(
                                                    sourceChatId = entry.sourceChatId,
                                                    sourceMessageId = src,
                                                    targetChatId = entry.targetChatId,
                                                    targetMessageId = dst
                                                )
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        mirrorDao.deleteOutbox(entry.id)
                        completed++
                        val remaining = mirrorDao.pendingCount()
                        total = maxOf(total, completed + remaining)
                        _progress.value = MirrorProgress(
                            active = remaining > 0,
                            completed = completed,
                            total = total,
                            pending = remaining
                        )
                        if (remaining == 0) {
                            channelDao.setMirrorStatus(entry.sourceChatId, STATUS_SYNCED, null)
                        }
                        madeProgress = true
                    } catch (error: TelegramException) {
                        val permanent = error.code in PERMANENT_ERROR_CODES
                        val nextState = if (permanent) {
                            MirrorOutboxEntity.STATE_FAILED_PERMANENT
                        } else {
                            MirrorOutboxEntity.STATE_PENDING
                        }
                        mirrorDao.markAttempt(entry.id, nextState, error.message)
                        channelDao.setMirrorStatus(
                            entry.sourceChatId,
                            if (permanent) STATUS_ERROR else STATUS_RETRYING,
                            error.message
                        )
                        SafeLog.w(TAG, "Mirror failed (${error.code}): ${error.message}")
                        if (!permanent) return@withLock false
                    } catch (error: Throwable) {
                        mirrorDao.markAttempt(entry.id, MirrorOutboxEntity.STATE_PENDING, error.message)
                        channelDao.setMirrorStatus(entry.sourceChatId, STATUS_RETRYING, error.message)
                        SafeLog.w(TAG, "Mirror transient error", error)
                        return@withLock false
                    }
                }
                if (!madeProgress) break
            }
            return@withLock mirrorDao.pendingCount() == 0
        } finally {
            val remaining = mirrorDao.pendingCount()
            _progress.value = if (remaining == 0) {
                MirrorProgress(active = false, completed = completed, total = total, pending = 0)
            } else {
                MirrorProgress(active = false, completed = completed, total = total, pending = remaining)
            }
        }
    }

    private suspend fun mirrorFolderState(sourceChatId: Long, targetChatId: Long) {
        val sync = folderStateSynchronizer ?: return
        val map = mirrorDao.messageMapFor(sourceChatId, targetChatId)
            .associate { it.sourceMessageId to it.targetMessageId }
        val payload = sync.buildMirrorPayload(sourceChatId, map) ?: return

        val staging = File(storagePaths.cacheDir, "mirror-${RemoteFolderState.FILE_NAME}")
        staging.writeBytes(payload)
        try {
            telegramClient.uploadDocument(
                chatId = targetChatId,
                localPath = staging.absolutePath,
                fileName = RemoteFolderState.FILE_NAME,
                mimeType = "application/json",
                caption = RemoteFolderState.MARKER
            ).collect { event ->
                if (event is TelegramUploadEvent.Completed) Unit
            }
        } finally {
            staging.delete()
        }
    }

    private suspend fun backfillExistingFiles(sourceChatId: Long, targetChatId: Long): Int {
        val files = fileDao.uploadedInChat(sourceChatId)
        val now = System.currentTimeMillis()
        var count = 0

        for (file in files) {
            val primaryMsgId = file.messageId ?: continue
            if (mirrorDao.hasPendingFile(sourceChatId, targetChatId, file.id)) continue
            val alreadyMapped = mirrorDao.mappedTargetMessageId(sourceChatId, primaryMsgId, targetChatId) != null
            if (alreadyMapped) continue

            val parts = filePartDao.partsOf(file.id)
            val ids = if (parts.isNotEmpty()) {
                parts.sortedBy { it.partIndex }.map { it.messageId }.distinct()
            } else {
                listOf(primaryMsgId)
            }

            mirrorDao.insertOutbox(
                MirrorOutboxEntity(
                    sourceChatId = sourceChatId,
                    targetChatId = targetChatId,
                    kind = MirrorOutboxEntity.KIND_FILE,
                    fileId = file.id,
                    sourceMessageIds = ids.joinToString(","),
                    createdAt = now
                )
            )
            count++
        }

        // Mirror latest key backup document if present in Channel 1.
        runCatching {
            val page = telegramClient.fetchDocuments(sourceChatId, fromMessageId = 0L, limit = 50)
            val backupDoc = page.documents.firstOrNull { it.fileName == KeyBackupCodec.BACKUP_FILE_NAME }
            if (backupDoc != null) {
                mirrorDao.deletePendingByKind(sourceChatId, MirrorOutboxEntity.KIND_KEY_BACKUP)
                mirrorDao.insertOutbox(
                    MirrorOutboxEntity(
                        sourceChatId = sourceChatId,
                        targetChatId = targetChatId,
                        kind = MirrorOutboxEntity.KIND_KEY_BACKUP,
                        sourceMessageIds = backupDoc.messageId.toString(),
                        createdAt = now
                    )
                )
            }
        }

        // Enqueue folder tree + remapped caption overrides.
        mirrorDao.deletePendingByKind(sourceChatId, MirrorOutboxEntity.KIND_FOLDER_STATE)
        mirrorDao.insertOutbox(
            MirrorOutboxEntity(
                sourceChatId = sourceChatId,
                targetChatId = targetChatId,
                kind = MirrorOutboxEntity.KIND_FOLDER_STATE,
                sourceMessageIds = "",
                createdAt = now
            )
        )

        return count
    }

    companion object {
        private const val TAG = "MirrorCoordinator"
        private const val BATCH_SIZE = 20
        private val PERMANENT_ERROR_CODES = setOf(400, 403)

        const val STATUS_PENDING = "PENDING"
        const val STATUS_SYNCED = "SYNCED"
        const val STATUS_RETRYING = "RETRYING"
        const val STATUS_ERROR = "ERROR"
    }
}
