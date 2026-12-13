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

package ch.protonmail.android.mailcontact.presentation.contactlist

import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.domain.model.ContactListFilters
import ch.protonmail.android.mailcontact.domain.model.ContactMetadata
import ch.protonmail.android.mailcontact.domain.model.GroupedContacts

/**
 * Keeps the entries matching [filters], dropping the sections left empty.
 *
 * @param hasPhone what is known about phone numbers so far: contacts not checked yet are left out while the
 * phone filter is on.
 */
internal fun List<GroupedContacts>.filteredBy(
    filters: ContactListFilters,
    hasPhone: Map<ContactId, Boolean>
): List<GroupedContacts> = mapNotNull { group ->
    val matching = group.contacts.filter { it.matches(filters, hasPhone) }
    if (matching.isEmpty()) null else group.copy(contacts = matching)
}

private fun ContactMetadata.matches(filters: ContactListFilters, hasPhone: Map<ContactId, Boolean>) = when (this) {
    is ContactMetadata.Contact ->
        (!filters.requirePhone || hasPhone[id] == true) &&
            (!filters.requireEmail || emails.any { it.email.isNotBlank() })

    // A group has no phone number of its own.
    is ContactMetadata.ContactGroup -> !filters.requirePhone && (!filters.requireEmail || members.isNotEmpty())
}

internal fun List<GroupedContacts>.contactIds(): List<ContactId> =
    flatMap { group -> group.contacts.filterIsInstance<ContactMetadata.Contact>().map { it.id } }
