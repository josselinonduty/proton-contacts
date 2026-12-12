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

package ch.protonmail.android.mailcontact.presentation.contactform

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.domain.model.form.ContactForm
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormEffect
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormEvent
import ch.protonmail.android.mailcontact.domain.model.form.OtherKind
import ch.protonmail.android.mailcontact.domain.repository.ContactEditor
import ch.protonmail.android.mailcontact.domain.repository.ContactEditorRepository
import ch.protonmail.android.mailsession.domain.usecase.ObservePrimaryUserId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

import javax.inject.Inject

sealed interface ContactFormState {
    data object Loading : ContactFormState
    data object LoadingFailed : ContactFormState
    data class Editing(val form: ContactForm, val isNew: Boolean, val hasChanges: Boolean) : ContactFormState
}

@HiltViewModel
class ContactFormViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    observePrimaryUserId: ObservePrimaryUserId,
    private val contactEditorRepository: ContactEditorRepository,
    private val prefillStore: ContactFormPrefillStore
) : ViewModel() {

    private val contactId: ContactId? = savedStateHandle.get<String>(ContactFormScreen.CONTACT_FORM_ID_KEY)
        ?.takeUnless { it == ContactFormScreen.NEW_CONTACT }
        ?.let(::ContactId)

    private val mutableState = MutableStateFlow<ContactFormState>(ContactFormState.Loading)
    val state: StateFlow<ContactFormState> = mutableState.asStateFlow()

    private val effectChannel = Channel<ContactFormEffect>(Channel.BUFFERED)
    val effects: Flow<ContactFormEffect> = effectChannel.receiveAsFlow()

    /** Events are forwarded to the SDK strictly in order. */
    private val events = Channel<ContactFormEvent>(Channel.UNLIMITED)

    /** Text edits not yet acknowledged by the SDK; while > 0 the local copy is the source of truth. */
    private var pendingTextEdits = 0

    private var editor: ContactEditor? = null

    init {
        viewModelScope.launch {
            val userId = observePrimaryUserId().filterNotNull().first()
            val result = if (contactId == null) {
                contactEditorRepository.newContact(userId)
            } else {
                contactEditorRepository.editContact(userId, contactId)
            }
            result.fold(
                ifLeft = { mutableState.value = ContactFormState.LoadingFailed },
                ifRight = { start(it) }
            )
        }
    }

    private fun start(editor: ContactEditor) {
        this.editor = editor
        val isNew = contactId == null
        mutableState.value = ContactFormState.Editing(editor.form.value, isNew, hasChanges = false)

        editor.form.onEach { form ->
            if (pendingTextEdits == 0) {
                mutableState.update { current ->
                    (current as? ContactFormState.Editing)?.copy(form = form) ?: current
                }
            }
        }.launchIn(viewModelScope)

        editor.effects.onEach { effectChannel.send(it) }.launchIn(viewModelScope)

        viewModelScope.launch {
            for (event in events) {
                editor.send(event)
                if (event.isTextEdit()) pendingTextEdits--
                if (pendingTextEdits == 0) {
                    mutableState.update { current ->
                        (current as? ContactFormState.Editing)?.copy(form = editor.form.value) ?: current
                    }
                }
            }
        }

        if (isNew) prefillStore.consume()?.let { prefill -> viewModelScope.launch { applyPrefill(editor, prefill) } }
    }

    /**
     * The SDK adds list rows asynchronously, so each value is only sent once its row exists; otherwise the update
     * targets a missing index and is dropped.
     */
    private suspend fun applyPrefill(editor: ContactEditor, prefill: ContactFormPrefill) {
        suspend fun addRow(
            add: ContactFormEvent,
            size: (ContactForm) -> Int,
            index: Int,
            fill: ContactFormEvent
        ) {
            onEvent(add)
            withTimeoutOrNull(PREFILL_ROW_TIMEOUT_MS) { editor.form.first { size(it) > index } }
            onEvent(fill)
        }
        prefill.firstName?.let { onEvent(ContactFormEvent.UpdateFirstName(it)) }
        prefill.lastName?.let { onEvent(ContactFormEvent.UpdateLastName(it)) }
        prefill.displayName?.let { onEvent(ContactFormEvent.UpdateDisplayName(it)) }
        prefill.phones.forEachIndexed { index, phone ->
            addRow(
                add = ContactFormEvent.AddPhone,
                size = { it.phones.size },
                index = index,
                fill = ContactFormEvent.UpdatePhoneValue(index, phone)
            )
        }
        prefill.emails.forEachIndexed { index, email ->
            addRow(
                add = ContactFormEvent.AddEmail,
                size = { it.emails.size },
                index = index,
                fill = ContactFormEvent.UpdateEmailValue(index, email)
            )
        }
        prefill.notes.forEachIndexed { index, note ->
            addRow(
                add = ContactFormEvent.AddNote,
                size = { it.notes.size },
                index = index,
                fill = ContactFormEvent.UpdateNote(index, note)
            )
        }
        prefill.organization?.let { org ->
            addRow(
                add = ContactFormEvent.AddOther,
                size = { it.others.size },
                index = 0,
                fill = ContactFormEvent.UpdateOtherKind(0, OtherKind.Organization)
            )
            onEvent(ContactFormEvent.UpdateOtherValue(0, org))
        }
    }

    fun onEvent(event: ContactFormEvent) {
        val current = mutableState.value as? ContactFormState.Editing ?: return
        if (event.isTextEdit()) {
            pendingTextEdits++
            mutableState.value = current.copy(form = current.form.applyTextEdit(event), hasChanges = true)
        } else if (event !is ContactFormEvent.Submit && event !is ContactFormEvent.Cancel) {
            mutableState.value = current.copy(hasChanges = true)
        }
        events.trySend(event)
    }

    override fun onCleared() {
        events.close()
        editor?.close()
        super.onCleared()
    }

    private companion object {
        const val PREFILL_ROW_TIMEOUT_MS = 3_000L
    }
}

