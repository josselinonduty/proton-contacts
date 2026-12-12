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

package ch.protonmail.android.mailcontact.presentation.tools

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ch.protonmail.android.mailcontact.domain.model.ContactMetadata
import ch.protonmail.android.mailcontact.domain.repository.ContactEditorRepository
import ch.protonmail.android.mailcontact.domain.repository.ContactRepository
import ch.protonmail.android.mailcontact.domain.usecase.MergeContacts
import ch.protonmail.android.mailcontact.presentation.R
import ch.protonmail.android.mailsession.domain.usecase.ObservePrimaryUserId
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import javax.inject.Inject

sealed interface ContactToolsEffect {
    data class Message(val text: String) : ContactToolsEffect
    data class Share(val fileName: String, val vCard: String) : ContactToolsEffect
}

data class MergeState(
    val isScanning: Boolean = true,
    val isMerging: Boolean = false,
    val groups: List<List<ContactMetadata.Contact>> = emptyList()
)

/** Import / export / merge — the bulk tools of the web client's contacts "Settings" menu. */
@HiltViewModel
class ContactToolsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    observePrimaryUserId: ObservePrimaryUserId,
    private val contactRepository: ContactRepository,
    private val contactEditorRepository: ContactEditorRepository,
    private val mergeContacts: MergeContacts
) : ViewModel() {

    private val primaryUserId = observePrimaryUserId().filterNotNull()

    private val mutableBusy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = mutableBusy.asStateFlow()

    private val mutableMergeState = MutableStateFlow(MergeState())
    val mergeState: StateFlow<MergeState> = mutableMergeState.asStateFlow()

    private val effectChannel = Channel<ContactToolsEffect>(Channel.BUFFERED)
    val effects: Flow<ContactToolsEffect> = effectChannel.receiveAsFlow()

    fun importVCardFile(uri: Uri) = runBusy {
        val raw = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
            }.getOrNull()
        }
        val cards = raw?.let(::splitVCards).orEmpty()
        if (cards.isEmpty()) {
            message(context.getString(R.string.contact_list_import_failed))
            return@runBusy
        }
        val userId = primaryUserId.first()
        var imported = 0
        var failed = 0
        cards.forEach { card ->
            contactEditorRepository.importVCard(userId, card).fold({ failed++ }, { imported++ })
        }
        message(
            if (failed == 0) context.getString(R.string.contact_list_import_done, imported)
            else context.getString(R.string.contact_list_import_partial, imported, failed)
        )
    }

    fun exportAll() = runBusy {
        val userId = primaryUserId.first()
        val contacts = loadContacts()
        if (contacts.isEmpty()) {
            message(context.getString(R.string.contact_list_export_failed))
            return@runBusy
        }
        val cards = contacts.mapNotNull { contactEditorRepository.exportVCard(userId, it.id).getOrNull() }
        if (cards.isEmpty()) {
            message(context.getString(R.string.contact_list_export_failed))
        } else {
            effectChannel.send(
                ContactToolsEffect.Share("proton-contacts.vcf", cards.joinToString("\r\n") { it.trimEnd() + "\r\n" })
            )
            message(context.getString(R.string.contact_list_export_done, cards.size))
        }
    }

    fun scanDuplicates() {
        viewModelScope.launch {
            mutableMergeState.value = MergeState(isScanning = true)
            val groups = mergeContacts.findDuplicates(loadContacts())
            mutableMergeState.value = MergeState(isScanning = false, groups = groups)
        }
    }

    fun merge(groups: List<List<ContactMetadata.Contact>>) {
        viewModelScope.launch {
            mutableMergeState.value = mutableMergeState.value.copy(isMerging = true)
            val userId = primaryUserId.first()
            var merged = 0
            var failed = false
            groups.forEach { group ->
                mergeContacts(userId, group.map { it.id }).fold({ failed = true }, { merged++ })
            }
            message(
                if (failed) context.getString(R.string.contact_merge_failed)
                else context.getString(R.string.contact_merge_done, merged)
            )
            val remaining = mergeContacts.findDuplicates(loadContacts())
            mutableMergeState.value = MergeState(isScanning = false, groups = remaining)
        }
    }

    private suspend fun loadContacts(): List<ContactMetadata.Contact> {
        val userId = primaryUserId.first()
        return contactRepository.observeAllContacts(userId).first()
            .getOrNull()
            .orEmpty()
            .filterIsInstance<ContactMetadata.Contact>()
    }

    private suspend fun message(text: String) = effectChannel.send(ContactToolsEffect.Message(text))

    private fun runBusy(block: suspend () -> Unit) {
        if (mutableBusy.value) return
        viewModelScope.launch {
            mutableBusy.value = true
            try {
                block()
            } finally {
                mutableBusy.value = false
            }
        }
    }

    companion object {

        /** Splits a .vcf file that may contain many cards into single cards. */
        fun splitVCards(raw: String): List<String> {
            val result = mutableListOf<String>()
            val current = StringBuilder()
            var depth = 0
            raw.lineSequence().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.equals("BEGIN:VCARD", ignoreCase = true)) depth++
                if (depth > 0) current.append(line.trimEnd('\r')).append("\r\n")
                if (trimmed.equals("END:VCARD", ignoreCase = true) && depth > 0) {
                    depth--
                    if (depth == 0) {
                        result += current.toString()
                        current.clear()
                    }
                }
            }
            return result
        }
    }
}
