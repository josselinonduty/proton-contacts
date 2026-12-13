/*
 * Copyright (c) 2022 Proton Technologies AG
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
import ch.protonmail.android.mailcontact.presentation.model.ContactListItemUiModel
import ch.protonmail.android.mailcontact.presentation.model.GroupedContactListItemsUiModel

sealed interface ContactListOperation

internal sealed interface ContactListViewAction : ContactListOperation {
    data object OnOpenContactSearch : ContactListViewAction
    data object OnScreenResumed : ContactListViewAction
    data class OnFiltersChanged(val filters: ContactListFilters) : ContactListViewAction
    data class OnDeleteContactRequested(val contact: ContactListItemUiModel.Contact) : ContactListViewAction
    data class OnDeleteContactConfirmed(val contactId: ContactId) : ContactListViewAction
}

internal sealed interface ContactListEvent : ContactListOperation {
    data class ContactListLoaded(
        val groupedContactsList: List<GroupedContactListItemsUiModel>,
        val filters: ContactListFilters = ContactListFilters(),
        val isCheckingPhones: Boolean = false,
        /** Whether there is any contact at all, filtered out or not. */
        val hasContacts: Boolean = groupedContactsList.isNotEmpty()
    ) : ContactListEvent
    data object ErrorLoadingContactList : ContactListEvent
    data object OpenContactSearch : ContactListEvent
    data class DeleteContactRequested(val contact: ContactListItemUiModel.Contact) : ContactListEvent
    data object DeleteContactConfirmed : ContactListEvent
}
