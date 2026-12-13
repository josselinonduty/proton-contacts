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

package ch.protonmail.android.mailcontact.presentation.contactlist.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ch.protonmail.android.design.compose.theme.ProtonDimens
import ch.protonmail.android.design.compose.theme.ProtonTheme
import ch.protonmail.android.mailcontact.domain.model.ContactListFilters
import ch.protonmail.android.mailcontact.presentation.R

@Composable
internal fun ContactListFilterBar(
    filters: ContactListFilters,
    isCheckingPhones: Boolean,
    onFiltersChanged: (ContactListFilters) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = ProtonDimens.Spacing.Large),
            horizontalArrangement = Arrangement.spacedBy(ProtonDimens.Spacing.Standard)
        ) {
            Chip(R.string.contact_list_filter_phone, filters.requirePhone) {
                onFiltersChanged(filters.copy(requirePhone = !filters.requirePhone))
            }
            Chip(R.string.contact_list_filter_email, filters.requireEmail) {
                onFiltersChanged(filters.copy(requireEmail = !filters.requireEmail))
            }
        }
        // The height is reserved so that the list does not jump when the check ends.
        Column(modifier = Modifier.fillMaxWidth().height(4.dp)) {
            if (isCheckingPhones) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Chip(
    label: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(stringResource(label), style = ProtonTheme.typography.bodyMedium) },
        // ProtonTheme doesn't populate the Material3 colors, so set them explicitly.
        colors = FilterChipDefaults.filterChipColors(
            labelColor = ProtonTheme.colors.textWeak,
            selectedContainerColor = ProtonTheme.colors.interactionBrandWeakNorm,
            selectedLabelColor = ProtonTheme.colors.textNorm
        )
    )
}

@Composable
internal fun ContactListNoMatch(onShowAll: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(ProtonDimens.Spacing.Large),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = stringResource(R.string.contact_list_filter_no_match),
            style = ProtonTheme.typography.bodyLarge,
            color = ProtonTheme.colors.textWeak,
            textAlign = TextAlign.Center
        )
        TextButton(onClick = onShowAll) {
            Text(stringResource(R.string.contact_list_filter_show_all))
        }
    }
}
