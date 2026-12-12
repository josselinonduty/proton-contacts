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

import ch.protonmail.android.mailcontact.domain.model.form.AddressKind
import ch.protonmail.android.mailcontact.domain.model.form.ContactForm
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormAddress
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormDate
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormEmail
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormOther
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormPhone
import ch.protonmail.android.mailcontact.domain.model.form.EmailKind
import ch.protonmail.android.mailcontact.domain.model.form.OtherKind
import ch.protonmail.android.mailcontact.domain.model.form.PhoneKind
import uniffi.mail_uniffi.FfiAddress
import uniffi.mail_uniffi.FfiAddressKind
import uniffi.mail_uniffi.FfiDateTimeValue
import uniffi.mail_uniffi.FfiDecodedContactDetails
import uniffi.mail_uniffi.FfiEmail
import uniffi.mail_uniffi.FfiOtherInformation
import uniffi.mail_uniffi.FfiOtherInformationKind
import uniffi.mail_uniffi.FfiPhone
import uniffi.mail_uniffi.FfiPhoneKind
import uniffi.mail_uniffi.FfiPrimary

internal fun FfiEmail.toForm() = ContactFormEmail(primary.toForm(), address)
internal fun FfiPhone.toForm() = ContactFormPhone(kind.toForm(), phone)
internal fun FfiAddress.toForm() = ContactFormAddress(kind.toForm(), street, postal, city, region, country)
internal fun FfiOtherInformation.toForm() = ContactFormOther(kind.toForm(), value)
internal fun FfiDateTimeValue.toForm() = ContactFormDate(year?.toInt(), month?.toInt(), day?.toInt())

internal fun ContactFormDate.toFfi() = FfiDateTimeValue(
    year = year?.toUShort(),
    month = month?.toUByte(),
    day = day?.toUByte(),
    hour = null,
    minute = null,
    second = null,
    zone = null
)

internal fun FfiPrimary.toForm() = when (this) {
    FfiPrimary.EMAIL -> EmailKind.Email
    FfiPrimary.HOME -> EmailKind.Home
    FfiPrimary.WORK -> EmailKind.Work
    FfiPrimary.OTHER -> EmailKind.Other
}

internal fun EmailKind.toFfi() = when (this) {
    EmailKind.Email -> FfiPrimary.EMAIL
    EmailKind.Home -> FfiPrimary.HOME
    EmailKind.Work -> FfiPrimary.WORK
    EmailKind.Other -> FfiPrimary.OTHER
}

internal fun FfiPhoneKind.toForm() = when (this) {
    FfiPhoneKind.PHONE -> PhoneKind.Phone
    FfiPhoneKind.HOME -> PhoneKind.Home
    FfiPhoneKind.WORK -> PhoneKind.Work
    FfiPhoneKind.OTHER -> PhoneKind.Other
    FfiPhoneKind.MOBILE -> PhoneKind.Mobile
    FfiPhoneKind.MAIN -> PhoneKind.Main
    FfiPhoneKind.FAX -> PhoneKind.Fax
    FfiPhoneKind.PAGER -> PhoneKind.Pager
}

internal fun PhoneKind.toFfi() = when (this) {
    PhoneKind.Phone -> FfiPhoneKind.PHONE
    PhoneKind.Home -> FfiPhoneKind.HOME
    PhoneKind.Work -> FfiPhoneKind.WORK
    PhoneKind.Other -> FfiPhoneKind.OTHER
    PhoneKind.Mobile -> FfiPhoneKind.MOBILE
    PhoneKind.Main -> FfiPhoneKind.MAIN
    PhoneKind.Fax -> FfiPhoneKind.FAX
    PhoneKind.Pager -> FfiPhoneKind.PAGER
}

internal fun FfiAddressKind.toForm() = when (this) {
    FfiAddressKind.ADDRESS -> AddressKind.Address
    FfiAddressKind.HOME -> AddressKind.Home
    FfiAddressKind.WORK -> AddressKind.Work
    FfiAddressKind.OTHER -> AddressKind.Other
}

internal fun AddressKind.toFfi() = when (this) {
    AddressKind.Address -> FfiAddressKind.ADDRESS
    AddressKind.Home -> FfiAddressKind.HOME
    AddressKind.Work -> FfiAddressKind.WORK
    AddressKind.Other -> FfiAddressKind.OTHER
}

internal fun FfiOtherInformationKind.toForm() = when (this) {
    FfiOtherInformationKind.PHOTO -> OtherKind.Photo
    FfiOtherInformationKind.ORGANIZATION -> OtherKind.Organization
    FfiOtherInformationKind.TITLE -> OtherKind.Title
    FfiOtherInformationKind.ROLE -> OtherKind.Role
    FfiOtherInformationKind.MEMBER -> OtherKind.Member
    FfiOtherInformationKind.URL -> OtherKind.Url
    FfiOtherInformationKind.LANGUAGE -> OtherKind.Language
    FfiOtherInformationKind.TIMEZONE -> OtherKind.TimeZone
    FfiOtherInformationKind.LOGO -> OtherKind.Logo
}

internal fun OtherKind.toFfi() = when (this) {
    OtherKind.Photo -> FfiOtherInformationKind.PHOTO
    OtherKind.Organization -> FfiOtherInformationKind.ORGANIZATION
    OtherKind.Title -> FfiOtherInformationKind.TITLE
    OtherKind.Role -> FfiOtherInformationKind.ROLE
    OtherKind.Member -> FfiOtherInformationKind.MEMBER
    OtherKind.Url -> FfiOtherInformationKind.URL
    OtherKind.Language -> FfiOtherInformationKind.LANGUAGE
    OtherKind.TimeZone -> FfiOtherInformationKind.TIMEZONE
    OtherKind.Logo -> FfiOtherInformationKind.LOGO
}

internal fun FfiDecodedContactDetails.toContactForm() = ContactForm(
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
