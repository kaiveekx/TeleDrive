package com.drdisagree.teledrive.presentation.settings.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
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
    var pendingRemove by remember { mutableStateOf<AccountSlot?>(null) }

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
