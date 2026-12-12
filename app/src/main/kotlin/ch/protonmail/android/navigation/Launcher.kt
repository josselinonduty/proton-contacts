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

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.protonmail.android.MainActivity
import ch.protonmail.android.api.AccountWelcomeProvider
import ch.protonmail.android.design.compose.component.ProtonCenteredProgress
import ch.protonmail.android.navigation.model.LauncherState
import me.proton.core.domain.entity.UserId

@Composable
fun Launcher(
    activityActions: MainActivity.Actions,
    accountWelcomeProvider: AccountWelcomeProvider,
    viewModel: LauncherViewModel = hiltViewModel()
) {
    // Do not set a default initial value because we may miss a state update
    val state by viewModel.state.collectAsStateWithLifecycle()

    val signedInContent: @Composable (() -> Unit) = {
        LauncherRouter(
            activityActions = activityActions,
            launcherActions = Launcher.Actions(
                onSignIn = { viewModel.submit(LauncherViewModel.Action.SignIn(it)) },
                onSwitchToAccount = { viewModel.submit(LauncherViewModel.Action.SwitchToAccount(it)) }
            )
        )
    }

    when (state) {
        LauncherState.AccountNeeded -> accountWelcomeProvider.Welcome(
            onAddAccount = { viewModel.submit(LauncherViewModel.Action.AddAccount) },
            signedInContent = signedInContent
        )
        LauncherState.PrimaryExist -> signedInContent()

        LauncherState.Processing,
        LauncherState.StepNeeded -> ProtonCenteredProgress(Modifier.fillMaxSize())
    }
}

object Launcher {

    data class Actions(
        val onSignIn: (UserId?) -> Unit,
        val onSwitchToAccount: (UserId) -> Unit
    )
}
