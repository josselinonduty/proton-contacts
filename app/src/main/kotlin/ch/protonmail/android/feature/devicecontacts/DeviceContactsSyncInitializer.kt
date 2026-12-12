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

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.startup.Initializer
import ch.protonmail.android.initializer.LoggerInitializer
import ch.protonmail.android.mailcontact.domain.repository.ContactRepository
import ch.protonmail.android.mailsession.domain.model.AccountState
import ch.protonmail.android.mailsession.domain.repository.UserSessionRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps one device account per signed in Proton account and asks Android to sync it whenever the Proton
 * address book changes. Sync itself runs in [ContactsSyncAdapter].
 */
@Singleton
class DeviceContactsSyncCoordinator @Inject constructor(
    private val userSessionRepository: UserSessionRepository,
    private val contactRepository: ContactRepository,
    private val accounts: DeviceContactsAccounts
) {

    @OptIn(FlowPreview::class)
    fun start(context: Context, scope: CoroutineScope) {
        scope.launch {
            userSessionRepository.observeAccounts()
                .debounce(ACCOUNTS_DEBOUNCE_MS)
                .distinctUntilChanged()
                .collectLatest { all ->
                    // Signed out users lose their device copy; users only needing to re-authenticate keep it.
                    // An empty list can also mean the account store is still loading: only trust it once confirmed.
                    if (all.isNotEmpty() || userSessionRepository.isSignedOut()) {
                        accounts.removeAccountsExcept(all.map { it.userId }.toSet())
                    }
                    val ready = all.filter { it.state == AccountState.Ready }
                    if (!hasContactsPermission(context)) return@collectLatest
                    ready.forEach { account ->
                        val deviceAccount = accounts.ensureAccount(account.userId, account.primaryAddress)
                        accounts.requestSync(deviceAccount)
                        launch {
                            contactRepository.observeAllContacts(account.userId)
                                .distinctUntilChanged()
                                .drop(1)
                                .debounce(CHANGE_DEBOUNCE_MS)
                                .collectLatest { accounts.requestSync(deviceAccount) }
                        }
                    }
                }
        }
    }

    /** Called when contacts permission is granted, to start syncing right away. */
    suspend fun onPermissionGranted() {
        val ready = userSessionRepository.observeAccounts().first()
            .filter { it.state == AccountState.Ready }
        ready.forEach { account ->
            accounts.requestSync(accounts.ensureAccount(account.userId, account.primaryAddress), manual = true)
        }
    }

    companion object {

        private const val CHANGE_DEBOUNCE_MS = 3_000L
        private const val ACCOUNTS_DEBOUNCE_MS = 1_500L

        fun hasContactsPermission(context: Context) = listOf(
            Manifest.permission.READ_CONTACTS,
            Manifest.permission.WRITE_CONTACTS
        ).all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    }
}

class DeviceContactsSyncInitializer : Initializer<Unit> {

    override fun create(context: Context) {
        EntryPointAccessors.fromApplication(context.applicationContext, InitializerEntryPoint::class.java)
            .coordinator()
            .start(context.applicationContext, CoroutineScope(Dispatchers.IO + SupervisorJob()))
    }

    override fun dependencies(): List<Class<out Initializer<*>>> = listOf(LoggerInitializer::class.java)

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface InitializerEntryPoint {

        fun coordinator(): DeviceContactsSyncCoordinator
    }
}
