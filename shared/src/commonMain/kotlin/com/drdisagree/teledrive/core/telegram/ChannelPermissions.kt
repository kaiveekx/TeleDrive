package com.drdisagree.teledrive.core.telegram

data class ChannelPermissions(
    val chatId: Long,
    val title: String,
    val isCreator: Boolean,
    val isAdministrator: Boolean,
    val canPostMessages: Boolean,
    val canEditMessages: Boolean,
    val canDeleteMessages: Boolean,
    val hasProtectedContent: Boolean,
    val adminCount: Int? = null
)
