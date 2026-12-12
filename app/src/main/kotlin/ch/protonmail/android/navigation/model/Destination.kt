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

package ch.protonmail.android.navigation.model

import ch.protonmail.android.feature.account.SignOutAccountDialog.USER_ID_KEY
import ch.protonmail.android.feature.devicecontacts.DeviceContactScreen.DEVICE_CONTACT_ID_KEY
import ch.protonmail.android.mailbugreport.presentation.model.ApplicationLogsViewItemMode
import ch.protonmail.android.mailbugreport.presentation.ui.ApplicationLogsPeekView.ApplicationLogsViewMode
import ch.protonmail.android.mailcontact.domain.model.ContactGroupId
import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.presentation.contactdetails.ui.ContactDetailsScreen.CONTACT_DETAILS_ID_KEY
import ch.protonmail.android.mailcontact.presentation.contactform.ContactFormScreen
import ch.protonmail.android.mailcontact.presentation.contactform.ContactFormScreen.CONTACT_FORM_ID_KEY
import ch.protonmail.android.mailcontact.presentation.contactgroupdetails.ContactGroupDetailsScreen.CONTACT_GROUP_DETAILS_ID_KEY
import ch.protonmail.android.mailpinlock.presentation.autolock.model.AutoLockInsertionMode
import ch.protonmail.android.mailpinlock.presentation.autolock.model.DialogType
import ch.protonmail.android.mailpinlock.presentation.pin.ui.AutoLockPinScreen.AutoLockPinModeKey
import ch.protonmail.android.mailpinlock.presentation.pin.ui.dialog.AutoLockPinScreenDialogKeys.AutoLockPinDialogModeKey
import me.proton.core.domain.entity.UserId
import me.proton.core.util.kotlin.serialize

sealed class Destination(val route: String) {

    object Screen {

        object Contacts : Destination("contacts")

        object ContactDetails : Destination("contacts/contact/${CONTACT_DETAILS_ID_KEY.wrap()}") {

            operator fun invoke(contactId: ContactId) = route.replace(CONTACT_DETAILS_ID_KEY.wrap(), contactId.id)
        }

        object ContactGroupDetails : Destination("contacts/group/${CONTACT_GROUP_DETAILS_ID_KEY.wrap()}") {

            operator fun invoke(contactGroupId: ContactGroupId) =
                route.replace(CONTACT_GROUP_DETAILS_ID_KEY.wrap(), contactGroupId.id)
        }

        /** Create or edit a contact: the id is [ContactFormScreen.NEW_CONTACT] for a new one. */
        object ContactForm : Destination("contacts/form/${CONTACT_FORM_ID_KEY.wrap()}") {

            fun create() = route.replace(CONTACT_FORM_ID_KEY.wrap(), ContactFormScreen.NEW_CONTACT)
            fun edit(contactId: ContactId) = route.replace(CONTACT_FORM_ID_KEY.wrap(), contactId.id)
        }

        object ContactSearch : Destination("contacts/search")
        object MergeContacts : Destination("contacts/merge")
        object ImportDeviceContacts : Destination("contacts/importDevice")

        /** Read-only view of a contact stored on the device by another account (Google, SIM, …). */
        object DeviceContact : Destination("contacts/device/${DEVICE_CONTACT_ID_KEY.wrap()}") {

            operator fun invoke(deviceContactId: Long) =
                route.replace(DEVICE_CONTACT_ID_KEY.wrap(), deviceContactId.toString())
        }

        object Settings : Destination("settings")
        object AccountsManager : Destination("settings/accountsManager")
        object AccountSettings : Destination("settings/account")
        object AppSettings : Destination("settings/app")
        object PrivacyAndSecuritySettings : Destination("settings/privacyAndSecurity")
        object AutoLockSettings : Destination("settings/autolock")
        object AutoLockInterval : Destination("settings/autolock/interval")
        object AutoLockPinScreen : Destination("settings/autolock/pin/${AutoLockPinModeKey.wrap()}") {

            operator fun invoke(mode: AutoLockInsertionMode) =
                route.replace(AutoLockPinModeKey.wrap(), mode.serialize())
        }

        object AutoLockOverlay : Destination("settings/autolock/landing/overlay")

        object AutoLockPinConfirmDialog :
            Destination("settings/autolock/pindialog/${AutoLockPinDialogModeKey.wrap()}") {

            operator fun invoke(mode: DialogType) = route.replace(AutoLockPinDialogModeKey.wrap(), mode.serialize())
        }

        object PrivacySettings : Destination("settings/account/privacy")
        object LanguageSettings : Destination("settings/appLanguage")
        object AppIconSettings : Destination("settings/appIcon")
        object ThemeSettings : Destination("settings/theme")

        object ApplicationDebug : Destination("settings/appDebug")
        object ApplicationDebugDangerZone : Destination("settings/appDebug/dangerZone")
        object ApplicationDebugDatabaseExport : Destination("settings/appDebug/databaseExport")
        object ApplicationLogs : Destination("settings/applicationLogs")
        object ApplicationLogsView : Destination("settings/applicationLogs/view/${ApplicationLogsViewMode.wrap()}") {

            operator fun invoke(item: ApplicationLogsViewItemMode) =
                route.replace(ApplicationLogsViewMode.wrap(), item.serialize())
        }

        object FeatureFlagsOverrides : Destination("settings/debug/featureFlags")

        object BugReporting : Destination("support/bugreporting")
    }

    object Dialog {
        object SignOut : Destination("signout/${USER_ID_KEY.wrap()}") {

            operator fun invoke(userId: UserId?) = route.replace(USER_ID_KEY.wrap(), userId?.id ?: " ")
        }

        object RemoveAccount : Destination("remove/${USER_ID_KEY.wrap()}") {

            operator fun invoke(userId: UserId?) = route.replace(USER_ID_KEY.wrap(), userId?.id ?: " ")
        }
    }
}

/**
 * Wrap a key in the format required by the Navigation framework: `{key_name}`
 */
private fun String.wrap() = "{$this}"
