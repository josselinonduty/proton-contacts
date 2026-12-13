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

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import arrow.core.Either
import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.domain.model.ContactListFilters
import ch.protonmail.android.mailcontact.domain.model.GetContactError
import ch.protonmail.android.mailcontact.domain.model.GroupedContacts
import ch.protonmail.android.mailcontact.domain.repository.ContactListFiltersRepository
import ch.protonmail.android.mailcontact.domain.usecase.DeleteContact
import ch.protonmail.android.mailcontact.domain.usecase.ObserveGroupedContacts
import ch.protonmail.android.mailcontact.presentation.model.GroupedContactListItemsUiModelMapper
import ch.protonmail.android.mailsession.domain.usecase.ObservePrimaryUserId
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import me.proton.core.domain.entity.UserId
import timber.log.Timber

import javax.inject.Inject

@HiltViewModel
class ContactListViewModel @Inject constructor(
    private val observeGroupedContacts: ObserveGroupedContacts,
    private val deleteContact: DeleteContact,
    private val reducer: ContactListReducer,
    private val groupedContactListItemsUiModelMapper: GroupedContactListItemsUiModelMapper,
    private val filtersRepository: ContactListFiltersRepository,
    private val phoneScanner: ContactPhoneScanner,
    observePrimaryUserId: ObservePrimaryUserId
) : ViewModel() {

    private val hasPhone = MutableStateFlow<Map<ContactId, Boolean>>(emptyMap())
    private val phoneRefresh = MutableStateFlow(0)


    private val primaryUserId = observePrimaryUserId().filterNotNull()

    private val mutableState: MutableStateFlow<ContactListState> = MutableStateFlow(ContactListState.Loading())
    val state: StateFlow<ContactListState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            val userId = primaryUserId()
            val contacts = observeGroupedContacts(userId).shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

            launch { showContacts(contacts) }
            launch { scanPhones(userId, contacts) }
        }
    }

    internal fun submit(action: ContactListViewAction) {
        viewModelScope.launch {
            when (action) {
                ContactListViewAction.OnOpenContactSearch -> emitNewStateFor(ContactListEvent.OpenContactSearch)
                is ContactListViewAction.OnDeleteContactConfirmed -> handleOnDeleteContactConfirmed(action.contactId)
                is ContactListViewAction.OnDeleteContactRequested -> emitNewStateFor(
                    ContactListEvent.DeleteContactRequested(action.contact)
                )

                is ContactListViewAction.OnFiltersChanged -> filtersRepository.save(action.filters)
                // A contact edited meanwhile may have gained or lost its number without the list changing.
                ContactListViewAction.OnScreenResumed -> phoneRefresh.update { it + 1 }
            }
        }
    }

    private suspend fun handleOnDeleteContactConfirmed(contactId: ContactId) {
        deleteContact(primaryUserId(), contactId)

        emitNewStateFor(ContactListEvent.DeleteContactConfirmed)
    }

    private suspend fun showContacts(contacts: Flow<Either<GetContactError, List<GroupedContacts>>>) =
        combine(contacts, filtersRepository.observe(), hasPhone) { contactsEither, newFilters, phones ->
            contactsEither.fold(
                ifRight = { contactList -> loadedEvent(contactList, newFilters, phones) },
                ifLeft = {
                    Timber.e("Error while observing contacts")
                    ContactListEvent.ErrorLoadingContactList
                }
            )
        }.collect { emitNewStateFor(it) }

    private fun loadedEvent(
        contactList: List<GroupedContacts>,
        filters: ContactListFilters,
        phones: Map<ContactId, Boolean>
    ) = ContactListEvent.ContactListLoaded(
        groupedContactsList = contactList.filteredBy(filters, phones)
            .map { groupedContactListItemsUiModelMapper.toUiModel(it) },
        filters = filters,
        isCheckingPhones = filters.requirePhone && contactList.contactIds().any { it !in phones },
        hasContacts = contactList.isNotEmpty()
    )

    /** Reading every contact is costly: only done while the phone filter needs it. */
    private suspend fun scanPhones(userId: UserId, contacts: Flow<Either<GetContactError, List<GroupedContacts>>>) =
        combine(
            contacts.mapNotNull { it.getOrNull()?.contactIds() },
            filtersRepository.observe().map { it.requirePhone }.distinctUntilChanged(),
            phoneRefresh
        ) { contactIds, isNeeded, _ -> if (isNeeded) contactIds else emptyList() }
            .collectLatest { phoneScanner.scan(userId, it, hasPhone) }

    private fun emitNewStateFor(event: ContactListEvent) {
        mutableState.update { reducer.newStateFrom(it, event) }
    }

    private suspend fun primaryUserId() = primaryUserId.first()
}
