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
    LOCK_ROLES,
    PICK_MODE,
    MODE1_SETUP,
    MODE2_STEP1_CREATE_ON_BACKUP,
    MODE2_STEP2_LINK_ON_MAIN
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
    val allSlots = remember(activeSlot, otherAccounts) {
        listOfNotNull(activeSlot) + otherAccounts
    }
    var mainAccountId by remember {
        mutableStateOf(
            allSlots.firstOrNull { it.id == AccountSlot.DEFAULT_ACCOUNT_ID }?.id
                ?: activeSlot?.id
                ?: ""
        )
    }
    var backupAccountId by remember {
        mutableStateOf(
            allSlots.firstOrNull { it.id != mainAccountId }?.id ?: ""
        )
    }
    var step by remember { mutableStateOf(WizardStep.LOCK_ROLES) }

    val mainSlot = allSlots.firstOrNull { it.id == mainAccountId }
    val backupSlot = allSlots.firstOrNull { it.id == backupAccountId }
    val isCurrentlyMain = activeSlot?.id == mainAccountId
    val isCurrentlyBackup = activeSlot?.id == backupAccountId

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                when (step) {
                    WizardStep.LOCK_ROLES -> "Step 1 · Confirm Account Roles"
                    WizardStep.PICK_MODE -> "Step 2 · Choose Safety Mode"
                    WizardStep.MODE1_SETUP -> "Mode 1 · Shared Admin"
                    WizardStep.MODE2_STEP1_CREATE_ON_BACKUP -> "Mode 2 · Create Vault on Backup"
                    WizardStep.MODE2_STEP2_LINK_ON_MAIN -> "Mode 2 · Link Vault on Main"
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
                            text = buildString {
                                append(activeSlot?.label ?: "Current Account")
                                if (step != WizardStep.LOCK_ROLES) {
                                    append(
                                        when {
                                            isCurrentlyMain -> " (MAIN)"
                                            isCurrentlyBackup -> " (BACKUP)"
                                            else -> ""
                                        }
                                    )
                                }
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }

                if (otherAccounts.isEmpty()) {
                    Text(
                        "Add your 2nd Telegram account first so TeleDrive can lock Main vs Backup roles.",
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
                    WizardStep.LOCK_ROLES -> {
                        Text(
                            "Lock which account is your daily MAIN account and which is your BACKUP safety account:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        RoleCard(label = "MAIN (Daily Uploads)", account = mainSlot)
                        RoleCard(label = "BACKUP (Safety Owner)", account = backupSlot)

                        OutlinedButton(
                            onClick = {
                                val oldMain = mainAccountId
                                mainAccountId = backupAccountId
                                backupAccountId = oldMain
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.SwapHoriz, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Swap Main & Backup Roles")
                        }

                        Button(
                            onClick = { step = WizardStep.PICK_MODE },
                            enabled = mainSlot != null && backupSlot != null && mainSlot.id != backupSlot.id,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Continue →")
                        }
                    }

                    WizardStep.PICK_MODE -> {
                        ModeCard(
                            icon = { Icon(Icons.Filled.AdminPanelSettings, null) },
                            title = "Mode 1 · Shared Admin",
                            description = "Both accounts share 1 channel. Protects against account ban/lockout, but deletes sync to both.",
                            onClick = { step = WizardStep.MODE1_SETUP }
                        )

                        ModeCard(
                            icon = { Icon(Icons.Filled.CloudSync, null) },
                            title = "Mode 2 · Multi-Sync Mirror (Safest)",
                            description = "Backup account owns a separate Mirror Vault. Main account can only post to it — never delete.",
                            onClick = {
                                onRefreshChannels()
                                step = if (isCurrentlyBackup) {
                                    WizardStep.MODE2_STEP1_CREATE_ON_BACKUP
                                } else {
                                    val hasVault = writableChannels.any { it.isMirrorVault }
                                    if (hasVault) WizardStep.MODE2_STEP2_LINK_ON_MAIN
                                    else WizardStep.MODE2_STEP1_CREATE_ON_BACKUP
                                }
                            }
                        )

                        TextButton(onClick = { step = WizardStep.LOCK_ROLES }) {
                            Text("← Change Roles")
                        }
                    }

                    WizardStep.MODE1_SETUP -> {
                        val otherForMode1 = if (isCurrentlyMain) backupSlot else mainSlot
                        channelPerms?.let { perms ->
                            Text(
                                text = "Current channel '${perms.title}': " +
                                    (perms.adminCount?.let { "$it admin(s)" } ?: "verified") +
                                    if (perms.isCreator) " · You are Owner" else " · You are Admin",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        if (otherForMode1 != null) {
                            Button(
                                onClick = {
                                    onPromoteAdmin(otherForMode1)
                                    onToggleSharedAdmin(true)
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Add ${otherForMode1.label} as Admin & Enable Mode 1")
                            }
                        }

                        TextButton(onClick = { step = WizardStep.PICK_MODE }) {
                            Text("← Back")
                        }
                    }

                    WizardStep.MODE2_STEP1_CREATE_ON_BACKUP -> {
                        if (!isCurrentlyBackup) {
                            Text(
                                "You are currently signed into MAIN (${mainSlot?.label}).\n\n" +
                                    "To prevent creating the Vault inside the wrong account, switch to BACKUP (${backupSlot?.label}) first:",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (backupSlot != null) {
                                Button(
                                    onClick = {
                                        onDismiss()
                                        onSwitchAccount(backupSlot.id)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.SwapHoriz, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Switch to Backup (${backupSlot.label})")
                                }
                            }
                        } else {
                            Text(
                                "Great — you are on BACKUP (${backupSlot?.label}).\n" +
                                    "Tap below to create (or reuse) your Mirror Vault owned by this Backup account, and automatically give MAIN (${mainSlot?.label}) Post-only access:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (mainSlot != null) {
                                Button(
                                    onClick = { onCreateVaultFor(mainSlot) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Create / Verify Mirror Vault for ${mainSlot.label}")
                                }
                                OutlinedButton(
                                    onClick = {
                                        onDismiss()
                                        onSwitchAccount(mainSlot.id)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.SwapHoriz, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Done · Switch to Main (${mainSlot.label})")
                                }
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
                            if (isCurrentlyMain) {
                                TextButton(
                                    onClick = {
                                        onRefreshChannels()
                                        step = WizardStep.MODE2_STEP2_LINK_ON_MAIN
                                    }
                                ) {
                                    Text("Link Existing Vault →")
                                }
                            }
                        }
                    }

                    WizardStep.MODE2_STEP2_LINK_ON_MAIN -> {
                        if (!isCurrentlyMain) {
                            Text(
                                "Switch to MAIN (${mainSlot?.label}) to link your primary drive to the Mirror Vault:",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            if (mainSlot != null) {
                                Button(
                                    onClick = {
                                        onDismiss()
                                        onSwitchAccount(mainSlot.id)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Filled.SwapHoriz, null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(6.dp))
                                    Text("Switch to Main (${mainSlot.label})")
                                }
                            }
                        } else {
                            Text(
                                "Select the Backup Mirror Vault created by ${backupSlot?.label}:",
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
                                    "No Mirror Vault found yet. Go back and create it while signed into ${backupSlot?.label}.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            } else {
                                writableChannels.forEach { candidate ->
                                    val selected = candidate.chatId == currentTarget
                                    Surface(
                                        color = when {
                                            selected -> MaterialTheme.colorScheme.primaryContainer
                                            candidate.isMirrorVault -> MaterialTheme.colorScheme.tertiaryContainer
                                            else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                        },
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
                                                    if (candidate.isMirrorVault) "Backup Mirror Vault · Recommended"
                                                    else "Channel ID: ${candidate.chatId}",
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
                        }

                        TextButton(onClick = { step = WizardStep.MODE2_STEP1_CREATE_ON_BACKUP }) {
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
private fun RoleCard(label: String, account: AccountSlot?) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = account?.label ?: "Not selected",
                style = MaterialTheme.typography.titleSmall
            )
            account?.phone?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = if (it.startsWith("+")) it else "+$it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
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
