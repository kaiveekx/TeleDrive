package com.drdisagree.teledrive.presentation.settings.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.drdisagree.teledrive.core.account.AccountSlot
import com.drdisagree.teledrive.core.telegram.ChannelPermissions
import com.drdisagree.teledrive.core.telegram.StorageChannel
import com.drdisagree.teledrive.data.local.entity.StorageChannelEntity

private enum class WizardStep {
    PICK_MODE,
    MODE1_SETUP,
    MODE2_STEP1_BACKUP,
    MODE2_STEP2_MAIN
}

@Composable
internal fun DriveSafetyWizardDialog(
    activeSlot: AccountSlot?,
    otherAccounts: List<AccountSlot>,
    activeChannel: StorageChannelEntity?,
    channelPerms: ChannelPermissions?,
    writableChannels: List<StorageChannel>,
    loadingChannels: Boolean,
    onDismiss: () -> Unit,
    onSwitchAccount: (String) -> Unit,
    onAddAccount: () -> Unit,
    onPromoteAdmin: (AccountSlot) -> Unit,
    onToggleSharedAdmin: (Boolean) -> Unit,
    onCreateVaultFor: (AccountSlot) -> Unit,
    onRefreshChannels: () -> Unit,
    onEnableMirror: (Long) -> Unit,
    onDisableMirror: () -> Unit
) {
    var step by remember { mutableStateOf(WizardStep.PICK_MODE) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (step) {
                    WizardStep.PICK_MODE -> "Backup Safety Setup"
                    WizardStep.MODE1_SETUP -> "Mode 1: Shared Admin"
                    WizardStep.MODE2_STEP1_BACKUP -> "Mode 2 · Step 1 (Backup Account)"
                    WizardStep.MODE2_STEP2_MAIN -> "Mode 2 · Step 2 (Main Account)"
                }
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Always show which account is currently active so roles never flip accidentally.
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = "Currently signed in as:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = activeSlot?.label ?: "Current Account",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                if (otherAccounts.isEmpty()) {
                    Text(
                        "You need a 2nd Telegram account added before configuring Shared Admin or Multi-Sync Mirror.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Button(
                        onClick = {
                            onDismiss()
                            onAddAccount()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Add 2nd Telegram Account")
                    }
                    return@Column
                }

                when (step) {
                    WizardStep.PICK_MODE -> {
                        Text(
                            "Choose how your 2nd account protects your files:",
                            style = MaterialTheme.typography.bodyMedium
                        )

                        ModeCard(
                            icon = { Icon(Icons.Filled.AdminPanelSettings, null) },
                            title = "Mode 1 · Shared Admin",
                            description = "Both accounts share 1 channel. Simple, protects against account ban/lockout, but deletes sync to both.",
                            onClick = { step = WizardStep.MODE1_SETUP }
                        )

                        ModeCard(
                            icon = { Icon(Icons.Filled.CloudSync, null) },
                            title = "Mode 2 · Multi-Sync Mirror (Safest)",
                            description = "Main account uploads to Channel 1; Telegram auto-copies to Channel 2 owned by Backup account. Deletes on Main never delete Channel 2.",
                            onClick = {
                                onRefreshChannels()
                                step = WizardStep.MODE2_STEP1_BACKUP
                            }
                        )
                    }

                    WizardStep.MODE1_SETUP -> {
                        Text(
                            "Tip: For maximum safety, create the channel while signed into your BACKUP account (Owner), then promote your MAIN account as Admin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        channelPerms?.let { perms ->
                            Text(
                                text = "Current channel '${perms.title}': " +
                                    (perms.adminCount?.let { "$it admin(s)" } ?: "permissions verified") +
                                    if (perms.isCreator) " · You are Owner" else " · You are Admin",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        HorizontalDivider()
                        Text(
                            "Promote another saved account on this channel:",
                            style = MaterialTheme.typography.labelLarge
                        )

                        otherAccounts.forEach { slot ->
                            OutlinedButton(
                                onClick = {
                                    onPromoteAdmin(slot)
                                    onToggleSharedAdmin(true)
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Add ${slot.label} as Admin & Enable Mode 1")
                            }
                        }

                        TextButton(onClick = { step = WizardStep.PICK_MODE }) {
                            Text("← Back")
                        }
                    }

                    WizardStep.MODE2_STEP1_BACKUP -> {
                        Text(
                            "Is '${activeSlot?.label ?: "this account"}' your BACKUP (safety) account?",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "• YES → Tap your MAIN account below to create the Mirror Vault owned by this Backup account.\n" +
                                "• NO (you are on your MAIN account) → Switch to your Backup account first, or tap 'Next: I already created the Vault'.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        otherAccounts.forEach { slot ->
                            Button(
                                onClick = { onCreateVaultFor(slot) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Create Vault Owned by Me (Grant ${slot.label} Post-Only)")
                            }
                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    onSwitchAccount(slot.id)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Filled.SwapHoriz, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Switch to ${slot.label}")
                            }
                        }

                        HorizontalDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            TextButton(onClick = { step = WizardStep.PICK_MODE }) {
                                Text("← Back")
                            }
                            TextButton(
                                onClick = {
                                    onRefreshChannels()
                                    step = WizardStep.MODE2_STEP2_MAIN
                                }
                            ) {
                                Text("Next: Pick Vault →")
                            }
                        }
                    }

                    WizardStep.MODE2_STEP2_MAIN -> {
                        Text(
                            "Make sure you are signed into your MAIN account, then tap the Mirror Vault created by your Backup account:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val currentTarget = activeChannel?.mirrorTargetChatId
                        if (loadingChannels) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(" Loading channels...", style = MaterialTheme.typography.bodyMedium)
                            }
                        } else if (writableChannels.isEmpty()) {
                            Text(
                                "No other writable channels found on this account yet. Create the Vault on your Backup account first.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        } else {
                            writableChannels.forEach { candidate ->
                                val selected = candidate.chatId == currentTarget
                                Surface(
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onEnableMirror(candidate.chatId)
                                            onDismiss()
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(12.dp)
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
                                                Icons.Filled.CheckCircle,
                                                contentDescription = "Active",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (currentTarget != null) {
                            OutlinedButton(
                                onClick = {
                                    onDisableMirror()
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Disable Mirror", color = MaterialTheme.colorScheme.error)
                            }
                        }

                        TextButton(onClick = { step = WizardStep.MODE2_STEP1_BACKUP }) {
                            Text("← Back")
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        }
    )
}

@Composable
private fun ModeCard(
    icon: @Composable () -> Unit,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(12.dp)
        ) {
            icon()
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
