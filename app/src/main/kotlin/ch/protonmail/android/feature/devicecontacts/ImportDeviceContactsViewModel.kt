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

import android.content.Context
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ch.protonmail.android.mailcontact.domain.model.ContactMetadata
import ch.protonmail.android.mailcontact.domain.model.form.ContactForm
import ch.protonmail.android.mailcontact.domain.repository.ContactRepository
import ch.protonmail.android.mailcontact.domain.usecase.MergeContacts
import ch.protonmail.android.mailcontact.domain.usecase.SaveContactForm
import ch.protonmail.android.mailsession.domain.usecase.ObservePrimaryUserId
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class DeviceContactItem(
    val key: Long,
    val name: String,
    val subtitle: String,
    val form: ContactForm,
    val alreadyInProton: Boolean
)

data class ImportDeviceContactsState(
    val hasPermission: Boolean = false,
    val isLoading: Boolean = false,
    val isImporting: Boolean = false,
    val progress: Int = 0,
    val items: List<DeviceContactItem> = emptyList(),
    val selected: Set<Long> = emptySet(),
    val resultMessage: Pair<Int, Int>? = null
)

/** Copies contacts from other device accounts (Google, SIM, phone...) into the Proton address book. */
@HiltViewModel
class ImportDeviceContactsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    observePrimaryUserId: ObservePrimaryUserId,
    private val accounts: DeviceContactsAccounts,
    private val contactRepository: ContactRepository,
    private val saveContactForm: SaveContactForm,
    private val coordinator: DeviceContactsSyncCoordinator
) : ViewModel() {

    private val primaryUserId = observePrimaryUserId().filterNotNull()

    private val mutableState = MutableStateFlow(
        ImportDeviceContactsState(hasPermission = DeviceContactsSyncCoordinator.hasContactsPermission(context))
    )
    val state: StateFlow<ImportDeviceContactsState> = mutableState.asStateFlow()

    init {
        if (mutableState.value.hasPermission) load()
    }

    fun onPermissionResult(granted: Boolean) {
        mutableState.update { it.copy(hasPermission = granted) }
        if (granted) {
            viewModelScope.launch { coordinator.onPermissionGranted() }
            load()
        }
    }

    fun toggle(key: Long) = mutableState.update {
        it.copy(selected = if (key in it.selected) it.selected - key else it.selected + key)
    }

    fun selectAll(select: Boolean) = mutableState.update { state ->
        state.copy(selected = if (select) state.items.filterNot { it.alreadyInProton }.map { it.key }.toSet() else emptySet())
    }

    fun import() {
        val current = mutableState.value
        val toImport = current.items.filter { it.key in current.selected }
        if (toImport.isEmpty() || current.isImporting) return
        viewModelScope.launch {
            mutableState.update { it.copy(isImporting = true, progress = 0) }
            val userId = primaryUserId.first()
            var ok = 0
            var failed = 0
            toImport.forEachIndexed { index, item ->
                saveContactForm.create(userId, item.form).fold({ failed++ }, { ok++ })
                mutableState.update { it.copy(progress = index + 1) }
            }
            mutableState.update { it.copy(isImporting = false, resultMessage = ok to failed, selected = emptySet()) }
            accounts.accountFor(userId)?.let { accounts.requestSync(it, manual = true) }
            load()
        }
    }

    fun consumeResult() = mutableState.update { it.copy(resultMessage = null) }

    private fun load() {
        viewModelScope.launch {
            mutableState.update { it.copy(isLoading = true) }
            val userId = primaryUserId.first()
            val proton = contactRepository.observeAllContacts(userId).first().getOrNull().orEmpty()
                .filterIsInstance<ContactMetadata.Contact>()
            val protonNames = proton.mapNotNull { MergeContacts.normaliseName(it.name) }.toSet()
            val protonEmails = proton.flatMap { c -> c.emails.map { it.email.trim().lowercase() } }.toSet()
            val items = withContext(Dispatchers.IO) { readDeviceContacts() }.map { (key, form) ->
                val name = form.displayName.ifBlank { listOf(form.firstName, form.lastName).joinToString(" ").trim() }
                    .ifBlank { form.emails.firstOrNull()?.address ?: form.phones.firstOrNull()?.number.orEmpty() }
                val already = MergeContacts.normaliseName(name) in protonNames ||
                    form.emails.any { it.address.trim().lowercase() in protonEmails }
                DeviceContactItem(
                    key = key,
                    name = name,
                    subtitle = form.phones.firstOrNull()?.number ?: form.emails.firstOrNull()?.address.orEmpty(),
                    form = form,
                    alreadyInProton = already
                )
            }.filter { it.name.isNotBlank() }.sortedBy { it.name.lowercase() }
            mutableState.update { state ->
                state.copy(
                    isLoading = false,
                    items = items,
                    selected = items.filterNot { it.alreadyInProton }.map { it.key }.toSet()
                )
            }
        }
    }

    /** Device contacts not coming from Proton, one per aggregated contact (all its raw contacts merged). */
    private fun readDeviceContacts(): List<Pair<Long, ContactForm>> {
        val ownType = accounts.accountType
        val rawToContact = mutableMapOf<Long, Long>()
        context.contentResolver.query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts._ID, RawContacts.CONTACT_ID),
            "${RawContacts.DELETED} = 0 AND (${RawContacts.ACCOUNT_TYPE} IS NULL OR ${RawContacts.ACCOUNT_TYPE} != ?)",
            arrayOf(ownType),
            null
        )?.use { c -> while (c.moveToNext()) rawToContact[c.getLong(0)] = c.getLong(1) }
        if (rawToContact.isEmpty()) return emptyList()

        val forms = context.contentResolver.query(
            Data.CONTENT_URI,
            DeviceContactMapper.projection,
            "${RawContacts.ACCOUNT_TYPE} IS NULL OR ${RawContacts.ACCOUNT_TYPE} != ?",
            arrayOf(ownType),
            null
        )?.use { DeviceContactMapper.readForms(it) }.orEmpty()

        return forms.entries
            .filter { it.key in rawToContact }
            .groupBy { rawToContact.getValue(it.key) }
            .map { (contactId, entries) ->
                contactId to entries.map { it.value }.reduce { acc, form -> MergeContacts.mergeForms(acc, form) }
            }
    }
}
