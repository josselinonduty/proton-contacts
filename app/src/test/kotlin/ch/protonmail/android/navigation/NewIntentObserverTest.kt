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

package ch.protonmail.android.navigation

import android.content.Intent
import android.provider.ContactsContract
import app.cash.turbine.test
import ch.protonmail.android.navigation.share.NewIntentObserver
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

import kotlin.test.assertEquals

class NewIntentObserverTest {

    private lateinit var newIntentObserver: NewIntentObserver

    @Before
    fun setUp() {
        newIntentObserver = NewIntentObserver()
    }

    @Test
    fun `should emit intent for action insert`() = runTest {
        assertEmits(Intent.ACTION_INSERT)
    }

    @Test
    fun `should emit intent for action insert or edit`() = runTest {
        assertEmits(Intent.ACTION_INSERT_OR_EDIT)
    }

    @Test
    fun `should emit intent for action edit`() = runTest {
        assertEmits(Intent.ACTION_EDIT)
    }

    @Test
    fun `should emit intent for action quick contact`() = runTest {
        assertEmits(ContactsContract.QuickContact.ACTION_QUICK_CONTACT)
    }

    @Test
    fun `should emit intent for action view`() = runTest {
        assertEmits(Intent.ACTION_VIEW)
    }

    @Test
    fun `should ignore intents not related to contacts`() = runTest {
        // Given
        val intent = mockk<Intent>(relaxed = true) {
            every { action } returns Intent.ACTION_SEND
        }

        // When
        newIntentObserver.onNewIntent(intent)

        // Then
        newIntentObserver().test {
            expectNoEvents()
        }
    }

    private suspend fun assertEmits(action: String) {
        // Given
        val intent = mockk<Intent>(relaxed = true) {
            every { this@mockk.action } returns action
        }

        // When
        newIntentObserver.onNewIntent(intent)

        // Then
        newIntentObserver().test {
            assertEquals(intent, awaitItem())
        }
    }
}
