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

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.LocalContext
import ch.protonmail.android.feature.devicecontacts.DeviceContactsSyncCoordinator
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import ch.protonmail.android.MainActivity
import ch.protonmail.android.R
import ch.protonmail.android.design.compose.component.ProtonSnackbarHostState
import ch.protonmail.android.design.compose.component.ProtonSnackbarType
import ch.protonmail.android.mailsession.data.mapper.toUserId
import ch.protonmail.android.mailcommon.presentation.extension.navigateBack
import ch.protonmail.android.navigation.model.Destination.Dialog
import ch.protonmail.android.navigation.model.Destination.Screen
import ch.protonmail.android.navigation.route.addAppIconSettings
import ch.protonmail.android.navigation.route.addAppSettings
import ch.protonmail.android.navigation.route.addAutoLockIntervalSettings
import ch.protonmail.android.navigation.route.addAutoLockPinScreen
import ch.protonmail.android.navigation.route.addAutoLockSettings
import ch.protonmail.android.navigation.route.addBugReporting
import ch.protonmail.android.navigation.route.addContactDetails
import ch.protonmail.android.navigation.route.addContactForm
import ch.protonmail.android.navigation.route.addContactGroupDetails
import ch.protonmail.android.navigation.route.addContactSearch
import ch.protonmail.android.navigation.route.addContacts
import ch.protonmail.android.navigation.route.addExportLogsSettings
import ch.protonmail.android.navigation.route.addFeatureFlagsOverrides
import ch.protonmail.android.navigation.route.addImportDeviceContacts
import ch.protonmail.android.navigation.route.addDeviceContact
import ch.protonmail.android.navigation.route.addLanguageSettings
import ch.protonmail.android.navigation.route.addMergeContacts
import ch.protonmail.android.navigation.route.addPinDialog
import ch.protonmail.android.navigation.route.addPrivacySettings
import ch.protonmail.android.navigation.route.addRemoveAccountDialog
import ch.protonmail.android.navigation.route.addSettings
import ch.protonmail.android.navigation.route.addSignOutAccountDialog
import ch.protonmail.android.navigation.route.addThemeSettings
import ch.protonmail.android.navigation.route.addWebAccountSettings
import ch.protonmail.android.navigation.route.addWebPrivacyAndSecuritySettings
import ch.protonmail.android.navigation.transitions.RouteTransitions
import ch.protonmail.android.uicomponents.snackbar.DismissableSnackbarHost
import io.sentry.compose.withSentryObservableEffect
import kotlinx.coroutines.launch
import me.proton.android.core.accountmanager.presentation.manager.addAccountsManager
import me.proton.android.core.accountmanager.presentation.switcher.v1.AccountSwitchEvent

