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

package ch.protonmail.android.mailcontact.domain.repository

import arrow.core.Either
import ch.protonmail.android.mailcommon.domain.model.DataError
import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.domain.model.form.ContactForm
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormEffect
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import me.proton.core.domain.entity.UserId

/**
 * A live editing session of one contact, backed by an SDK widget. The SDK encrypts and signs the
 * contact cards on [ContactFormEvent.Submit]; nothing is written to the server before that.
 */
interface ContactEditor {

    val form: StateFlow<ContactForm>
    val effects: Flow<ContactFormEffect>

    suspend fun send(event: ContactFormEvent)

    /** Releases the native widget. The editor must not be used afterwards. */
    fun close()
}

interface ContactEditorRepository {

    suspend fun newContact(userId: UserId): Either<DataError, ContactEditor>

    suspend fun editContact(userId: UserId, contactId: ContactId): Either<DataError, ContactEditor>

    /** Decrypted, structured content of a stored contact (read only). */
    suspend fun getContactForm(userId: UserId, contactId: ContactId): Either<DataError, ContactForm>

    /** Imports one or more vCards through the SDK, which encrypts and signs them. */
    suspend fun importVCard(userId: UserId, vCard: String): Either<DataError, Unit>

    /** Exports a contact as a vCard (decrypted, for sharing or backup). */
    suspend fun exportVCard(userId: UserId, contactId: ContactId): Either<DataError, String>
}
