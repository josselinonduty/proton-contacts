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

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.ContactsContract.Intents.Insert
import android.provider.ContactsContract.RawContacts
import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.presentation.contactform.ContactFormPrefill
import ch.protonmail.android.mailcontact.presentation.contactform.ContactFormPrefillStore
import ch.protonmail.android.mailcontact.presentation.tools.PendingVCardImport
import ch.protonmail.android.navigation.model.Destination
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

import javax.inject.Inject

/**
 * Maps the standard contacts intents sent by the dialer, messaging apps and others to in-app routes:
 * - ACTION_INSERT / ACTION_INSERT_OR_EDIT ("Add to contacts") open a prefilled new contact form,
 * - ACTION_VIEW / ACTION_EDIT on a device contact synced from Proton open it here.
 */
class ContactIntentResolver @Inject constructor(
    @ApplicationContext private val context: Context,
    private val accounts: DeviceContactsAccounts,
    private val prefillStore: ContactFormPrefillStore
) {

    suspend fun resolve(intent: Intent): String? = when (intent.action) {
        Intent.ACTION_INSERT, Intent.ACTION_INSERT_OR_EDIT -> {
            prefillStore.set(intent.toPrefill())
            Destination.Screen.ContactForm.create()
        }

        Intent.ACTION_VIEW, ContactsContract.QuickContact.ACTION_QUICK_CONTACT -> {
            val data = intent.data
            when {
                data == null -> null
                intent.isVCard() -> {
                    PendingVCardImport.offer(data)
                    Destination.Screen.Contacts.route
                }
                // The list itself, not one contact: it must not be resolved to its first entry.
                intent.isContactList() -> Destination.Screen.Contacts.route
                data.isContactsUri() -> openContact(data, edit = false)
                else -> null
            }
        }

        Intent.ACTION_EDIT -> intent.data?.takeIf { it.isContactsUri() }?.let { openContact(it, edit = true) }

        else -> null
    }

    /**
     * Proton contacts open in the Proton screens; contacts of other accounts (Google, SIM, …) open in a read-only
     * screen that can copy them to Proton, so the app can stand in for the system contacts app.
     */
    private suspend fun openContact(uri: Uri, edit: Boolean): String? {
        protonIdOf(uri)?.let { protonId ->
            val contactId = ContactId(protonId)
            return if (edit) Destination.Screen.ContactForm.edit(contactId)
            else Destination.Screen.ContactDetails(contactId)
        }
        return aggregateIdOf(uri)?.let { Destination.Screen.DeviceContact(it) }
    }

    @Suppress("DEPRECATION") // Old apps still send the pre-ContactsContract "person" type.
    private fun Intent.isContactList() =
        type == ContactsContract.Contacts.CONTENT_TYPE || type == android.provider.Contacts.People.CONTENT_TYPE ||
            data?.takeIf { it.isContactsUri() }?.lastPathSegment in setOf("contacts", "people")

    private fun Intent.isVCard(): Boolean {
        val uri = data ?: return false
        val mime = (type ?: runCatching { context.contentResolver.getType(uri) }.getOrNull()).orEmpty().lowercase()
        return mime == "text/x-vcard" || mime == "text/vcard" || mime == "text/directory" ||
            uri.lastPathSegment?.lowercase()?.endsWith(".vcf") == true
    }

    /** The aggregated contact id (ContactsContract.Contacts._ID) behind any contacts URI. */
    private suspend fun aggregateIdOf(uri: Uri): Long? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            when (uri.pathSegments.firstOrNull()) {
                "raw_contacts" -> resolver.query(
                    RawContacts.CONTENT_URI, arrayOf(RawContacts.CONTACT_ID),
                    "${RawContacts._ID} = ?", arrayOf(ContentUris.parseId(uri).toString()), null
                )?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }

                "data" -> resolver.query(uri, arrayOf(ContactsContract.Data.CONTACT_ID), null, null, null)
                    ?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }

                else -> {
                    val lookup = ContactsContract.Contacts.lookupContact(resolver, uri) ?: uri
                    resolver.query(lookup, arrayOf(ContactsContract.Contacts._ID), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
                }
            }
        }.onFailure { Timber.w(it, "Could not resolve device contact") }.getOrNull()
    }

    private fun Intent.toPrefill(): ContactFormPrefill {
        val name = getStringExtra(Insert.NAME)?.trim().orEmpty()
        val parts = name.split(Regex("\\s+")).filter { it.isNotEmpty() }
        return ContactFormPrefill(
            firstName = parts.dropLast(1).joinToString(" ").ifEmpty { parts.firstOrNull() },
            lastName = if (parts.size > 1) parts.last() else null,
            displayName = name.ifEmpty { null },
            phones = listOf(Insert.PHONE, Insert.SECONDARY_PHONE, Insert.TERTIARY_PHONE)
                .mapNotNull { key -> getStringExtra(key)?.takeIf { it.isNotBlank() } },
            emails = listOf(Insert.EMAIL, Insert.SECONDARY_EMAIL, Insert.TERTIARY_EMAIL)
                .mapNotNull { key -> getStringExtra(key)?.takeIf { it.isNotBlank() } },
            notes = listOfNotNull(getStringExtra(Insert.NOTES)?.takeIf { it.isNotBlank() }),
            organization = getStringExtra(Insert.COMPANY)?.takeIf { it.isNotBlank() }
        )
    }

    private fun Uri.isContactsUri() = authority == ContactsContract.AUTHORITY || authority == "contacts"

    /** Finds the Proton contact id behind any contacts URI (contact, lookup, raw contact or data row). */
    private suspend fun protonIdOf(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val segments = uri.pathSegments
            val selection: Pair<String, Array<String>>? = when {
                segments.firstOrNull() == "raw_contacts" ->
                    "${RawContacts._ID} = ?" to arrayOf(ContentUris.parseId(uri).toString())

                segments.firstOrNull() == "data" -> {
                    resolver.query(uri, arrayOf(ContactsContract.Data.RAW_CONTACT_ID), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
                        ?.let { "${RawContacts._ID} = ?" to arrayOf(it.toString()) }
                }

                else -> {
                    val lookup = ContactsContract.Contacts.lookupContact(resolver, uri) ?: uri
                    resolver.query(lookup, arrayOf(ContactsContract.Contacts._ID), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
                        ?.let { "${RawContacts.CONTACT_ID} = ?" to arrayOf(it.toString()) }
                }
            }
            selection ?: return@runCatching null
            resolver.query(
                RawContacts.CONTENT_URI,
                arrayOf(RawContacts.SOURCE_ID),
                "${selection.first} AND ${RawContacts.ACCOUNT_TYPE} = ? AND ${RawContacts.SOURCE_ID} IS NOT NULL",
                selection.second + accounts.accountType,
                null
            )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.onFailure { Timber.w(it, "Could not resolve contact intent") }.getOrNull()
    }
}
