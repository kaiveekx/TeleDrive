package com.drdisagree.teledrive.core.account

import com.drdisagree.teledrive.core.telegram.TelegramUser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

@Serializable
data class AccountSlot(
    val id: String,
    val phone: String? = null,
    val displayName: String? = null,
    val username: String? = null,
    val userId: Long? = null,
    val isPremium: Boolean = false,
    val lastUsedAt: Long = 0L
) {
    val label: String
        get() = displayName?.takeIf { it.isNotBlank() }
            ?: username?.takeIf { it.isNotBlank() }?.let { "@$it" }
            ?: phone?.takeIf { it.isNotBlank() }?.let { if (it.startsWith("+")) it else "+$it" }
            ?: if (id == DEFAULT_ACCOUNT_ID) "Primary Account" else "New Account"

    val initials: String
        get() {
            val parts = label.removePrefix("@").split(" ").filter { it.isNotBlank() }
            return if (parts.size >= 2) {
                (parts[0].take(1) + parts[1].take(1)).uppercase()
            } else {
                val digits = phone.orEmpty().filter(Char::isDigit)
                if (digits.length >= 2 && displayName.isNullOrBlank() && username.isNullOrBlank()) {
                    digits.takeLast(2)
                } else {
                    label.removePrefix("@").take(2).uppercase().ifBlank { "TD" }
                }
            }
        }

    companion object {
        const val DEFAULT_ACCOUNT_ID = "default"
    }
}

@Serializable
data class AccountRegistry(
    val activeAccountId: String = AccountSlot.DEFAULT_ACCOUNT_ID,
    val previousAccountId: String? = null,
    val accounts: List<AccountSlot> = listOf(AccountSlot(id = AccountSlot.DEFAULT_ACCOUNT_ID))
)

interface AccountSwitcher {
    val isSupported: Boolean
    val accounts: StateFlow<List<AccountSlot>>
    val activeAccountId: StateFlow<String>
    val previousAccountId: StateFlow<String?>

    fun syncActiveProfile(user: TelegramUser)

    suspend fun switchTo(accountId: String): Result<Unit>

    suspend fun addNewAccount(): Result<Unit>

    suspend fun cancelAddAccount(): Result<Unit>

    suspend fun removeAccount(accountId: String): Result<Unit>
}

object NoopAccountSwitcher : AccountSwitcher {
    private val _accounts = MutableStateFlow<List<AccountSlot>>(emptyList())
    private val _active = MutableStateFlow(AccountSlot.DEFAULT_ACCOUNT_ID)
    private val _previous = MutableStateFlow<String?>(null)

    override val isSupported: Boolean = false
    override val accounts: StateFlow<List<AccountSlot>> = _accounts.asStateFlow()
    override val activeAccountId: StateFlow<String> = _active.asStateFlow()
    override val previousAccountId: StateFlow<String?> = _previous.asStateFlow()

    override fun syncActiveProfile(user: TelegramUser) = Unit
    override suspend fun switchTo(accountId: String): Result<Unit> = Result.success(Unit)
    override suspend fun addNewAccount(): Result<Unit> = Result.success(Unit)
    override suspend fun cancelAddAccount(): Result<Unit> = Result.success(Unit)
    override suspend fun removeAccount(accountId: String): Result<Unit> = Result.success(Unit)
}
