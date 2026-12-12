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

package ch.protonmail.android.mailcontact.domain.model.form

/**
 * Editable, decrypted content of a contact, as held by the SDK contact create/edit widgets.
 * All encryption and signing happen inside the SDK when the form is submitted.
 */
data class ContactForm(
    val submitting: Boolean = false,
    val firstName: String = "",
    val lastName: String = "",
    val displayName: String = "",
    val emails: List<ContactFormEmail> = emptyList(),
    val phones: List<ContactFormPhone> = emptyList(),
    val addresses: List<ContactFormAddress> = emptyList(),
    val notes: List<String> = emptyList(),
    val birthday: ContactFormDate? = null,
    val anniversary: ContactFormDate? = null,
    val gender: String? = null,
    val others: List<ContactFormOther> = emptyList()
)

data class ContactFormEmail(val kind: EmailKind, val address: String)
data class ContactFormPhone(val kind: PhoneKind, val number: String)
data class ContactFormAddress(
    val kind: AddressKind,
    val street: String = "",
    val postalCode: String = "",
    val city: String = "",
    val region: String = "",
    val country: String = ""
) {

    val isBlank: Boolean
        get() = listOf(street, postalCode, city, region, country).all { it.isBlank() }
}

data class ContactFormOther(val kind: OtherKind, val value: String)

/** The best label for a contact: its display name, then its full name, then an email or a phone number. */
val ContactForm.bestName: String
    get() = displayName.ifBlank { listOf(firstName, lastName).joinToString(" ").trim() }
        .ifBlank { emails.firstOrNull { it.address.isNotBlank() }?.address.orEmpty() }
        .ifBlank { phones.firstOrNull { it.number.isNotBlank() }?.number.orEmpty() }

/** A possibly partial date (e.g. a birthday without a year). */
data class ContactFormDate(val year: Int?, val month: Int?, val day: Int?)

enum class EmailKind { Email, Home, Work, Other }
enum class PhoneKind { Phone, Mobile, Home, Work, Main, Fax, Pager, Other }
enum class AddressKind { Address, Home, Work, Other }
enum class OtherKind { Organization, Title, Role, Url, Language, TimeZone, Member, Photo, Logo }

sealed interface ContactFormEvent {
    data class UpdateFirstName(val value: String) : ContactFormEvent
    data class UpdateLastName(val value: String) : ContactFormEvent
    data class UpdateDisplayName(val value: String) : ContactFormEvent

    data object AddEmail : ContactFormEvent
    data class UpdateEmailKind(val index: Int, val kind: EmailKind) : ContactFormEvent
    data class UpdateEmailValue(val index: Int, val value: String) : ContactFormEvent
    data class DeleteEmail(val index: Int) : ContactFormEvent

    data object AddPhone : ContactFormEvent
    data class UpdatePhoneKind(val index: Int, val kind: PhoneKind) : ContactFormEvent
    data class UpdatePhoneValue(val index: Int, val value: String) : ContactFormEvent
    data class DeletePhone(val index: Int) : ContactFormEvent

    data object AddAddress : ContactFormEvent
    data class UpdateAddressKind(val index: Int, val kind: AddressKind) : ContactFormEvent
    data class UpdateAddressStreet(val index: Int, val value: String) : ContactFormEvent
    data class UpdateAddressPostalCode(val index: Int, val value: String) : ContactFormEvent
    data class UpdateAddressCity(val index: Int, val value: String) : ContactFormEvent
    data class UpdateAddressRegion(val index: Int, val value: String) : ContactFormEvent
    data class UpdateAddressCountry(val index: Int, val value: String) : ContactFormEvent
    data class DeleteAddress(val index: Int) : ContactFormEvent

    data object AddNote : ContactFormEvent
    data class UpdateNote(val index: Int, val value: String) : ContactFormEvent
    data class DeleteNote(val index: Int) : ContactFormEvent

    data class UpdateBirthday(val date: ContactFormDate) : ContactFormEvent
    data object DeleteBirthday : ContactFormEvent
    data class UpdateAnniversary(val date: ContactFormDate) : ContactFormEvent
    data object DeleteAnniversary : ContactFormEvent
    data class UpdateGender(val value: String) : ContactFormEvent
    data object DeleteGender : ContactFormEvent

    data object AddOther : ContactFormEvent
    data class UpdateOtherKind(val index: Int, val kind: OtherKind) : ContactFormEvent
    data class UpdateOtherValue(val index: Int, val value: String) : ContactFormEvent
    data class DeleteOther(val index: Int) : ContactFormEvent

    data object Submit : ContactFormEvent
    data object Cancel : ContactFormEvent
}

sealed interface ContactFormEffect {

    /** The contact was saved (or the form was cancelled) and the editor is done. */
    data object Dismissed : ContactFormEffect
    data class Error(val message: String) : ContactFormEffect
    data object NameMissing : ContactFormEffect
}
