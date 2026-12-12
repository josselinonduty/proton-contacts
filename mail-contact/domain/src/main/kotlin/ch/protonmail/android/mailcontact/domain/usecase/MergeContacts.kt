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

package ch.protonmail.android.mailcontact.domain.usecase

import arrow.core.Either
import arrow.core.left
import arrow.core.raise.either
import ch.protonmail.android.mailcommon.domain.model.DataError
import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.domain.model.ContactMetadata
import ch.protonmail.android.mailcontact.domain.model.form.ContactForm
import ch.protonmail.android.mailcontact.domain.repository.ContactEditorRepository
import ch.protonmail.android.mailcontact.domain.repository.ContactRepository
import me.proton.core.domain.entity.UserId
import java.text.Normalizer
import javax.inject.Inject

/** Finds and merges duplicate contacts, like the web client's "Merge contacts". */
class MergeContacts @Inject constructor(
    private val contactRepository: ContactRepository,
    private val contactEditorRepository: ContactEditorRepository,
    private val saveContactForm: SaveContactForm
) {

    /**
     * Groups contacts sharing the same normalised name or the same email address.
     * The first contact of each group is the one kept.
     */
    fun findDuplicates(contacts: List<ContactMetadata.Contact>): List<List<ContactMetadata.Contact>> {
        val parent = IntArray(contacts.size) { it }
        fun find(i: Int): Int {
            var x = i
            while (parent[x] != x) {
                parent[x] = parent[parent[x]]
                x = parent[x]
            }
            return x
        }

        fun union(a: Int, b: Int) {
            parent[find(a)] = find(b)
        }

        val byKey = mutableMapOf<String, Int>()
        contacts.forEachIndexed { index, contact ->
            val keys = buildList {
                normaliseName(contact.name)?.let { add("n:$it") }
                contact.emails.forEach { email ->
                    email.email.trim().lowercase().takeIf { it.isNotEmpty() }?.let { add("e:$it") }
                }
            }
            keys.forEach { key ->
                val other = byKey.putIfAbsent(key, index)
                if (other != null) union(index, other)
            }
        }
        return contacts.indices.groupBy { find(it) }.values
            .filter { it.size > 1 }
            .map { group -> group.map { contacts[it] } }
    }

    /** Merges [contactIds] into the first one, then deletes the others. */
    suspend operator fun invoke(userId: UserId, contactIds: List<ContactId>): Either<DataError, Unit> = either {
        if (contactIds.size < 2) return DataError.Local.InvalidRequest.left()
        val forms = contactIds.map { id -> contactEditorRepository.getContactForm(userId, id).bind() }
        val merged = forms.drop(1).fold(forms.first()) { acc, form -> mergeForms(acc, form) }
        saveContactForm.update(userId, contactIds.first(), merged).bind()
        contactIds.drop(1).forEach { id -> contactRepository.deleteContact(userId, id).bind() }
    }

    companion object {

        fun normaliseName(name: String): String? = Normalizer.normalize(name, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
            .lowercase()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString(" ")
            .takeIf { it.isNotEmpty() }

        private fun String.phoneKey() = filter { it.isDigit() || it == '+' }

        fun mergeForms(base: ContactForm, other: ContactForm): ContactForm = base.copy(
            firstName = base.firstName.ifBlank { other.firstName },
            lastName = base.lastName.ifBlank { other.lastName },
            displayName = base.displayName.ifBlank { other.displayName },
            emails = (base.emails + other.emails).distinctBy { it.address.trim().lowercase() },
            phones = (base.phones + other.phones).distinctBy { it.number.phoneKey() },
            addresses = (base.addresses + other.addresses).filterNot { it.isBlank }.distinct(),
            notes = (base.notes + other.notes).filter { it.isNotBlank() }.distinct(),
            birthday = base.birthday ?: other.birthday,
            anniversary = base.anniversary ?: other.anniversary,
            gender = base.gender ?: other.gender,
            others = (base.others + other.others).distinctBy { it.kind to it.value.trim().lowercase() }
        )
    }
}
