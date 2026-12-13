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

import ch.protonmail.android.mailcontact.domain.model.ContactField
import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.domain.usecase.GetContactDetails
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import me.proton.core.domain.entity.UserId
import javax.inject.Inject

/**
 * Finds out which contacts have a phone number. The contact list only carries names and emails, so each
 * contact has to be read in full.
 */
class ContactPhoneScanner @Inject constructor(
    private val getContactDetails: GetContactDetails
) {

    /** Publishes to [hasPhone] batch by batch, starting with the contacts nothing is known about. */
    suspend fun scan(
        userId: UserId,
        contactIds: List<ContactId>,
        hasPhone: MutableStateFlow<Map<ContactId, Boolean>>
    ) = coroutineScope {
        val known = hasPhone.value
        val permits = Semaphore(PARALLELISM)
        contactIds.sortedBy { it in known }.chunked(BATCH_SIZE).forEach { batch ->
            val results = batch.map { id ->
                async { permits.withPermit { id to readHasPhone(userId, id) } }
            }.awaitAll()

            hasPhone.update { current ->
                // A contact that cannot be read stays visible rather than silently disappearing.
                current + results.map { (id, result) -> id to (result ?: current[id] ?: true) }
            }
        }
    }

    private suspend fun readHasPhone(userId: UserId, contactId: ContactId): Boolean? =
        getContactDetails(userId, contactId).getOrNull()?.let { details ->
            details.fields
                .filterIsInstance<ContactField.Telephones>()
                .any { field -> field.list.any { it.number.isNotBlank() } }
        }

    private companion object {

        const val PARALLELISM = 4
        const val BATCH_SIZE = 50
    }
}
