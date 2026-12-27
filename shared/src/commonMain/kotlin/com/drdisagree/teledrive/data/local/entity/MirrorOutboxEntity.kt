package com.drdisagree.teledrive.data.local.entity

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "mirror_outbox",
    indices = [Index(value = ["sourceChatId", "targetChatId", "state"])]
)
data class MirrorOutboxEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sourceChatId: Long,
    val targetChatId: Long,
    val kind: String,
    val fileId: String? = null,
    val sourceMessageIds: String = "",
    val state: String = STATE_PENDING,
    val attempts: Int = 0,
    val lastError: String? = null,
    val createdAt: Long
) {
    companion object {
        const val KIND_FILE = "FILE"
        const val KIND_FOLDER_STATE = "FOLDER_STATE"
        const val KIND_KEY_BACKUP = "KEY_BACKUP"

        const val STATE_PENDING = "PENDING"
        const val STATE_FAILED_PERMANENT = "FAILED_PERMANENT"
    }
}
