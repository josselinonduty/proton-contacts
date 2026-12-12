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

import android.content.ContentProviderOperation
import android.database.Cursor
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Note
import android.provider.ContactsContract.CommonDataKinds.Organization
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredName
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.CommonDataKinds.Website
import android.provider.ContactsContract.Data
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
import ch.protonmail.android.mailcontact.domain.model.form.AddressKind as Kind
import java.security.MessageDigest

/** Converts between Proton contact forms and Android ContactsContract data rows. */
object DeviceContactMapper {

    /** Kinds of [OtherKind] that Android can store; the others only live in Proton. */
    private val deviceOtherKinds = setOf(OtherKind.Organization, OtherKind.Title, OtherKind.Url)

    val projection = arrayOf(
        Data.RAW_CONTACT_ID, Data.MIMETYPE,
        Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA4, Data.DATA5,
        Data.DATA6, Data.DATA7, Data.DATA8, Data.DATA9, Data.DATA10
    )

    fun hash(form: ContactForm): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(form.copy(submitting = false).toString().toByteArray())
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** Insert operations for the data rows of [form], attached to a raw contact. */
    fun dataOperations(form: ContactForm, rawContactId: Long?, backReference: Int?, uri: android.net.Uri) =
        buildList {
            fun row(mime: String, block: ContentProviderOperation.Builder.() -> Unit) {
                val builder = ContentProviderOperation.newInsert(uri).withValue(Data.MIMETYPE, mime)
                if (rawContactId != null) builder.withValue(Data.RAW_CONTACT_ID, rawContactId)
                else builder.withValueBackReference(Data.RAW_CONTACT_ID, backReference ?: 0)
                builder.block()
                add(builder.build())
            }

            row(StructuredName.CONTENT_ITEM_TYPE) {
                withValue(StructuredName.GIVEN_NAME, form.firstName.ifBlank { null })
                withValue(StructuredName.FAMILY_NAME, form.lastName.ifBlank { null })
                withValue(StructuredName.DISPLAY_NAME, form.displayName.ifBlank { null })
            }
            form.phones.filter { it.number.isNotBlank() }.forEachIndexed { index, phone ->
                row(Phone.CONTENT_ITEM_TYPE) {
                    withValue(Phone.NUMBER, phone.number)
                    withValue(Phone.TYPE, phone.kind.toAndroid())
                    if (index == 0) withValue(Data.IS_PRIMARY, 1)
                }
            }
            form.emails.filter { it.address.isNotBlank() }.forEachIndexed { index, email ->
                row(Email.CONTENT_ITEM_TYPE) {
                    withValue(Email.ADDRESS, email.address)
                    withValue(Email.TYPE, email.kind.toAndroid())
                    if (index == 0) withValue(Data.IS_PRIMARY, 1)
                }
            }
            form.addresses.filterNot { it.isBlank }.forEach { address ->
                row(StructuredPostal.CONTENT_ITEM_TYPE) {
                    withValue(StructuredPostal.STREET, address.street.ifBlank { null })
                    withValue(StructuredPostal.POSTCODE, address.postalCode.ifBlank { null })
                    withValue(StructuredPostal.CITY, address.city.ifBlank { null })
                    withValue(StructuredPostal.REGION, address.region.ifBlank { null })
                    withValue(StructuredPostal.COUNTRY, address.country.ifBlank { null })
                    withValue(StructuredPostal.TYPE, address.kind.toAndroid())
                }
            }
            form.notes.filter { it.isNotBlank() }.forEach { note ->
                row(Note.CONTENT_ITEM_TYPE) { withValue(Note.NOTE, note) }
            }
            form.birthday?.let { date ->
                row(Event.CONTENT_ITEM_TYPE) {
                    withValue(Event.START_DATE, date.toAndroid())
                    withValue(Event.TYPE, Event.TYPE_BIRTHDAY)
                }
            }
            form.anniversary?.let { date ->
                row(Event.CONTENT_ITEM_TYPE) {
                    withValue(Event.START_DATE, date.toAndroid())
                    withValue(Event.TYPE, Event.TYPE_ANNIVERSARY)
                }
            }
            val company = form.others.firstOrNull { it.kind == OtherKind.Organization }?.value
            val title = form.others.firstOrNull { it.kind == OtherKind.Title }?.value
            if (!company.isNullOrBlank() || !title.isNullOrBlank()) {
                row(Organization.CONTENT_ITEM_TYPE) {
                    withValue(Organization.COMPANY, company?.ifBlank { null })
                    withValue(Organization.TITLE, title?.ifBlank { null })
                    withValue(Organization.TYPE, Organization.TYPE_WORK)
                }
            }
            form.others.filter { it.kind == OtherKind.Url && it.value.isNotBlank() }.forEach { url ->
                row(Website.CONTENT_ITEM_TYPE) {
                    withValue(Website.URL, url.value)
                    withValue(Website.TYPE, Website.TYPE_HOMEPAGE)
                }
            }
        }

