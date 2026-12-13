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

package ch.protonmail.android.mailcontact.data.repository

import androidx.datastore.preferences.core.booleanPreferencesKey
import ch.protonmail.android.mailcommon.data.mapper.safeData
import ch.protonmail.android.mailcommon.data.mapper.safeEdit
import ch.protonmail.android.mailcontact.data.ContactDataStoreProvider
import ch.protonmail.android.mailcontact.domain.model.ContactListFilters
import ch.protonmail.android.mailcontact.domain.repository.ContactListFiltersRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import javax.inject.Inject

class ContactListFiltersRepositoryImpl @Inject constructor(
    private val contactDataStoreProvider: ContactDataStoreProvider
) : ContactListFiltersRepository {

    private val requirePhoneKey = booleanPreferencesKey("contactListFilterRequirePhone")
    private val requireEmailKey = booleanPreferencesKey("contactListFilterRequireEmail")

    override fun observe(): Flow<ContactListFilters> = contactDataStoreProvider.contactDataStore.safeData
        .map { prefsEither ->
            val prefs = prefsEither.getOrNull()
            val default = ContactListFilters()
            ContactListFilters(
                requirePhone = prefs?.get(requirePhoneKey) ?: default.requirePhone,
                requireEmail = prefs?.get(requireEmailKey) ?: default.requireEmail
            )
        }
        .distinctUntilChanged()

    override suspend fun save(filters: ContactListFilters) {
        contactDataStoreProvider.contactDataStore.safeEdit {
            it[requirePhoneKey] = filters.requirePhone
            it[requireEmailKey] = filters.requireEmail
        }
    }
}
