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

package ch.protonmail.android.mailcontact.data.editor

import ch.protonmail.android.mailcontact.domain.model.form.ContactForm
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormEffect
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormEvent
import ch.protonmail.android.mailcontact.domain.repository.ContactEditor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import timber.log.Timber

/**
 * Bridges an SDK contact create/edit widget to [ContactEditor].
 *
 * Effect callbacks arrive from the SDK while it may still be inside `update`, so they never call back into the
 * widget synchronously: a render only schedules a refresh of the view state.
 */
internal class WidgetContactEditor(private val scope: CoroutineScope) : ContactEditor {

    private val mutableForm = MutableStateFlow(ContactForm())
    override val form: StateFlow<ContactForm> = mutableForm.asStateFlow()

    private val effectChannel = Channel<ContactFormEffect>(Channel.BUFFERED)
    override val effects: Flow<ContactFormEffect> = effectChannel.receiveAsFlow()

    private val mutex = Mutex()

    private lateinit var update: suspend (ContactFormEvent) -> Unit
    private lateinit var view: suspend () -> ContactForm
    private lateinit var destroy: () -> Unit

    @Volatile
    private var closed = false

    fun attach(
        update: suspend (ContactFormEvent) -> Unit,
        view: suspend () -> ContactForm,
        destroy: () -> Unit,
        initial: ContactForm? = null
    ) {
        this.update = update
        this.view = view
        this.destroy = destroy
        initial?.let { mutableForm.value = it }
        scope.launch { refresh() }
    }

    override suspend fun send(event: ContactFormEvent) {
        if (closed) return
        mutex.withLock {
            if (closed) return
            runCatching { update(event) }.onFailure {
                Timber.e(it, "contact-editor: update failed")
                effectChannel.trySend(ContactFormEffect.Error(it.message.orEmpty()))
            }
        }
        refresh()
    }

    private suspend fun refresh() {
        if (closed) return
        runCatching { view() }
            .onSuccess { mutableForm.value = it }
            .onFailure { Timber.e(it, "contact-editor: reading the view state failed") }
    }

    fun onRender() {
        scope.launch { refresh() }
    }

    fun onDismiss() {
        effectChannel.trySend(ContactFormEffect.Dismissed)
    }

    fun onError(message: String) {
        effectChannel.trySend(ContactFormEffect.Error(message))
    }

    fun onNameMissing() {
        effectChannel.trySend(ContactFormEffect.NameMissing)
    }

    override fun close() {
        if (closed) return
        closed = true
        runCatching { destroy() }.onFailure { Timber.e(it, "contact-editor: destroy failed") }
    }
}
