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
import androidx.compose.material3.LinearWavyProgressIndicator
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
import com.drdisagree.teledrive.presentation.settings.dialogs.DriveSafetyWizardDialog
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
    val mirrorProgress by viewModel.mirrorProgress.collectAsStateWithLifecycle()
    val writableChannels by viewModel.writableChannels.collectAsStateWithLifecycle()
    val loadingChannels by viewModel.loadingWritableChannels.collectAsStateWithLifecycle()
    var pendingRemove by remember { mutableStateOf<AccountSlot?>(null) }
    var showSafetyWizard by remember { mutableStateOf(false) }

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
                SettingsClickRow(
                    icon = Icons.Filled.AdminPanelSettings,
                    title = "Backup Safety Wizard (Mode 1 & Mode 2)",
                    subtitle = buildString {
                        val mode1 = if (channel.sharedAdminEnabled) "Mode 1 On" else "Mode 1 Off"
                        val mode2 = when {
                            channel.mirrorTargetChatId == null -> "Mode 2 Off"
                            channel.mirrorStatus == "ERROR" -> "Mode 2 Error"
                            mirrorPending > 0 -> "Mode 2 Mirroring ($mirrorPending)"
                            else -> "Mode 2 Synced"
                        }
                        append("$mode1 · $mode2 — Step-by-step setup")
                    },
                    onClick = {
                        viewModel.inspectDriveSafety()
                        viewModel.loadWritableChannels()
                        showSafetyWizard = true
                    }
                )
            }

            add {
                SettingsSwitchRow(
                    icon = Icons.Filled.AdminPanelSettings,
                    title = "Mode 1: Shared Admin backup",
                    subtitle = buildString {
                        append("Share one channel with a 2nd admin account. ")
                        channelPerms?.adminCount?.let { admins ->
                            append(if (admins < 2) "Warning: only $admins admin found." else "$admins admins active.")
                        } ?: append("Tap wizard above to verify/add admin.")
                    },
                    checked = channel.sharedAdminEnabled,
                    onChange = { enabled ->
                        viewModel.setSharedAdminEnabled(enabled)
                    }
                )
            }

            add {
                SettingsClickRow(
                    icon = Icons.Filled.CloudSync,
                    title = "Mode 2: Multi-Sync Mirror",
                    subtitle = when {
                        channel.mirrorTargetChatId == null ->
                            "Off — tap to launch guided Mirror Vault setup"

                        channel.mirrorStatus == "ERROR" ->
                            "Error: ${channel.mirrorLastError ?: "Check permissions"}"

                        mirrorPending > 0 ->
                            if (mirrorProgress.total > 0) {
                                "Mirroring ${mirrorProgress.completed}/${mirrorProgress.total} ($mirrorPending left)"
                            } else {
                                "Mirroring to ${channel.mirrorTargetChatId} ($mirrorPending pending)"
                            }

                        else ->
                            "Synced to ${channel.mirrorTargetChatId} (append-only)"
                    },
                    onClick = {
                        viewModel.inspectDriveSafety()
                        viewModel.loadWritableChannels()
                        showSafetyWizard = true
                    },
                    trailing = if (mirrorProgress.active || mirrorPending > 0) {
                        { LoadingIndicator(modifier = Modifier.size(22.dp)) }
                    } else null
                )
            }

            if (channel.mirrorTargetChatId != null && (mirrorProgress.active || mirrorPending > 0)) {
                add {
                    if (mirrorProgress.total > 0) {
                        LinearWavyProgressIndicator(
                            progress = { mirrorProgress.fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    } else {
                        LinearWavyProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            if (channel.mirrorTargetChatId != null) {
                add {
                    SettingsClickRow(
                        icon = Icons.Filled.Sync,
                        title = "Verify & sync mirror vault now",
                        subtitle = "Re-check permissions, backfill missed files, and sync key backup",
                        onClick = { viewModel.verifyAndBackfillMirror() }
                    )
                }
            }
        }
    }

    if (showSafetyWizard) {
        DriveSafetyWizardDialog(
            activeSlot = savedAccounts.firstOrNull { it.id == activeAccountId },
            otherAccounts = savedAccounts.filter { it.id != activeAccountId },
            activeChannel = activeChannel,
            channelPerms = channelPerms,
            writableChannels = writableChannels,
            loadingChannels = loadingChannels,
            onDismiss = { showSafetyWizard = false },
            onSwitchAccount = { viewModel.switchAccount(it) },
            onAddAccount = { viewModel.addNewAccount() },
            onPromoteAdmin = { viewModel.promoteSavedAccountAsAdmin(it) },
            onToggleSharedAdmin = { viewModel.setSharedAdminEnabled(it) },
            onCreateVaultFor = { viewModel.createMirrorVaultForAccount(it) },
            onRefreshChannels = { viewModel.loadWritableChannels() },
            onEnableMirror = { viewModel.enableMirror(it) },
            onDisableMirror = { viewModel.disableMirror() }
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
