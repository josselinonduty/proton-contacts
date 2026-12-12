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

package ch.protonmail.android.navigation.route

import ch.protonmail.android.feature.devicecontacts.DeviceContactScreen
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.dialog
import ch.protonmail.android.MainActivity
import ch.protonmail.android.design.compose.navigation.get
import ch.protonmail.android.design.compose.theme.ProtonInvertedTheme
import ch.protonmail.android.feature.account.RemoveAccountDialog
import ch.protonmail.android.feature.account.SignOutAccountDialog
import ch.protonmail.android.feature.devicecontacts.ImportDeviceContactsScreen
import ch.protonmail.android.mailcommon.presentation.extension.navigateBack
import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.presentation.contactdetails.ui.ContactDetailsScreen
import ch.protonmail.android.mailcontact.presentation.contactform.ContactFormScreen
import ch.protonmail.android.mailcontact.presentation.contactgroupdetails.ContactGroupDetailsScreen
import ch.protonmail.android.mailcontact.presentation.contactlist.ui.ContactListScreen
import ch.protonmail.android.mailcontact.presentation.contactsearch.ContactSearchScreen
import ch.protonmail.android.mailcontact.presentation.share.VCardFiles
import ch.protonmail.android.mailcontact.presentation.tools.MergeContactsScreen
import ch.protonmail.android.mailsettings.presentation.appsettings.AppSettingsScreen
import ch.protonmail.android.mailsettings.presentation.settings.MainSettingsScreen
import ch.protonmail.android.navigation.model.Destination
import ch.protonmail.android.navigation.transitions.RouteTransitionSpec
import ch.protonmail.android.navigation.transitions.composableWithTransitions
import me.proton.core.domain.entity.UserId
import me.proton.core.util.kotlin.takeIfNotBlank

internal fun NavGraphBuilder.addSignOutAccountDialog(navController: NavHostController) {
    dialog(route = Destination.Dialog.SignOut.route) {
        SignOutAccountDialog(
            userId = it.get<String>(SignOutAccountDialog.USER_ID_KEY)?.takeIfNotBlank()?.let(::UserId),
            actions = SignOutAccountDialog.Actions(
                onSignedOut = { navController.navigateBack() },
                onRemoved = { navController.navigateBack() },
                onCancelled = { navController.navigateBack() }
            )
        )
    }
}

internal fun NavGraphBuilder.addRemoveAccountDialog(navController: NavHostController) {
    dialog(route = Destination.Dialog.RemoveAccount.route) {
        RemoveAccountDialog(
            userId = it.get<String>(RemoveAccountDialog.USER_ID_KEY)?.takeIfNotBlank()?.let(::UserId),
            onRemoved = { navController.navigateBack() },
            onCancelled = { navController.navigateBack() }
        )
    }
}

internal fun NavGraphBuilder.addSettings(navController: NavHostController, activityActions: MainActivity.Actions) {
    composableWithTransitions(
        route = Destination.Screen.Settings.route,
        transitions = RouteTransitionSpec.Settings
    ) {
        ProtonInvertedTheme {
            MainSettingsScreen(
                actions = MainSettingsScreen.Actions(
                    onAccountClick = { navController.navigate(Destination.Screen.AccountSettings.route) },
                    onAppSettingsClick = { navController.navigate(Destination.Screen.AppSettings.route) },
                    onDeviceContactsClick = { navController.navigate(Destination.Screen.ImportDeviceContacts.route) },
                    onPrivacyAndSecuritySettingsClicked = {
                        navController.navigate(Destination.Screen.PrivacyAndSecuritySettings.route)
                    },
                    onSecurityKeysClicked = activityActions.openSecurityKeys,
                    onPasswordManagementClicked = activityActions.openPasswordManagement,
                    onAccountStorageClicked = activityActions.openSubscription,
                    onBackClick = { navController.navigateBack() }
                )
            )
        }
    }
}

internal fun NavGraphBuilder.addAppSettings(navController: NavHostController) {
    composableWithTransitions(
        route = Destination.Screen.AppSettings.route,
        transitions = RouteTransitionSpec.SettingsSubScreen
    ) {
        ProtonInvertedTheme {
            AppSettingsScreen(
                actions = AppSettingsScreen.Actions(
                    onThemeClick = { navController.navigate(Destination.Screen.ThemeSettings.route) },
                    onAutoLockClick = { navController.navigate(Destination.Screen.AutoLockSettings.route) },
                    onAppLanguageClick = { navController.navigate(Destination.Screen.LanguageSettings.route) },
                    onAppIconSettingsClick = { navController.navigate(Destination.Screen.AppIconSettings.route) },
                    onViewApplicationLogsClick = { navController.navigate(Destination.Screen.ApplicationLogs.route) },
                    onBackClick = { navController.navigateBack() }
                )
            )
        }
    }
}

