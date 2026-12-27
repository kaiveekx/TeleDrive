package com.drdisagree.teledrive.data.local.entity

import androidx.room.Entity

@Entity(
    tableName = "mirror_message_map",
    primaryKeys = ["sourceChatId", "sourceMessageId", "targetChatId"]
)
data class MirrorMessageMapEntity(
    val sourceChatId: Long,
    val sourceMessageId: Long,
    val targetChatId: Long,
    val targetMessageId: Long
)
