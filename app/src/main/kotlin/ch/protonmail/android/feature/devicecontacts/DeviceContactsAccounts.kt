/*
 * Copyright (c) 2026 Proton Technologies AG
 * This file is part of Proton Technologies AG and Proton Mail.
 *
 * Proton Mail is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * Proton Mail is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with Proton Mail. If not, see <https://www.gnu.org/licenses/>.
 */
package ch.protonmail.android.feature.devicecontacts

import android.accounts.Account
import android.accounts.AccountManager
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.os.Bundle
import android.provider.ContactsContract
import ch.protonmail.android.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.proton.core.domain.entity.UserId
import timber.log.Timber

import javax.inject.Inject
import javax.inject.Singleton

/**
 * One Android account per signed in Proton account. Contacts are synced into it, so the dialer, messaging apps
 * and every contact picker on the device can see them.
 */
@Singleton
class DeviceContactsAccounts @Inject constructor(
    @ApplicationContext private val context: Context
) {

    val accountType: String get() = context.getString(R.string.account_type)

    private val accountManager: AccountManager get() = AccountManager.get(context)

    fun accounts(): List<Account> = accountManager.getAccountsByType(accountType).toList()

    fun userIdOf(account: Account): UserId? = accountManager.getUserData(account, KEY_USER_ID)?.let(::UserId)

    suspend fun accountFor(userId: UserId): Account? = withContext(Dispatchers.IO) {
        accounts().firstOrNull { userIdOf(it) == userId }
    }

    /** Creates or renames the account of [userId], and turns automatic sync on. */
    suspend fun ensureAccount(userId: UserId, name: String): Account {
        val account = withContext(Dispatchers.IO) {
            val existing = accounts().firstOrNull { userIdOf(it) == userId }
            when {
                existing == null -> Account(name, accountType).also {
                    val userData = Bundle().apply { putString(KEY_USER_ID, userId.id) }
                    val added = accountManager.addAccountExplicitly(it, null, userData)
                    if (!added) Timber.w("Device contacts: could not add account")
                    makeContactsVisible(it)
                }

                // Renaming blocks until the account manager answers, so it must not run on the caller's thread.
                existing.name != name -> runCatching {
                    accountManager.renameAccount(existing, name, null, null).result
                }.getOrNull() ?: existing

                else -> existing
            }
        }
        ContentResolver.setIsSyncable(account, ContactsContract.AUTHORITY, 1)
        ContentResolver.setSyncAutomatically(account, ContactsContract.AUTHORITY, true)
        ContentResolver.addPeriodicSync(account, ContactsContract.AUTHORITY, Bundle.EMPTY, PERIODIC_SYNC_SECONDS)
        return account
    }

    /** Removes the accounts (and so the synced contacts) of users who signed out. */
    fun removeAccountsExcept(userIds: Set<UserId>) {
        accounts().filter { userIdOf(it) !in userIds }.forEach { account ->
            Timber.d("Device contacts: removing account of signed out user")
            accountManager.removeAccountExplicitly(account)
        }
    }

    fun requestSync(
        account: Account,
        manual: Boolean = false,
        upload: Boolean = false
    ) {
        val extras = Bundle().apply {
            if (upload) putBoolean(ContentResolver.SYNC_EXTRAS_UPLOAD, true)
            if (manual) {
                putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
                putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
            }
        }
        ContentResolver.requestSync(account, ContactsContract.AUTHORITY, extras)
    }

    private fun makeContactsVisible(account: Account) {
        runCatching {
            val values = ContentValues().apply {
                put(ContactsContract.Settings.ACCOUNT_NAME, account.name)
                put(ContactsContract.Settings.ACCOUNT_TYPE, account.type)
                put(ContactsContract.Settings.UNGROUPED_VISIBLE, 1)
                put(ContactsContract.Settings.SHOULD_SYNC, 1)
            }
            context.contentResolver.insert(
                ContactsContract.Settings.CONTENT_URI.buildUpon()
                    .appendQueryParameter(ContactsContract.CALLER_IS_SYNCADAPTER, "true")
                    .build(),
                values
            )
        }.onFailure { Timber.w(it, "Device contacts: could not mark contacts visible") }
    }

    companion object {

        private const val KEY_USER_ID = "proton_user_id"
        private const val PERIODIC_SYNC_SECONDS = 60L * 60L * 6L
    }
}
