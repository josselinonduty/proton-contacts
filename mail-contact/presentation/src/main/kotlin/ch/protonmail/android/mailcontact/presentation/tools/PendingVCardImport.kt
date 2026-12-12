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

package ch.protonmail.android.mailcontact.presentation.tools

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A vCard file opened from another app (file manager, messaging attachment, …), waiting for the user to confirm
 * the import on the contact list.
 */
object PendingVCardImport {

    private val pending = MutableStateFlow<Uri?>(null)
    val uri: StateFlow<Uri?> = pending.asStateFlow()

    fun offer(uri: Uri) {
        pending.value = uri
    }

    fun take(): Uri? = pending.getAndUpdate { null }

    fun dismiss() {
        pending.value = null
    }

    private inline fun <T> MutableStateFlow<T>.getAndUpdate(function: (T) -> T): T {
        while (true) {
            val prev = value
            if (compareAndSet(prev, function(prev))) return prev
        }
    }
}