private fun ContactFormEvent.isTextEdit() = when (this) {
    is ContactFormEvent.UpdateFirstName,
    is ContactFormEvent.UpdateLastName,
    is ContactFormEvent.UpdateDisplayName,
    is ContactFormEvent.UpdateEmailValue,
    is ContactFormEvent.UpdatePhoneValue,
    is ContactFormEvent.UpdateAddressStreet,
    is ContactFormEvent.UpdateAddressPostalCode,
    is ContactFormEvent.UpdateAddressCity,
    is ContactFormEvent.UpdateAddressRegion,
    is ContactFormEvent.UpdateAddressCountry,
    is ContactFormEvent.UpdateNote,
    is ContactFormEvent.UpdateGender,
    is ContactFormEvent.UpdateOtherValue -> true

    else -> false
}

private fun <T> List<T>.replace(index: Int, transform: (T) -> T) =
    mapIndexed { i, item -> if (i == index) transform(item) else item }

/** Mirrors the SDK reducer for plain text edits, so typing is reflected immediately. */
private fun ContactForm.applyTextEdit(event: ContactFormEvent): ContactForm = when (event) {
    is ContactFormEvent.UpdateFirstName -> copy(firstName = event.value)
    is ContactFormEvent.UpdateLastName -> copy(lastName = event.value)
    is ContactFormEvent.UpdateDisplayName -> copy(displayName = event.value)
    is ContactFormEvent.UpdateEmailValue ->
        copy(emails = emails.replace(event.index) { it.copy(address = event.value) })
    is ContactFormEvent.UpdatePhoneValue -> copy(phones = phones.replace(event.index) { it.copy(number = event.value) })
    is ContactFormEvent.UpdateAddressStreet ->
        copy(addresses = addresses.replace(event.index) { it.copy(street = event.value) })

    is ContactFormEvent.UpdateAddressPostalCode ->
        copy(addresses = addresses.replace(event.index) { it.copy(postalCode = event.value) })

    is ContactFormEvent.UpdateAddressCity ->
        copy(addresses = addresses.replace(event.index) { it.copy(city = event.value) })

    is ContactFormEvent.UpdateAddressRegion ->
        copy(addresses = addresses.replace(event.index) { it.copy(region = event.value) })

    is ContactFormEvent.UpdateAddressCountry ->
        copy(addresses = addresses.replace(event.index) { it.copy(country = event.value) })

    is ContactFormEvent.UpdateNote -> copy(notes = notes.replace(event.index) { event.value })
    is ContactFormEvent.UpdateGender -> copy(gender = event.value)
    is ContactFormEvent.UpdateOtherValue -> copy(others = others.replace(event.index) { it.copy(value = event.value) })
    else -> this
}
