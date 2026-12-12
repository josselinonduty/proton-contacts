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

package ch.protonmail.android.mailcontact.presentation.contactform

import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

/** Values handed over by another app (e.g. "Add to contacts" from the dialer) for the next new contact. */
data class ContactFormPrefill(
    val firstName: String? = null,
    val lastName: String? = null,
    val displayName: String? = null,
    val phones: List<String> = emptyList(),
    val emails: List<String> = emptyList(),
    val notes: List<String> = emptyList(),
    val organization: String? = null
)

@Singleton
class ContactFormPrefillStore @Inject constructor() {

    private val pending = AtomicReference<ContactFormPrefill?>(null)

    fun set(prefill: ContactFormPrefill) = pending.set(prefill)

    fun consume(): ContactFormPrefill? = pending.getAndSet(null)
}
