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

import ch.protonmail.android.api.AccountApiProvider
import ch.protonmail.android.mailcommon.domain.sample.UserIdSample
import ch.protonmail.android.mailfeatureflags.domain.model.FeatureFlag
import ch.protonmail.android.mailsession.domain.model.Account
import ch.protonmail.android.mailsession.domain.model.AccountState
import ch.protonmail.android.mailsession.domain.repository.UserSessionRepository
import ch.protonmail.android.mailsession.domain.usecase.RefreshFeatureFlags
import ch.protonmail.android.navigation.model.LauncherState
import ch.protonmail.android.test.utils.rule.MainDispatcherRule
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import me.proton.android.core.payment.presentation.PaymentOrchestrator
import me.proton.core.domain.entity.UserId
import org.junit.Rule

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

@ExperimentalCoroutinesApi
class LauncherViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val accountApiProvider = mockk<AccountApiProvider>(relaxUnitFun = true)
    private val paymentOrchestrator = mockk<PaymentOrchestrator>(relaxUnitFun = true)
    private val userSessionRepository = mockk<UserSessionRepository> {
        coEvery { getReadyUserIds() } returns setOf(UserIdSample.Primary)
    }
    private val refreshFeatureFlags = mockk<RefreshFeatureFlags> {
        coEvery { this@mockk(any()) } just runs
    }
    private val isUpsellEnabled = mockk<FeatureFlag<Boolean>> {
        coEvery { this@mockk.get() } returns true
    }

    private val readyAccount = Account(
        userId = UserIdSample.Primary,
        name = "User",
        state = AccountState.Ready,
        primaryAddress = "address"
    )

    private val addedAccount = Account(
        userId = UserId("added"),
        name = "Added",
        state = AccountState.Ready,
        primaryAddress = "added-address"
    )

    private fun viewModel() = LauncherViewModel(
        accountApiProvider,
        paymentOrchestrator,
        userSessionRepository,
        refreshFeatureFlags,
        isUpsellEnabled
    )

    @AfterTest
    fun teardown() {
        clearAllMocks()
    }

    @Test
    fun `state should be AccountNeeded when there is no account`() = runTest(mainDispatcherRule.testDispatcher) {
        every { userSessionRepository.observeAccounts() } returns flowOf(emptyList())
        val viewModel = viewModel()

        advanceUntilIdle()

        assertEquals(LauncherState.AccountNeeded, viewModel.state.value)
    }

    @Test
    fun `state should be StepNeeded when a two password step is needed`() = runTest(mainDispatcherRule.testDispatcher) {
        every { userSessionRepository.observeAccounts() } returns flowOf(
            listOf(readyAccount.copy(state = AccountState.TwoPasswordNeeded))
        )
        val viewModel = viewModel()

        advanceUntilIdle()

        assertEquals(LauncherState.StepNeeded, viewModel.state.value)
    }

    @Test
    fun `state should be PrimaryExist when an account is ready`() = runTest(mainDispatcherRule.testDispatcher) {
        every { userSessionRepository.observeAccounts() } returns flowOf(listOf(readyAccount))
        val viewModel = viewModel()

        advanceUntilIdle()

        assertEquals(LauncherState.PrimaryExist, viewModel.state.value)
    }

    @Test
    fun `feature flags should refresh for an account that just became ready`() =
        runTest(mainDispatcherRule.testDispatcher) {
            coEvery { userSessionRepository.getReadyUserIds() } returns emptySet()
            every { userSessionRepository.observeAccounts() } returns flowOf(emptyList(), listOf(readyAccount))
            val viewModel = viewModel()

            advanceUntilIdle()

            assertEquals(LauncherState.PrimaryExist, viewModel.state.value)
            coVerify(exactly = 1) { refreshFeatureFlags(UserIdSample.Primary) }
        }

    @Test
    fun `feature flags should not refresh on a cold start with a ready account`() =
        runTest(mainDispatcherRule.testDispatcher) {
            every { userSessionRepository.observeAccounts() } returns flowOf(listOf(readyAccount))
            val viewModel = viewModel()

            advanceUntilIdle()

            assertEquals(LauncherState.PrimaryExist, viewModel.state.value)
            coVerify(exactly = 0) { refreshFeatureFlags(any()) }
        }

    @Test
    fun `feature flags should refresh for an account added while another one is ready`() =
        runTest(mainDispatcherRule.testDispatcher) {
            every { userSessionRepository.observeAccounts() } returns flowOf(
                listOf(readyAccount),
                listOf(readyAccount, addedAccount)
            )
            val viewModel = viewModel()

            advanceUntilIdle()

            assertEquals(LauncherState.PrimaryExist, viewModel.state.value)
            coVerify(exactly = 1) { refreshFeatureFlags(addedAccount.userId) }
        }

    @Test
    fun `sign in should start the sign in flow with the account address`() =
        runTest(mainDispatcherRule.testDispatcher) {
            every { userSessionRepository.observeAccounts() } returns flowOf(listOf(readyAccount))
            coEvery { userSessionRepository.getAccount(UserIdSample.Primary) } returns readyAccount
            val viewModel = viewModel()

            viewModel.submit(LauncherViewModel.Action.SignIn(UserIdSample.Primary))
            advanceUntilIdle()

            verify { accountApiProvider.startSignIn("address") }
        }

    @Test
    fun `security keys should open the security keys settings`() = runTest(mainDispatcherRule.testDispatcher) {
        every { userSessionRepository.observeAccounts() } returns flowOf(listOf(readyAccount))
        val viewModel = viewModel()

        viewModel.submit(LauncherViewModel.Action.OpenSecurityKeys)
        advanceUntilIdle()

        verify { accountApiProvider.startSecurityKeys() }
    }

    @Test
    fun `subscription should start the subscription workflow`() = runTest(mainDispatcherRule.testDispatcher) {
        every { userSessionRepository.observeAccounts() } returns flowOf(listOf(readyAccount))
        val viewModel = viewModel()

        viewModel.submit(LauncherViewModel.Action.OpenSubscription)
        advanceUntilIdle()

        verify { paymentOrchestrator.startSubscriptionWorkflow(true) }
    }
}