    /** Reads data rows (projection [projection]) grouped by raw contact id. */
    fun readForms(cursor: Cursor): Map<Long, ContactForm> {
        val builders = linkedMapOf<Long, FormBuilder>()
        while (cursor.moveToNext()) {
            val rawId = cursor.getLong(0)
            builders.getOrPut(rawId) { FormBuilder() }.add(cursor)
        }
        return builders.mapValues { it.value.build() }
    }

    /**
     * The device version of a contact, applied over its Proton version: fields Android cannot store
     * (gender, roles, languages, photos...) are kept from [proton].
     */
    fun mergeDeviceEdits(proton: ContactForm, device: ContactForm): ContactForm = proton.copy(
        firstName = device.firstName,
        lastName = device.lastName,
        displayName = device.displayName,
        phones = device.phones,
        emails = device.emails,
        addresses = device.addresses,
        notes = device.notes,
        birthday = device.birthday,
        anniversary = device.anniversary,
        others = proton.others.filter { it.kind !in deviceOtherKinds } + device.others
    )

    private class FormBuilder {
        var form = ContactForm()

        fun add(c: Cursor) {
            fun s(i: Int) = c.getString(i)?.trim().orEmpty()
            fun type() = if (c.isNull(3)) 0 else c.getInt(3)
            form = when (c.getString(1)) {
                StructuredName.CONTENT_ITEM_TYPE -> form.copy(
                    displayName = s(2),
                    firstName = s(3),
                    lastName = s(4)
                )

                Phone.CONTENT_ITEM_TYPE -> form.copy(
                    phones = form.phones + ContactFormPhone(phoneKind(type()), s(2))
                )

                Email.CONTENT_ITEM_TYPE -> form.copy(
                    emails = form.emails + ContactFormEmail(emailKind(type()), s(2))
                )

                StructuredPostal.CONTENT_ITEM_TYPE -> {
                    // DATA4 street, DATA7 city, DATA8 region, DATA9 postcode, DATA10 country
                    val address = ContactFormAddress(
                        kind = addressKind(type()),
                        street = s(5),
                        city = s(8),
                        region = s(9),
                        postalCode = s(10),
                        country = s(11)
                    ).let { if (it.isBlank) it.copy(street = s(2)) else it }
                    form.copy(addresses = form.addresses + address)
                }

                Note.CONTENT_ITEM_TYPE -> s(2).takeIf { it.isNotEmpty() }
                    ?.let { form.copy(notes = form.notes + it) } ?: form

                Event.CONTENT_ITEM_TYPE -> {
                    val date = parseDate(s(2))
                    when (type()) {
                        Event.TYPE_BIRTHDAY -> form.copy(birthday = date ?: form.birthday)
                        Event.TYPE_ANNIVERSARY -> form.copy(anniversary = date ?: form.anniversary)
                        else -> form
                    }
                }

                Organization.CONTENT_ITEM_TYPE -> {
                    // DATA1 company, DATA4 title
                    val others = buildList {
                        s(2).takeIf { it.isNotEmpty() }?.let { add(ContactFormOther(OtherKind.Organization, it)) }
                        s(5).takeIf { it.isNotEmpty() }?.let { add(ContactFormOther(OtherKind.Title, it)) }
                    }
                    form.copy(others = form.others + others)
                }

                Website.CONTENT_ITEM_TYPE -> s(2).takeIf { it.isNotEmpty() }
                    ?.let { form.copy(others = form.others + ContactFormOther(OtherKind.Url, it)) } ?: form

                else -> form
            }
        }

