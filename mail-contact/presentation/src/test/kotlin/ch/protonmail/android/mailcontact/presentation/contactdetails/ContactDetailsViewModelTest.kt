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

package ch.protonmail.android.mailcontact.presentation.contactdetails

import androidx.compose.ui.graphics.Color
import androidx.lifecycle.SavedStateHandle
import app.cash.turbine.test
import arrow.core.left
import arrow.core.right
import ch.protonmail.android.mailcommon.domain.model.AvatarInformation
import ch.protonmail.android.mailcommon.domain.model.DataError
import ch.protonmail.android.mailcommon.presentation.mapper.ColorMapper
import ch.protonmail.android.mailcontact.domain.model.ContactDetailCard
import ch.protonmail.android.mailcontact.domain.model.ExtendedName
import ch.protonmail.android.mailcontact.domain.repository.ContactEditorRepository
import ch.protonmail.android.mailcontact.domain.usecase.DeleteContact
import ch.protonmail.android.mailcontact.domain.usecase.GetContactDetails
import ch.protonmail.android.mailcontact.presentation.R
import ch.protonmail.android.mailcontact.presentation.contactdetails.mapper.ContactDetailsUiModelMapper
import ch.protonmail.android.mailcontact.presentation.contactdetails.model.AvatarUiModel
import ch.protonmail.android.mailcontact.presentation.contactdetails.model.ContactDetailsState
import ch.protonmail.android.mailcontact.presentation.contactdetails.model.ContactDetailsUiModel
import ch.protonmail.android.mailcontact.presentation.contactdetails.model.HeaderUiModel
import ch.protonmail.android.mailcontact.presentation.contactdetails.model.QuickActionType
import ch.protonmail.android.mailcontact.presentation.contactdetails.model.QuickActionUiModel
import ch.protonmail.android.mailcontact.presentation.contactdetails.ui.ContactDetailsScreen
import ch.protonmail.android.mailsession.domain.usecase.ObservePrimaryUserId
import ch.protonmail.android.test.utils.rule.MainDispatcherRule
import ch.protonmail.android.testdata.contact.ContactIdTestData
import ch.protonmail.android.testdata.user.UserIdTestData
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Rule

import kotlin.test.Test
import kotlin.test.assertEquals

class ContactDetailsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val getContactDetails = mockk<GetContactDetails>()
    private val colorMapper = mockk<ColorMapper> {
        every { toColor(any()) } returns Color.Blue.right()
    }
    private val contactDetailsUiModelMapper = ContactDetailsUiModelMapper(colorMapper)
    private val savedStateHandle = mockk<SavedStateHandle>()
    private val observePrimaryUserId = mockk<ObservePrimaryUserId>()
    private val deleteContact = mockk<DeleteContact>()
    private val contactEditorRepository = mockk<ContactEditorRepository>()

    private val viewModel by lazy {
        ContactDetailsViewModel(
            getContactDetails = getContactDetails,
            contactDetailsUiModelMapper = contactDetailsUiModelMapper,
            savedStateHandle = savedStateHandle,
            deleteContact = deleteContact,
            contactEditorRepository = contactEditorRepository,
            observePrimaryUserId = observePrimaryUserId
        )
    }

    @Test
    fun `state should emit mapped data when getting contact details was successful`() = runTest {
        // Given
        val contactId = ContactIdTestData.contactId1
        val contactDetailCard = ContactDetailCard(
            id = contactId,
            remoteId = "id",
            avatarInformation = AvatarInformation(
                initials = "P",
                color = "color"
            ),
            extendedName = ExtendedName(
                last = "Mail",
                first = "Proton"
            ),
            fields = emptyList()
        )
        coEvery { savedStateHandle.get<String>(ContactDetailsScreen.CONTACT_DETAILS_ID_KEY) } returns contactId.id
        coEvery { observePrimaryUserId() } returns flowOf(UserIdTestData.userId)
        coEvery { getContactDetails(UserIdTestData.userId, contactId) } returns contactDetailCard.right()

        // When
        viewModel.state.test {

            // Then
            val expected = ContactDetailsState.Data(
                uiModel = ContactDetailsUiModel(
                    remoteId = "id",
                    avatarUiModel = AvatarUiModel.Initials(
                        value = "P",
                        color = Color.Blue
                    ),
                    headerUiModel = HeaderUiModel(
                        displayName = "Proton Mail",
                        displayEmailAddress = null
                    ),
                    quickActionUiModels = listOf(
                        QuickActionUiModel(
                            quickActionType = QuickActionType.Call,
                            icon = R.drawable.ic_proton_phone,
                            label = R.string.contact_details_quick_action_call,
                            isEnabled = false
                        ),
                        QuickActionUiModel(
                            quickActionType = QuickActionType.Sms,
                            icon = R.drawable.ic_proton_speech_bubble,
                            label = R.string.contact_details_quick_action_sms,
                            isEnabled = false
                        ),
                        QuickActionUiModel(
                            quickActionType = QuickActionType.Message,
                            icon = R.drawable.ic_proton_envelope,
                            label = R.string.contact_details_quick_action_email,
                            isEnabled = false
                        ),
                        QuickActionUiModel(
                            quickActionType = QuickActionType.Share,
                            icon = R.drawable.ic_proton_arrow_up_from_square,
                            label = R.string.contact_details_quick_action_share,
                            isEnabled = true
                        )
                    ),
                    contactDetailsItemGroupUiModels = emptyList()
                )
            )
            assertEquals(expected, awaitItem())
        }
    }

    @Test
    fun `state should emit error when getting contact details was not successful`() = runTest {
        // Given
        val contactId = ContactIdTestData.contactId1
        coEvery { savedStateHandle.get<String>(ContactDetailsScreen.CONTACT_DETAILS_ID_KEY) } returns contactId.id
        coEvery { observePrimaryUserId() } returns flowOf(UserIdTestData.userId)
        coEvery { getContactDetails(UserIdTestData.userId, contactId) } returns DataError.Local.CryptoError.left()

        // When
        viewModel.state.test {

            // Then
            assertEquals(ContactDetailsState.Error, awaitItem())
        }
    }

    @Test
    fun `state should emit error when contact id is null`() = runTest {
        // Given
        coEvery { savedStateHandle.get<String>(ContactDetailsScreen.CONTACT_DETAILS_ID_KEY) } returns null
        coEvery { observePrimaryUserId() } returns flowOf(UserIdTestData.userId)

        // When
        viewModel.state.test {

            // Then
            assertEquals(ContactDetailsState.Error, awaitItem())
        }
    }
}
