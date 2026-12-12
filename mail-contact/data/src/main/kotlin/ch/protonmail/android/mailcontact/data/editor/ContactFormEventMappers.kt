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
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormEvent
import uniffi.mail_uniffi.FfiContactCreateEvent
import uniffi.mail_uniffi.FfiContactCreateViewState
import uniffi.mail_uniffi.FfiContactEditEvent
import uniffi.mail_uniffi.FfiContactEditViewState

internal fun ContactFormEvent.toFfiContactCreateEvent(): FfiContactCreateEvent = when (val event = this) {
    is ContactFormEvent.UpdateFirstName -> FfiContactCreateEvent.UpdateFirstName(event.value)
    is ContactFormEvent.UpdateLastName -> FfiContactCreateEvent.UpdateLastName(event.value)
    is ContactFormEvent.UpdateDisplayName -> FfiContactCreateEvent.UpdateDisplayName(event.value)
    ContactFormEvent.AddEmail -> FfiContactCreateEvent.AddEmail
    is ContactFormEvent.UpdateEmailKind ->
        FfiContactCreateEvent.UpdateEmailKind(event.index.toULong(), event.kind.toFfi())
    is ContactFormEvent.UpdateEmailValue -> FfiContactCreateEvent.UpdateEmailValue(event.index.toULong(), event.value)
    is ContactFormEvent.DeleteEmail -> FfiContactCreateEvent.DeleteEmail(event.index.toULong())
    ContactFormEvent.AddPhone -> FfiContactCreateEvent.AddPhone
    is ContactFormEvent.UpdatePhoneKind ->
        FfiContactCreateEvent.UpdatePhoneKind(event.index.toULong(), event.kind.toFfi())
    is ContactFormEvent.UpdatePhoneValue -> FfiContactCreateEvent.UpdatePhoneValue(event.index.toULong(), event.value)
    is ContactFormEvent.DeletePhone -> FfiContactCreateEvent.DeletePhone(event.index.toULong())
    ContactFormEvent.AddAddress -> FfiContactCreateEvent.AddAddress
    is ContactFormEvent.UpdateAddressKind ->
        FfiContactCreateEvent.UpdateAddressKind(event.index.toULong(), event.kind.toFfi())
    is ContactFormEvent.UpdateAddressStreet ->
        FfiContactCreateEvent.UpdateAddressStreet(event.index.toULong(), event.value)
    is ContactFormEvent.UpdateAddressPostalCode ->
        FfiContactCreateEvent.UpdateAddressPostal(event.index.toULong(), event.value)
    is ContactFormEvent.UpdateAddressCity -> FfiContactCreateEvent.UpdateAddressCity(event.index.toULong(), event.value)
    is ContactFormEvent.UpdateAddressRegion ->
        FfiContactCreateEvent.UpdateAddressRegion(event.index.toULong(), event.value)
    is ContactFormEvent.UpdateAddressCountry ->
        FfiContactCreateEvent.UpdateAddressCountry(event.index.toULong(), event.value)
    is ContactFormEvent.DeleteAddress -> FfiContactCreateEvent.DeleteAddress(event.index.toULong())
    ContactFormEvent.AddNote -> FfiContactCreateEvent.AddNote
    is ContactFormEvent.UpdateNote -> FfiContactCreateEvent.UpdateNoteValue(event.index.toULong(), event.value)
    is ContactFormEvent.DeleteNote -> FfiContactCreateEvent.DeleteNote(event.index.toULong())
    is ContactFormEvent.UpdateBirthday -> FfiContactCreateEvent.UpdateBirthday(event.date.toFfi())
    ContactFormEvent.DeleteBirthday -> FfiContactCreateEvent.DeleteBirthday
    is ContactFormEvent.UpdateAnniversary -> FfiContactCreateEvent.UpdateAnniversary(event.date.toFfi())
    ContactFormEvent.DeleteAnniversary -> FfiContactCreateEvent.DeleteAnniversary
    is ContactFormEvent.UpdateGender -> FfiContactCreateEvent.UpdateGender(event.value)
    ContactFormEvent.DeleteGender -> FfiContactCreateEvent.DeleteGender
    ContactFormEvent.AddOther -> FfiContactCreateEvent.AddOther
    is ContactFormEvent.UpdateOtherKind ->
        FfiContactCreateEvent.UpdateOtherKind(event.index.toULong(), event.kind.toFfi())
    is ContactFormEvent.UpdateOtherValue -> FfiContactCreateEvent.UpdateOtherValue(event.index.toULong(), event.value)
    is ContactFormEvent.DeleteOther -> FfiContactCreateEvent.DeleteOther(event.index.toULong())
    ContactFormEvent.Submit -> FfiContactCreateEvent.Submit
    ContactFormEvent.Cancel -> FfiContactCreateEvent.Cancel
}