internal fun NavGraphBuilder.addContacts(navController: NavHostController, showErrorSnackbar: (message: String) -> Unit) {
    composableWithTransitions(
        route = Destination.Screen.Contacts.route,
        transitions = RouteTransitionSpec.Contacts
    ) {
        ContactListScreen(
            listActions = ContactListScreen.Actions.Empty.copy(
                onNavigateToNewContactForm = { navController.navigate(Destination.Screen.ContactForm.create()) },
                onNavigateToContactSearch = { navController.navigate(Destination.Screen.ContactSearch.route) },
                onContactSelected = { contactId -> navController.navigate(Destination.Screen.ContactDetails(contactId)) },
                onContactGroupSelected = { contactGroupId ->
                    navController.navigate(Destination.Screen.ContactGroupDetails(contactGroupId))
                },
                onBackClick = {},
                exitWithErrorMessage = { message -> showErrorSnackbar(message) },
                onNavigateToSettings = { navController.navigate(Destination.Screen.Settings.route) },
                onNavigateToMergeContacts = { navController.navigate(Destination.Screen.MergeContacts.route) },
                onNavigateToImportDeviceContacts = {
                    navController.navigate(Destination.Screen.ImportDeviceContacts.route)
                }
            )
        )
    }
}

internal fun NavGraphBuilder.addContactDetails(
    navController: NavHostController,
    onShowErrorSnackbar: (String) -> Unit,
    onShowNormalSnackbar: (String) -> Unit
) {
    composableWithTransitions(
        route = Destination.Screen.ContactDetails.route,
        transitions = RouteTransitionSpec.ContactDetails
    ) {
        ContactDetailsScreen(
            actions = ContactDetailsScreen.Actions(
                onBack = { navController.navigateBack() },
                onShowErrorSnackbar = onShowErrorSnackbar,
                onShowNormalSnackbar = onShowNormalSnackbar,
                onEdit = { contactId -> navController.navigate(Destination.Screen.ContactForm.edit(contactId)) }
            )
        )
    }
}

internal fun NavGraphBuilder.addContactForm(navController: NavHostController) {
    composableWithTransitions(
        route = Destination.Screen.ContactForm.route,
        transitions = RouteTransitionSpec.ContactDetails
    ) {
        ContactFormScreen(onClose = { navController.navigateBack() })
    }
}

internal fun NavGraphBuilder.addMergeContacts(navController: NavHostController) {
    composableWithTransitions(route = Destination.Screen.MergeContacts.route) {
        MergeContactsScreen(onBack = { navController.navigateBack() })
    }
}

internal fun NavGraphBuilder.addImportDeviceContacts(navController: NavHostController) {
    composableWithTransitions(route = Destination.Screen.ImportDeviceContacts.route) {
        ImportDeviceContactsScreen(onBack = { navController.navigateBack() })
    }
}

internal fun NavGraphBuilder.addDeviceContact(navController: NavHostController) {
    composableWithTransitions(route = Destination.Screen.DeviceContact.route) {
        DeviceContactScreen(
            onBack = { navController.navigateBack() },
            onSavedToProton = {
                navController.navigate(Destination.Screen.Contacts.route) {
                    popUpTo(Destination.Screen.Contacts.route) { inclusive = true }
                }
            }
        )
    }
}

internal fun NavGraphBuilder.addContactSearch(navController: NavHostController) {
    val actions = ContactSearchScreen.Actions(
        onContactSelected = { contactId -> navController.navigate(Destination.Screen.ContactDetails(contactId)) },
        onContactGroupSelected = { contactGroupId ->
            navController.navigate(Destination.Screen.ContactGroupDetails(contactGroupId))
        },
        onClose = { navController.navigateBack() }
    )
    composableWithTransitions(
        route = Destination.Screen.ContactSearch.route,
        transitions = RouteTransitionSpec.ContactSearch
    ) {
        ContactSearchScreen(actions)
    }
}

internal fun NavGraphBuilder.addContactGroupDetails(
    navController: NavHostController,
    onShowErrorSnackbar: (String) -> Unit,
    onOpenContact: (ContactId) -> Unit,
    showFeatureMissingSnackbar: () -> Unit
) {
    composableWithTransitions(route = Destination.Screen.ContactGroupDetails.route) { entry ->
        val context = androidx.compose.ui.platform.LocalContext.current
        ContactGroupDetailsScreen(
            actions = ContactGroupDetailsScreen.Actions(
                onBack = { navController.navigateBack() },
                onShowErrorSnackbar = onShowErrorSnackbar,
                onSendGroupMessage = { _, members ->
                    VCardFiles.startSafely(
                        context,
                        android.content.Intent(
                            android.content.Intent.ACTION_SENDTO,
                            android.net.Uri.parse("mailto:" + members.joinToString(",") { android.net.Uri.encode(it, "@+") })
                        )
                    )
                },
                onOpenContact = onOpenContact,
                showFeatureMissingSnackbar = showFeatureMissingSnackbar
            )
        )
    }
}
