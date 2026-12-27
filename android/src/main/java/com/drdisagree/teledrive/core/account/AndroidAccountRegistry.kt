package com.drdisagree.teledrive.core.account

import android.content.Context
import com.drdisagree.teledrive.core.common.SafeLog
import com.drdisagree.teledrive.data.local.database.TeleDriveDatabase
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

object AndroidAccountRegistry {

    private const val TAG = "AccountRegistry"
    private const val ACCOUNTS_DIR = "accounts"
    private const val REGISTRY_FILE = "registry.json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    @Volatile
    private var cachedActiveSlot: String? = null

    fun activeSlot(context: Context): String {
        cachedActiveSlot?.let { return it }
        synchronized(this) {
            cachedActiveSlot?.let { return it }
            val registry = read(context)
            val resolved = registry.activeAccountId
                .takeIf { id -> registry.accounts.any { it.id == id } }
                ?: AccountSlot.DEFAULT_ACCOUNT_ID
            cachedActiveSlot = resolved
            return resolved
        }
    }

    fun read(context: Context): AccountRegistry {
        val file = registryFile(context)
        if (!file.exists()) {
            val initial = AccountRegistry(
                activeAccountId = AccountSlot.DEFAULT_ACCOUNT_ID,
                accounts = listOf(
                    AccountSlot(
                        id = AccountSlot.DEFAULT_ACCOUNT_ID,
                        lastUsedAt = System.currentTimeMillis()
                    )
                )
            )
            write(context, initial)
            return initial
        }

        return runCatching {
            json.decodeFromString(AccountRegistry.serializer(), file.readText())
        }.getOrElse { error ->
            SafeLog.w(TAG, "Failed to read account registry, using default", error)
            AccountRegistry()
        }.let { reg ->
            if (reg.accounts.isEmpty()) {
                AccountRegistry()
            } else {
                reg
            }
        }
    }

    fun write(context: Context, registry: AccountRegistry) {
        synchronized(this) {
            val file = registryFile(context)
            file.parentFile?.mkdirs()
            val temp = File(file.parentFile, "$REGISTRY_FILE.tmp")
            temp.writeText(json.encodeToString(AccountRegistry.serializer(), registry))
            runCatching {
                Files.move(
                    temp.toPath(),
                    file.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                )
            }.getOrElse {
                if (file.exists()) file.delete()
                temp.renameTo(file)
            }
            cachedActiveSlot = registry.activeAccountId
        }
    }

    fun filesDirFor(context: Context, slotId: String): File {
        if (slotId == AccountSlot.DEFAULT_ACCOUNT_ID) return context.filesDir
        return File(File(File(context.filesDir, ACCOUNTS_DIR), slotId), "files").apply { mkdirs() }
    }

    fun cacheDirFor(context: Context, slotId: String): File {
        if (slotId == AccountSlot.DEFAULT_ACCOUNT_ID) return context.cacheDir
        return File(File(File(context.filesDir, ACCOUNTS_DIR), slotId), "cache").apply { mkdirs() }
    }

    fun slotRootDir(context: Context, slotId: String): File =
        File(File(context.filesDir, ACCOUNTS_DIR), slotId)

    fun databaseNameFor(slotId: String): String =
        if (slotId == AccountSlot.DEFAULT_ACCOUNT_ID) TeleDriveDatabase.NAME
        else "teledrive_$slotId.db"

    fun dataStoreNameFor(slotId: String): String =
        if (slotId == AccountSlot.DEFAULT_ACCOUNT_ID) "settings"
        else "settings_$slotId"

    private fun registryFile(context: Context): File =
        File(File(context.filesDir, ACCOUNTS_DIR), REGISTRY_FILE)
}
