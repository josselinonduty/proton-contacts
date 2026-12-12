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

package ch.protonmail.android.mailcontact.domain.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import ch.protonmail.android.mailcommon.domain.model.DataError
import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.domain.model.form.ContactForm
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormEffect
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormEvent
import ch.protonmail.android.mailcontact.domain.repository.ContactEditor
import ch.protonmail.android.mailcontact.domain.repository.ContactEditorRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import me.proton.core.domain.entity.UserId

import javax.inject.Inject

/**
 * Saves a complete [ContactForm] without UI, by replaying it into the SDK contact editor.
 * Used by merge, device import and device sync.
 */
class SaveContactForm @Inject constructor(
    private val contactEditorRepository: ContactEditorRepository
) {

    suspend fun create(userId: UserId, form: ContactForm): Either<DataError, Unit> =
        contactEditorRepository.newContact(userId).fold(
            ifLeft = { it.left() },
            ifRight = { editor -> editor.saveAs(form) }
        )

    suspend fun update(
        userId: UserId,
        contactId: ContactId,
        form: ContactForm
    ): Either<DataError, Unit> = contactEditorRepository.editContact(userId, contactId).fold(
        ifLeft = { it.left() },
        ifRight = { editor -> editor.saveAs(form) }
    )

    private suspend fun ContactEditor.saveAs(target: ContactForm): Either<DataError, Unit> = try {
        replay(form.value, target).forEach { send(it) }
        send(ContactFormEvent.Submit)
        val effect = withTimeoutOrNull(SUBMIT_TIMEOUT_MS) { effects.first() }
        when (effect) {
            ContactFormEffect.Dismissed -> Unit.right()
            ContactFormEffect.NameMissing -> DataError.Local.InvalidRequest.left()
            is ContactFormEffect.Error -> DataError.Local.Other(effect.message).left()
            null -> DataError.Remote.Timeout.left()
        }
    } finally {
        close()
    }

    companion object {

        private const val SUBMIT_TIMEOUT_MS = 60_000L

        /** Events turning [current] into [target]: lists are cleared and rebuilt, scalars overwritten. */
        fun replay(current: ContactForm, target: ContactForm): List<ContactFormEvent> = buildList {
            if (current.firstName != target.firstName) add(ContactFormEvent.UpdateFirstName(target.firstName))
            if (current.lastName != target.lastName) add(ContactFormEvent.UpdateLastName(target.lastName))
            if (current.displayName != target.displayName) add(ContactFormEvent.UpdateDisplayName(target.displayName))

            if (current.emails != target.emails) {
                for (i in current.emails.indices.reversed()) add(ContactFormEvent.DeleteEmail(i))
                target.emails.forEachIndexed { i, email ->
                    add(ContactFormEvent.AddEmail)
                    add(ContactFormEvent.UpdateEmailKind(i, email.kind))
                    add(ContactFormEvent.UpdateEmailValue(i, email.address))
                }
            }
            if (current.phones != target.phones) {
                for (i in current.phones.indices.reversed()) add(ContactFormEvent.DeletePhone(i))
                target.phones.forEachIndexed { i, phone ->
                    add(ContactFormEvent.AddPhone)
                    add(ContactFormEvent.UpdatePhoneKind(i, phone.kind))
                    add(ContactFormEvent.UpdatePhoneValue(i, phone.number))
                }
            }
            if (current.addresses != target.addresses) {
                for (i in current.addresses.indices.reversed()) add(ContactFormEvent.DeleteAddress(i))
                target.addresses.forEachIndexed { i, address ->
                    add(ContactFormEvent.AddAddress)
                    add(ContactFormEvent.UpdateAddressKind(i, address.kind))
                    add(ContactFormEvent.UpdateAddressStreet(i, address.street))
                    add(ContactFormEvent.UpdateAddressPostalCode(i, address.postalCode))
                    add(ContactFormEvent.UpdateAddressCity(i, address.city))
                    add(ContactFormEvent.UpdateAddressRegion(i, address.region))
                    add(ContactFormEvent.UpdateAddressCountry(i, address.country))
                }
            }
            if (current.notes != target.notes) {
                for (i in current.notes.indices.reversed()) add(ContactFormEvent.DeleteNote(i))
                target.notes.forEachIndexed { i, note ->
                    add(ContactFormEvent.AddNote)
                    add(ContactFormEvent.UpdateNote(i, note))
                }
            }
            if (current.others != target.others) {
                for (i in current.others.indices.reversed()) add(ContactFormEvent.DeleteOther(i))
                target.others.forEachIndexed { i, other ->
                    add(ContactFormEvent.AddOther)
                    add(ContactFormEvent.UpdateOtherKind(i, other.kind))
                    add(ContactFormEvent.UpdateOtherValue(i, other.value))
                }
            }
            addDateAndGenderChanges(current, target)
        }

        private fun MutableList<ContactFormEvent>.addDateAndGenderChanges(current: ContactForm, target: ContactForm) {
            if (current.birthday != target.birthday) {
                add(target.birthday?.let { ContactFormEvent.UpdateBirthday(it) } ?: ContactFormEvent.DeleteBirthday)
            }
            if (current.anniversary != target.anniversary) {
                add(
                    target.anniversary?.let { ContactFormEvent.UpdateAnniversary(it) }
                        ?: ContactFormEvent.DeleteAnniversary
                )
            }
            if (current.gender != target.gender) {
                add(target.gender?.let { ContactFormEvent.UpdateGender(it) } ?: ContactFormEvent.DeleteGender)
            }
        }
    }
}