        fun build(): ContactForm = form
    }

    private fun PhoneKind.toAndroid() = when (this) {
        PhoneKind.Phone, PhoneKind.Mobile -> Phone.TYPE_MOBILE
        PhoneKind.Home -> Phone.TYPE_HOME
        PhoneKind.Work -> Phone.TYPE_WORK
        PhoneKind.Main -> Phone.TYPE_MAIN
        PhoneKind.Fax -> Phone.TYPE_FAX_WORK
        PhoneKind.Pager -> Phone.TYPE_PAGER
        PhoneKind.Other -> Phone.TYPE_OTHER
    }

    private fun phoneKind(type: Int) = when (type) {
        Phone.TYPE_MOBILE, Phone.TYPE_WORK_MOBILE -> PhoneKind.Mobile
        Phone.TYPE_HOME -> PhoneKind.Home
        Phone.TYPE_WORK -> PhoneKind.Work
        Phone.TYPE_MAIN, Phone.TYPE_COMPANY_MAIN -> PhoneKind.Main
        Phone.TYPE_FAX_WORK, Phone.TYPE_FAX_HOME, Phone.TYPE_OTHER_FAX -> PhoneKind.Fax
        Phone.TYPE_PAGER, Phone.TYPE_WORK_PAGER -> PhoneKind.Pager
        else -> PhoneKind.Other
    }

    private fun EmailKind.toAndroid() = when (this) {
        EmailKind.Home -> Email.TYPE_HOME
        EmailKind.Work -> Email.TYPE_WORK
        EmailKind.Email, EmailKind.Other -> Email.TYPE_OTHER
    }

    private fun emailKind(type: Int) = when (type) {
        Email.TYPE_HOME -> EmailKind.Home
        Email.TYPE_WORK -> EmailKind.Work
        else -> EmailKind.Email
    }

    private fun AddressKind.toAndroid() = when (this) {
        Kind.Home -> StructuredPostal.TYPE_HOME
        Kind.Work -> StructuredPostal.TYPE_WORK
        Kind.Address, Kind.Other -> StructuredPostal.TYPE_OTHER
    }

    private fun addressKind(type: Int) = when (type) {
        StructuredPostal.TYPE_HOME -> Kind.Home
        StructuredPostal.TYPE_WORK -> Kind.Work
        else -> Kind.Address
    }

    private fun ContactFormDate.toAndroid(): String = when {
        year != null -> "%04d-%02d-%02d".format(year, month ?: 1, day ?: 1)
        else -> "--%02d-%02d".format(month ?: 1, day ?: 1)
    }

    /** Android stores events as yyyy-MM-dd, --MM-dd, or sometimes yyyyMMdd. */
    fun parseDate(value: String): ContactFormDate? {
        Regex("^(\\d{4})-?(\\d{2})-?(\\d{2})").find(value)?.let { m ->
            val (y, mo, d) = m.destructured
            return ContactFormDate(y.toInt(), mo.toInt(), d.toInt())
        }
        Regex("^--(\\d{2})-?(\\d{2})").find(value)?.let { m ->
            val (mo, d) = m.destructured
            return ContactFormDate(null, mo.toInt(), d.toInt())
        }
        return null
    }
}
