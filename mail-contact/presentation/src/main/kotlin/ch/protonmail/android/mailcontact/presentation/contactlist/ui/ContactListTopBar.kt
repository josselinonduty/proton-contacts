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

package ch.protonmail.android.mailcontact.presentation.contactlist.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import ch.protonmail.android.design.compose.theme.ProtonDimens
import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import ch.protonmail.android.design.compose.component.appbar.ProtonMediumTopAppBar
import ch.protonmail.android.design.compose.theme.ProtonTheme
import ch.protonmail.android.mailcontact.presentation.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ContactListTopBar(
    modifier: Modifier = Modifier,
    actions: ContactListTopBar.Actions,
    isAddButtonVisible: Boolean,
    isBusy: Boolean = false
) {
    var menuExpanded by remember { mutableStateOf(false) }
    ProtonMediumTopAppBar(
        modifier = modifier.fillMaxWidth(),
        backgroundColor = ProtonTheme.colors.backgroundSecondary,
        title = {
            Text(
                text = stringResource(id = R.string.contact_list_title),
                style = ProtonTheme.typography.titleLarge,
                color = ProtonTheme.colors.textNorm
            )
        },
        navigationIcon = {},
        actions = {
            if (isBusy) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .padding(horizontal = ProtonDimens.Spacing.Standard)
                        .size(20.dp),
                    strokeWidth = 2.dp
                )
            }
            IconButton(onClick = actions.onSearchClick) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_proton_magnifier),
                    tint = ProtonTheme.colors.iconNorm,
                    contentDescription = stringResource(R.string.search_contacts_description)
                )
            }
            if (isAddButtonVisible) {
                IconButton(onClick = actions.onAddClick) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_proton_user_plus),
                        tint = ProtonTheme.colors.iconNorm,
                        contentDescription = stringResource(R.string.add_contact_content_description)
                    )
                }
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_proton_three_dots_vertical),
                        tint = ProtonTheme.colors.iconNorm,
                        contentDescription = stringResource(R.string.contact_list_more)
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                    // ProtonTheme doesn't populate the Material3 surface colors, so set the container explicitly.
                    containerColor = ProtonTheme.colors.backgroundNorm,
                    shape = ProtonTheme.shapes.large,
                    shadowElevation = 8.dp,
                    tonalElevation = 0.dp
                ) {
                    MenuItem(R.drawable.ic_proton_file_arrow_in, R.string.contact_list_import_vcard) {
                        menuExpanded = false
                        actions.onImportVCard()
                    }
                    MenuItem(R.drawable.ic_proton_mobile, R.string.contact_list_import_device) {
                        menuExpanded = false
                        actions.onImportDeviceContacts()
                    }
                    MenuItem(R.drawable.ic_proton_file_arrow_out, R.string.contact_list_export_all) {
                        menuExpanded = false
                        actions.onExportAll()
                    }
                    MenuItem(R.drawable.ic_proton_users_merge, R.string.contact_list_merge_duplicates) {
                        menuExpanded = false
                        actions.onMergeDuplicates()
                    }
                    MenuItem(R.drawable.ic_proton_cog_wheel, R.string.contact_list_settings) {
                        menuExpanded = false
                        actions.onSettingsClick()
                    }
                }
            }
        }
    )
}

@Composable
private fun MenuItem(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) {
    DropdownMenuItem(
        leadingIcon = {
            Icon(painter = painterResource(icon), contentDescription = null, tint = ProtonTheme.colors.iconNorm)
        },
        text = {
            Text(stringResource(label), style = ProtonTheme.typography.bodyLarge, color = ProtonTheme.colors.textNorm)
        },
        onClick = onClick
    )
}

internal object ContactListTopBar {

    data class Actions(
        val onBackClick: () -> Unit,
        val onAddClick: () -> Unit,
        val onSearchClick: () -> Unit,
        val onSettingsClick: () -> Unit = {},
        val onImportVCard: () -> Unit = {},
        val onImportDeviceContacts: () -> Unit = {},
        val onExportAll: () -> Unit = {},
        val onMergeDuplicates: () -> Unit = {}
    ) {

        companion object {

            val Empty = Actions(
                onBackClick = {},
                onAddClick = {},
                onSearchClick = {}
            )
        }
    }
}

@Composable
@Preview(uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
private fun ContactListTopBarPreview() {
    ContactListTopBar(
        actions = ContactListTopBar.Actions.Empty,
        isAddButtonVisible = true
    )
}

@Composable
@Preview(uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
private fun EmptyContactListTopBarPreview() {
    ContactListTopBar(
        actions = ContactListTopBar.Actions.Empty,
        isAddButtonVisible = false
    )
}