internal fun ContactFormEvent.toFfiContactEditEvent(): FfiContactEditEvent = when (val event = this) {
    is ContactFormEvent.UpdateFirstName -> FfiContactEditEvent.UpdateFirstName(event.value)
    is ContactFormEvent.UpdateLastName -> FfiContactEditEvent.UpdateLastName(event.value)
    is ContactFormEvent.UpdateDisplayName -> FfiContactEditEvent.UpdateDisplayName(event.value)
    ContactFormEvent.AddEmail -> FfiContactEditEvent.AddEmail
    is ContactFormEvent.UpdateEmailKind ->
        FfiContactEditEvent.UpdateEmailKind(event.index.toULong(), event.kind.toFfi())
    is ContactFormEvent.UpdateEmailValue -> FfiContactEditEvent.UpdateEmailValue(event.index.toULong(), event.value)
    is ContactFormEvent.DeleteEmail -> FfiContactEditEvent.DeleteEmail(event.index.toULong())
    ContactFormEvent.AddPhone -> FfiContactEditEvent.AddPhone
    is ContactFormEvent.UpdatePhoneKind ->
        FfiContactEditEvent.UpdatePhoneKind(event.index.toULong(), event.kind.toFfi())
    is ContactFormEvent.UpdatePhoneValue -> FfiContactEditEvent.UpdatePhoneValue(event.index.toULong(), event.value)
    is ContactFormEvent.DeletePhone -> FfiContactEditEvent.DeletePhone(event.index.toULong())
    ContactFormEvent.AddAddress -> FfiContactEditEvent.AddAddress
    is ContactFormEvent.UpdateAddressKind ->
        FfiContactEditEvent.UpdateAddressKind(event.index.toULong(), event.kind.toFfi())
    is ContactFormEvent.UpdateAddressStreet ->
        FfiContactEditEvent.UpdateAddressStreet(event.index.toULong(), event.value)
    is ContactFormEvent.UpdateAddressPostalCode ->
        FfiContactEditEvent.UpdateAddressPostal(event.index.toULong(), event.value)
    is ContactFormEvent.UpdateAddressCity -> FfiContactEditEvent.UpdateAddressCity(event.index.toULong(), event.value)
    is ContactFormEvent.UpdateAddressRegion ->
        FfiContactEditEvent.UpdateAddressRegion(event.index.toULong(), event.value)
    is ContactFormEvent.UpdateAddressCountry ->
        FfiContactEditEvent.UpdateAddressCountry(event.index.toULong(), event.value)
    is ContactFormEvent.DeleteAddress -> FfiContactEditEvent.DeleteAddress(event.index.toULong())
    ContactFormEvent.AddNote -> FfiContactEditEvent.AddNote
    is ContactFormEvent.UpdateNote -> FfiContactEditEvent.UpdateNoteValue(event.index.toULong(), event.value)
    is ContactFormEvent.DeleteNote -> FfiContactEditEvent.DeleteNote(event.index.toULong())
    is ContactFormEvent.UpdateBirthday -> FfiContactEditEvent.UpdateBirthday(event.date.toFfi())
    ContactFormEvent.DeleteBirthday -> FfiContactEditEvent.DeleteBirthday
    is ContactFormEvent.UpdateAnniversary -> FfiContactEditEvent.UpdateAnniversary(event.date.toFfi())
    ContactFormEvent.DeleteAnniversary -> FfiContactEditEvent.DeleteAnniversary
    is ContactFormEvent.UpdateGender -> FfiContactEditEvent.UpdateGender(event.value)
    ContactFormEvent.DeleteGender -> FfiContactEditEvent.DeleteGender
    ContactFormEvent.AddOther -> FfiContactEditEvent.AddOther
    is ContactFormEvent.UpdateOtherKind ->
        FfiContactEditEvent.UpdateOtherKind(event.index.toULong(), event.kind.toFfi())
    is ContactFormEvent.UpdateOtherValue -> FfiContactEditEvent.UpdateOtherValue(event.index.toULong(), event.value)
    is ContactFormEvent.DeleteOther -> FfiContactEditEvent.DeleteOther(event.index.toULong())
    ContactFormEvent.Submit -> FfiContactEditEvent.Submit
    ContactFormEvent.Cancel -> FfiContactEditEvent.Cancel
}

internal fun FfiContactCreateViewState.toContactForm() = ContactForm(
    submitting = submitting,
    firstName = firstName,
    lastName = lastName,
    displayName = displayName,
    emails = emails.map { it.toForm() },
    phones = phoneNumbers.map { it.toForm() },
    addresses = addresses.map { it.toForm() },
    notes = notes,
    birthday = birthday?.toForm(),
    anniversary = anniversary?.toForm(),
    gender = gender,
    others = others.map { it.toForm() }
)

internal fun FfiContactEditViewState.toContactForm() = ContactForm(
    submitting = submitting,
    firstName = firstName,
    lastName = lastName,
    displayName = displayName,
    emails = emails.map { it.toForm() },
    phones = phoneNumbers.map { it.toForm() },
    addresses = addresses.map { it.toForm() },
    notes = notes,
    birthday = birthday?.toForm(),
    anniversary = anniversary?.toForm(),
    gender = gender,
    others = others.map { it.toForm() }
)
