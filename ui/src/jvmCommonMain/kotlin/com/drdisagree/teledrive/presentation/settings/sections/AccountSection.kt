package com.drdisagree.teledrive.presentation.settings.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.drdisagree.teledrive.core.account.AccountSlot
import com.drdisagree.teledrive.presentation.settings.SettingsSwitchRow
import com.drdisagree.teledrive.core.telegram.TelegramConnectionState
import com.drdisagree.teledrive.presentation.settings.SettingsClickRow
import com.drdisagree.teledrive.presentation.settings.SettingsGroup
import com.drdisagree.teledrive.presentation.settings.SettingsUiState
import com.drdisagree.teledrive.presentation.settings.SettingsViewModel
import com.drdisagree.teledrive.presentation.settings.components.AccountHeader
import com.drdisagree.teledrive.resources.Res
import com.drdisagree.teledrive.resources.common_storage_channels
import com.drdisagree.teledrive.resources.rebuild_indexed_files
import com.drdisagree.teledrive.resources.settings_account_premium
import com.drdisagree.teledrive.resources.settings_log
import com.drdisagree.teledrive.resources.settings_reading_channel
import com.drdisagree.teledrive.resources.settings_rebuild_index_telegram
import com.drdisagree.teledrive.resources.settings_removes_session_stored_api
import com.drdisagree.teledrive.resources.settings_restores_file_list
import com.drdisagree.teledrive.resources.settings_state_connected
import com.drdisagree.teledrive.resources.settings_state_connecting
import com.drdisagree.teledrive.resources.settings_state_syncing
import com.drdisagree.teledrive.resources.settings_state_waiting_network
import com.drdisagree.teledrive.resources.settings_switch_drives_create_another
import com.drdisagree.teledrive.resources.settings_telegram_account
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun AccountSection(
    state: SettingsUiState,
    viewModel: SettingsViewModel,
    onPickChannel: () -> Unit,
    onLogout: () -> Unit
) {
    val indexedSoFar by viewModel.indexedSoFar.collectAsStateWithLifecycle()
    val savedAccounts by viewModel.savedAccounts.collectAsStateWithLifecycle()
    val activeAccountId by viewModel.activeAccountId.collectAsStateWithLifecycle()
    val activeChannel by viewModel.activeChannelEntity.collectAsStateWithLifecycle()
    val channelPerms by viewModel.channelPermissions.collectAsStateWithLifecycle()
    val mirrorPending by viewModel.mirrorPendingCount.collectAsStateWithLifecycle()
    val writableChannels by viewModel.writableChannels.collectAsStateWithLifecycle()
    val loadingChannels by viewModel.loadingWritableChannels.collectAsStateWithLifecycle()
    var pendingRemove by remember { mutableStateOf<AccountSlot?>(null) }
    var showMirrorPicker by remember { mutableStateOf(false) }
    var showAdminPicker by remember { mutableStateOf(false) }
    var showVaultCreator by remember { mutableStateOf(false) }

    AccountHeader(
        photoPath = state.user?.photoPath,
        name = state.user?.let {
            listOf(it.firstName, it.lastName).filter(String::isNotBlank).joinToString(" ")
        } ?: stringResource(Res.string.settings_telegram_account),
        details = buildString {
            state.user?.phoneNumber?.let { append("+$it · ") }
            append(
                when (state.connection) {
                    TelegramConnectionState.READY -> stringResource(Res.string.settings_state_connected)
                    TelegramConnectionState.UPDATING -> stringResource(Res.string.settings_state_syncing)
                    TelegramConnectionState.CONNECTING -> stringResource(Res.string.settings_state_connecting)
                    TelegramConnectionState.WAITING_FOR_NETWORK ->
                        stringResource(Res.string.settings_state_waiting_network)
                }
            )

            if (state.user?.isPremium == true) {
                append(" · ")
                append(stringResource(Res.string.settings_account_premium))
            }
        }
    )

    SettingsGroup {
        add {
            SettingsClickRow(
                icon = Icons.Filled.Sync,
                title = stringResource(Res.string.settings_rebuild_index_telegram),
                subtitle = when {
                    state.syncing && indexedSoFar > 0 -> pluralStringResource(
                        Res.plurals.rebuild_indexed_files,
                        indexedSoFar,
                        indexedSoFar
                    )

                    state.syncing -> stringResource(Res.string.settings_reading_channel)
                    else -> stringResource(Res.string.settings_restores_file_list)
                },
                onClick = { if (!state.syncing) viewModel.resync() },
                trailing = if (state.syncing) {
                    { LoadingIndicator(modifier = Modifier.size(24.dp)) }
                } else null
            )
        }

        add {
            SettingsClickRow(
                icon = Icons.Filled.Storage,
                title = stringResource(Res.string.common_storage_channels),
                subtitle = stringResource(Res.string.settings_switch_drives_create_another),
                onClick = onPickChannel
            )
        }

        add {
            SettingsClickRow(
                icon = Icons.AutoMirrored.Filled.Logout,
                title = stringResource(Res.string.settings_log),
                subtitle = stringResource(Res.string.settings_removes_session_stored_api),
                titleColor = MaterialTheme.colorScheme.error,
                onClick = onLogout
            )
        }
    }

    if (viewModel.multiAccountSupported) {
        SettingsGroup {
            savedAccounts.forEach { slot ->
                val isActive = slot.id == activeAccountId
                add {
                    SettingsClickRow(
                        leading = {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isActive) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceContainerHighest
                                    )
                            ) {
                                Text(
                                    text = slot.initials,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        title = slot.label,
                        subtitle = buildString {
                            slot.username?.takeIf { it.isNotBlank() }?.let { append("@$it · ") }
                            slot.phone?.takeIf { it.isNotBlank() }?.let {
                                append(if (it.startsWith("+")) it else "+$it")
                                append(" · ")
                            }
                            append(if (isActive) "Active" else "Tap to switch")
                        },
                        onClick = { if (!isActive) viewModel.switchAccount(slot.id) },
                        trailing = {
                            if (isActive) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Active",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            } else if (slot.id != AccountSlot.DEFAULT_ACCOUNT_ID) {
                                IconButton(onClick = { pendingRemove = slot }) {
                                    Icon(
                                        imageVector = Icons.Filled.DeleteOutline,
                                        contentDescription = "Remove account",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    )
                }
            }

            add {
                SettingsClickRow(
                    icon = Icons.Filled.PersonAdd,
                    title = "Add account",
                    subtitle = "Sign in to another Telegram account",
                    onClick = { viewModel.addNewAccount() }
                )
            }
        }
    }

    if (activeChannel != null) {
        val channel = activeChannel!!
        SettingsGroup {
            add {
                SettingsSwitchRow(
                    icon = Icons.Filled.AdminPanelSettings,
                    title = "Mode 1: Shared Admin backup",
                    subtitle = buildString {
                        append("Share one channel with a 2nd admin account. ")
                        channelPerms?.adminCount?.let { admins ->
                            append(if (admins < 2) "Warning: only $admins admin found." else "$admins admins active.")
                        } ?: append("Tap to verify channel admins.")
                    },
                    checked = channel.sharedAdminEnabled,
                    onChange = { enabled ->
                        viewModel.setSharedAdminEnabled(enabled)
                    }
                )
            }

            if (savedAccounts.size > 1) {
                add {
                    SettingsClickRow(
                        icon = Icons.Filled.PersonAdd,
                        title = "Add saved account as Admin",
                        subtitle = "Auto-promote another saved account on this channel",
                        onClick = { showAdminPicker = true }
                    )
                }
            }

            add {
                SettingsClickRow(
                    icon = Icons.Filled.CloudSync,
                    title = "Mode 2: Multi-Sync Mirror",
                    subtitle = when {
                        channel.mirrorTargetChatId == null ->
                            "Off — auto-forward uploads to Account 2's private vault"

                        channel.mirrorStatus == "ERROR" ->
                            "Error: ${channel.mirrorLastError ?: "Check permissions"}"

                        mirrorPending > 0 ->
                            "Mirroring to ${channel.mirrorTargetChatId} ($mirrorPending pending)"

                        else ->
                            "Synced to ${channel.mirrorTargetChatId} (append-only)"
                    },
                    onClick = {
                        viewModel.inspectDriveSafety()
                        viewModel.loadWritableChannels()
                        showMirrorPicker = true
                    }
                )
            }
        }
    }

    if (showMirrorPicker) {
        val currentTarget = activeChannel?.mirrorTargetChatId
        AlertDialog(
            onDismissRequest = { showMirrorPicker = false },
            title = { Text("Multi-Sync Mirror Vault") },
            text = {
                Column {
                    Text(
                        text = "Pick a separate channel owned by your 2nd account (Account 1 only needs Post Messages permission).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    if (loadingChannels) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text(" Loading channels...", style = MaterialTheme.typography.bodyMedium)
                        }
                    } else if (writableChannels.isEmpty()) {
                        Text(
                            "No other writable private channels found. Create a channel on Account 2 and add Account 1 with Post Messages permission.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        writableChannels.forEach { candidate ->
                            val selected = candidate.chatId == currentTarget
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.enableMirror(candidate.chatId)
                                        showMirrorPicker = false
                                    }
                                    .padding(vertical = 10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(candidate.title, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        "ID: ${candidate.chatId}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (savedAccounts.size > 1) {
                    TextButton(
                        onClick = {
                            showMirrorPicker = false
                            showVaultCreator = true
                        }
                    ) {
                        Text("Create Vault")
                    }
                }
                if (currentTarget != null) {
                    TextButton(
                        onClick = {
                            viewModel.disableMirror()
                            showMirrorPicker = false
                        }
                    ) {
                        Text("Disable Mirror", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showMirrorPicker = false }) {
                    Text("Close")
                }
            }
        )
    }

    if (showAdminPicker) {
        val others = savedAccounts.filter { it.id != activeAccountId }
        AlertDialog(
            onDismissRequest = { showAdminPicker = false },
            title = { Text("Add Saved Account as Admin") },
            text = {
                Column {
                    others.forEach { slot ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.promoteSavedAccountAsAdmin(slot)
                                    showAdminPicker = false
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(slot.label, style = MaterialTheme.typography.bodyLarge)
                                slot.phone?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showAdminPicker = false }) { Text("Cancel") }
            }
        )
    }

    if (showVaultCreator) {
        val others = savedAccounts.filter { it.id != activeAccountId }
        AlertDialog(
            onDismissRequest = { showVaultCreator = false },
            title = { Text("Create Mirror Vault") },
            text = {
                Column {
                    Text(
                        "Run this while signed into your 2nd (Owner) account. Pick your 1st account to grant it Post-only access automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 12.dp)
                    )
                    others.forEach { slot ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.createMirrorVaultForAccount(slot)
                                    showVaultCreator = false
                                }
                                .padding(vertical = 10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(slot.label, style = MaterialTheme.typography.bodyLarge)
                                slot.phone?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showVaultCreator = false }) { Text("Cancel") }
            }
        )
    }

    pendingRemove?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text("Remove account?") },
            text = { Text("Remove local session and index for ${target.label}? Your files in Telegram stay untouched.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.removeAccount(target.id)
                        pendingRemove = null
                    }
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemove = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}