@Composable
fun Home(
    activityActions: MainActivity.Actions,
    launcherActions: Launcher.Actions,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val navController = rememberNavController().withSentryObservableEffect()
    val snackbarHost = remember { ProtonSnackbarHostState(defaultType = ProtonSnackbarType.NORM) }
    val scope = rememberCoroutineScope()

    val featureMissingSnackbarMessage = stringResource(id = R.string.feature_coming_soon)

    fun showErrorSnackbar(text: String) = scope.launch {
        snackbarHost.showSnackbar(message = text, type = ProtonSnackbarType.ERROR)
    }

    fun showNormalSnackbar(text: String) = scope.launch {
        snackbarHost.showSnackbar(message = text, type = ProtonSnackbarType.NORM)
    }

    LaunchedEffect(Unit) {
        viewModel.navigation.collect { route ->
            navController.navigate(route) {
                launchSingleTop = true
                // Going "home" (e.g. to confirm a vCard import) returns to the existing list instead of stacking one.
                if (route == Screen.Contacts.route) popUpTo(Screen.Contacts.route) { inclusive = true }
            }
        }
    }

    // Device sync is always on: ask for contacts access once, when the address book is first shown.
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.onContactsPermissionResult(it.values.all { granted -> granted })
    }
    LaunchedEffect(Unit) {
        if (!DeviceContactsSyncCoordinator.hasContactsPermission(context)) {
            permissionLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS))
        }
    }

    val eventHandler: (AccountSwitchEvent) -> Unit = {
        when (it) {
            is AccountSwitchEvent.OnAccountSelected -> {
                launcherActions.onSwitchToAccount(it.userId.toUserId())
                navController.popBackStack(Screen.Contacts.route, inclusive = false)
            }

            is AccountSwitchEvent.OnAddAccount -> launcherActions.onSignIn(null)
            is AccountSwitchEvent.OnManageAccount -> navController.navigate(Screen.AccountSettings.route)
            is AccountSwitchEvent.OnManageAccounts -> navController.navigate(Screen.AccountsManager.route)
            is AccountSwitchEvent.OnRemoveAccount -> navController.navigate(Dialog.RemoveAccount(it.userId.toUserId()))
            is AccountSwitchEvent.OnSignIn -> launcherActions.onSignIn(it.userId.toUserId())
            is AccountSwitchEvent.OnSignOut -> navController.navigate(Dialog.SignOut(it.userId.toUserId()))
            is AccountSwitchEvent.OnSetPrimaryAccountAvatar -> showErrorSnackbar(featureMissingSnackbarMessage)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0)
        ) { contentPadding ->
            NavHost(
                navController = navController,
                startDestination = Screen.Contacts.route,
                enterTransition = { RouteTransitions.defaultEnterTransition() },
                exitTransition = { RouteTransitions.defaultExitTransition() },
                popEnterTransition = { RouteTransitions.defaultPopEnterTransition() },
                popExitTransition = { RouteTransitions.defaultPopExitTransition() },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(contentPadding)
            ) {
                // contacts
                addContacts(navController, showErrorSnackbar = { showErrorSnackbar(it) })
                addContactDetails(
                    navController,
                    onShowErrorSnackbar = { showErrorSnackbar(it) },
                    onShowNormalSnackbar = { showNormalSnackbar(it) }
                )
                addContactForm(navController)
                addContactSearch(navController)
                addContactGroupDetails(
                    navController,
                    onShowErrorSnackbar = { showErrorSnackbar(it) },
                    onOpenContact = { navController.navigate(Screen.ContactDetails(it)) },
                    showFeatureMissingSnackbar = { showNormalSnackbar(featureMissingSnackbarMessage) }
                )
                addMergeContacts(navController)
                addImportDeviceContacts(navController)
                addDeviceContact(navController)

                // accounts
                addAccountsManager(
                    navController,
                    route = Screen.AccountsManager.route,
                    onCloseClicked = { navController.navigateBack() },
                    onEvent = eventHandler
                )
                addSignOutAccountDialog(navController)
                addRemoveAccountDialog(navController)

                // settings
                addSettings(navController, activityActions)
                addAppSettings(navController)
                addWebAccountSettings(navController)
                addWebPrivacyAndSecuritySettings(navController)
                addLanguageSettings(navController)
                addPrivacySettings(navController)
                addAutoLockSettings(navController)
                addAutoLockPinScreen(
                    onClose = { navController.navigateBack() },
                    onShowSuccessSnackbar = { showNormalSnackbar(it) }
                )
                addAppIconSettings(navController, onLearnMoreClick = activityActions.openInActivityInNewTask)
                addPinDialog(navController)
                addThemeSettings(navController)
                addAutoLockIntervalSettings(navController)
                addExportLogsSettings(navController)
                addFeatureFlagsOverrides(navController)
                addBugReporting(navController, onShowNormalSnackbar = { showNormalSnackbar(it) })
            }
        }

        DismissableSnackbarHost(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)),
            protonSnackbarHostState = snackbarHost
        )
    }
}
