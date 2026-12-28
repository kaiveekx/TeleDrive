package com.drdisagree.teledrive.core.account

import android.content.Context
import android.content.Intent
import android.os.Process
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.work.WorkManager
import com.drdisagree.teledrive.TeleDriveApplication
import com.drdisagree.teledrive.core.common.SafeLog
import com.drdisagree.teledrive.core.telegram.TelegramClient
import com.drdisagree.teledrive.core.telegram.TelegramUser
import com.drdisagree.teledrive.core.transfer.MediaStoreWatcher
import com.drdisagree.teledrive.data.local.dao.MirrorDao
import com.drdisagree.teledrive.data.local.database.TeleDriveDatabase
import com.drdisagree.teledrive.data.local.preferences.PreferenceKeys
import com.drdisagree.teledrive.data.local.preferences.dataStoreForSlot
import com.drdisagree.teledrive.domain.repository.TransferRepository
import com.drdisagree.teledrive.presentation.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.core.context.GlobalContext
import java.io.File
import java.util.UUID

class AndroidAccountSwitcher(
    private val context: Context,
    private val telegramClient: TelegramClient,
    private val database: TeleDriveDatabase,
    private val transferRepository: TransferRepository,
    private val mirrorDao: MirrorDao
) : AccountSwitcher {

    private val initialRegistry = AndroidAccountRegistry.read(context)
    private val _accounts = MutableStateFlow(initialRegistry.accounts)
    private val _activeAccountId = MutableStateFlow(initialRegistry.activeAccountId)
    private val _previousAccountId = MutableStateFlow(initialRegistry.previousAccountId)

    override val isSupported: Boolean = true
    override val accounts: StateFlow<List<AccountSlot>> = _accounts.asStateFlow()
    override val activeAccountId: StateFlow<String> = _activeAccountId.asStateFlow()
    override val previousAccountId: StateFlow<String?> = _previousAccountId.asStateFlow()

    override fun syncActiveProfile(user: TelegramUser) {
        val current = AndroidAccountRegistry.read(context)
        val activeId = current.activeAccountId
        val fullName = listOf(user.firstName, user.lastName)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .takeIf { it.isNotBlank() }

        val updatedAccounts = current.accounts.map { slot ->
            if (slot.id == activeId) {
                slot.copy(
                    phone = user.phoneNumber.takeIf { it.isNotBlank() } ?: slot.phone,
                    displayName = fullName ?: slot.displayName,
                    username = user.username?.takeIf { it.isNotBlank() } ?: slot.username,
                    userId = user.id,
                    isPremium = user.isPremium,
                    lastUsedAt = System.currentTimeMillis()
                )
            } else {
                slot
            }
        }

        val next = current.copy(
            previousAccountId = null,
            accounts = updatedAccounts
        )
        AndroidAccountRegistry.write(context, next)
        _accounts.value = next.accounts
        _previousAccountId.value = null
    }

    override suspend fun switchTo(accountId: String): Result<Unit> {
        val current = AndroidAccountRegistry.read(context)
        if (accountId == current.activeAccountId) return Result.success(Unit)
        if (current.accounts.none { it.id == accountId }) {
            return Result.failure(IllegalArgumentException("Account not found"))
        }

        if (hasActiveTransfers()) {
            return Result.failure(
                IllegalStateException("Finish or pause active transfers before switching accounts")
            )
        }

        withContext(NonCancellable + Dispatchers.IO) {
            teardownBeforeRestart()
            syncSharedAppearance(current.activeAccountId, accountId)
            val updated = current.copy(
                activeAccountId = accountId,
                previousAccountId = null,
                accounts = current.accounts.map {
                    if (it.id == accountId) it.copy(lastUsedAt = System.currentTimeMillis()) else it
                }
            )
            AndroidAccountRegistry.write(context, updated)
            reloadOrRestart()
        }

        return Result.success(Unit)
    }

    override suspend fun addNewAccount(): Result<Unit> {
        if (hasActiveTransfers()) {
            return Result.failure(
                IllegalStateException("Finish or pause active transfers before adding an account")
            )
        }

        val current = AndroidAccountRegistry.read(context)
        val newId = "acc_${UUID.randomUUID().toString().replace("-", "").take(8)}"

        withContext(NonCancellable + Dispatchers.IO) {
            teardownBeforeRestart()
            syncSharedAppearance(current.activeAccountId, newId)
            val updated = current.copy(
                activeAccountId = newId,
                previousAccountId = current.activeAccountId,
                accounts = current.accounts + AccountSlot(
                    id = newId,
                    lastUsedAt = System.currentTimeMillis()
                )
            )
            AndroidAccountRegistry.write(context, updated)
            reloadOrRestart()
        }

        return Result.success(Unit)
    }

    override suspend fun cancelAddAccount(): Result<Unit> {
        val current = AndroidAccountRegistry.read(context)
        val fallbackId = current.previousAccountId
            ?.takeIf { id -> current.accounts.any { it.id == id } }
            ?: AccountSlot.DEFAULT_ACCOUNT_ID
        val abandonedId = current.activeAccountId

        withContext(NonCancellable + Dispatchers.IO) {
            teardownBeforeRestart()
            val remaining = if (abandonedId != fallbackId && abandonedId != AccountSlot.DEFAULT_ACCOUNT_ID) {
                deleteSlotData(abandonedId)
                current.accounts.filterNot { it.id == abandonedId }
            } else {
                current.accounts
            }
            val updated = current.copy(
                activeAccountId = fallbackId,
                previousAccountId = null,
                accounts = remaining
            )
            AndroidAccountRegistry.write(context, updated)
            reloadOrRestart()
        }

        return Result.success(Unit)
    }

    override suspend fun removeAccount(accountId: String): Result<Unit> {
        val current = AndroidAccountRegistry.read(context)
        if (accountId == current.activeAccountId) {
            return Result.failure(IllegalStateException("Cannot remove the currently active account"))
        }
        if (accountId == AccountSlot.DEFAULT_ACCOUNT_ID) {
            return Result.failure(IllegalStateException("Cannot remove the primary account slot"))
        }

        withContext(Dispatchers.IO) {
            deleteSlotData(accountId)
            val updated = current.copy(
                accounts = current.accounts.filterNot { it.id == accountId },
                previousAccountId = current.previousAccountId?.takeIf { it != accountId }
            )
            AndroidAccountRegistry.write(context, updated)
            _accounts.value = updated.accounts
            _previousAccountId.value = updated.previousAccountId
        }

        return Result.success(Unit)
    }

    private suspend fun hasActiveTransfers(): Boolean {
        val activeTransfers = runCatching { transferRepository.observeActiveCount().first() > 0 }.getOrDefault(false)
        val pendingMirrors = runCatching { mirrorDao.pendingCount() > 0 }.getOrDefault(false)
        return activeTransfers || pendingMirrors
    }

    private suspend fun teardownBeforeRestart() {
        runCatching { WorkManager.getInstance(context).cancelAllWork().result.get() }
            .onFailure { SafeLog.w(TAG, "Failed to cancel WorkManager jobs", it) }
        runCatching { GlobalContext.get().get<MediaStoreWatcher>().stop() }
            .onFailure { SafeLog.w(TAG, "Failed to stop MediaStoreWatcher", it) }
        runCatching { telegramClient.shutdown() }
            .onFailure { SafeLog.w(TAG, "Failed to close TDLib cleanly", it) }
        runCatching { database.close() }
            .onFailure { SafeLog.w(TAG, "Failed to close Room database cleanly", it) }
    }

    private suspend fun syncSharedAppearance(fromSlotId: String, toSlotId: String) {
        if (fromSlotId == toSlotId) return
        runCatching {
            val source = dataStoreForSlot(context, fromSlotId).data.first()
            val targetStore = dataStoreForSlot(context, toSlotId)
            targetStore.edit { prefs ->
                copyPref(source, prefs, PreferenceKeys.THEME)
                copyPref(source, prefs, PreferenceKeys.LANGUAGE)
                copyPref(source, prefs, PreferenceKeys.LAUNCHER_ICON)
                copyPref(source, prefs, PreferenceKeys.DYNAMIC_COLOR)
                copyPref(source, prefs, PreferenceKeys.THEME_COLOR)
                copyPref(source, prefs, PreferenceKeys.THEME_STYLE)
                copyPref(source, prefs, PreferenceKeys.PURE_BLACK)
                copyPref(source, prefs, PreferenceKeys.LIQUID_GLASS)
                copyPref(source, prefs, PreferenceKeys.LIQUID_GLASS_BATTERY_SAVER)
                copyPref(source, prefs, PreferenceKeys.DOUBLE_TAP_SEEK_SECONDS)
            }
        }.onFailure { SafeLog.w(TAG, "Failed to sync appearance preferences", it) }
    }

    private fun <T> copyPref(
        source: Preferences,
        target: MutablePreferences,
        key: Preferences.Key<T>
    ) {
        val value = source[key] ?: return
        target[key] = value
    }

    private suspend fun reloadOrRestart() {
        val app = context.applicationContext as? TeleDriveApplication
        if (app != null) {
            app.reloadAccountSession()
        } else {
            restartProcess()
        }
    }

    private fun deleteSlotData(slotId: String) {
        if (slotId == AccountSlot.DEFAULT_ACCOUNT_ID) return
        runCatching { AndroidAccountRegistry.slotRootDir(context, slotId).deleteRecursively() }
        runCatching { context.deleteDatabase(AndroidAccountRegistry.databaseNameFor(slotId)) }
        runCatching {
            val dsName = AndroidAccountRegistry.dataStoreNameFor(slotId)
            File(context.filesDir, "datastore/$dsName.preferences_pb").delete()
        }
    }

    private fun restartProcess() {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(context, MainActivity::class.java)
        val restartIntent = Intent.makeRestartActivityTask(launchIntent.component)
        restartIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(restartIntent)
        Process.killProcess(Process.myPid())
    }

    private companion object {
        const val TAG = "AccountSwitcher"
    }
}
