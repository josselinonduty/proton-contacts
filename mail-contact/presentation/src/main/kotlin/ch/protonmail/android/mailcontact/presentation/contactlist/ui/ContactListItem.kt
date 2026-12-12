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

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ch.protonmail.android.design.compose.theme.ProtonDimens
import ch.protonmail.android.design.compose.theme.ProtonTheme
import ch.protonmail.android.design.compose.theme.bodyLargeNorm
import ch.protonmail.android.design.compose.theme.bodyMediumWeak
import ch.protonmail.android.mailcommon.presentation.compose.Avatar
import ch.protonmail.android.mailcommon.presentation.compose.MailDimens
import ch.protonmail.android.mailcommon.presentation.model.string
import ch.protonmail.android.mailcontact.presentation.model.ContactListItemUiModel
import ch.protonmail.android.mailcontact.presentation.previewdata.ContactListPreviewData
import ch.protonmail.android.mailcontact.presentation.utils.ContactFeatureFlags.ContactDetails

@Composable
fun ContactListItemCard(
    contact: ContactListItemUiModel,
    isFirstInGroup: Boolean,
    isLastInGroup: Boolean,
    showDivider: Boolean,
    isSwipable: Boolean,
    actions: ContactListScreen.Actions
) {
    // Define the shape based on position in group
    val shape = when {
        isFirstInGroup && isLastInGroup -> ProtonTheme.shapes.large
        isFirstInGroup -> ProtonTheme.shapes.large.copy(
            bottomStart = CornerSize(0.dp),
            bottomEnd = CornerSize(0.dp)
        )

        isLastInGroup -> ProtonTheme.shapes.large.copy(
            topStart = CornerSize(0.dp),
            topEnd = CornerSize(0.dp)
        )

        else -> RectangleShape
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = shape,
        elevation = CardDefaults.cardElevation(),
        colors = CardDefaults.cardColors().copy(
            containerColor = ProtonTheme.colors.backgroundNorm
        )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            when (contact) {
                is ContactListItemUiModel.ContactGroup -> Box(
                    modifier = Modifier.padding(ProtonDimens.Spacing.Standard)
                ) {
                    ContactListGroupItem(
                        contactGroup = contact,
                        actions = actions
                    )
                }

                is ContactListItemUiModel.Contact -> {
                    // The swipe container wraps the whole row (padding included) so the delete
                    // background fills it instead of only the inset content.
                    if (isSwipable) {
                        SwipeableContactListItem(
                            contact = contact,
                            actions = actions
                        )
                    } else {
                        Box(modifier = Modifier.padding(ProtonDimens.Spacing.Standard)) {
                            ContactListItem(
                                contact = contact,
                                actions = actions
                            )
                        }
                    }
                }
            }

            if (showDivider) {
                HorizontalDivider(
                    modifier = Modifier.fillMaxWidth(),
                    thickness = ProtonDimens.BorderSize.Default,
                    color = ProtonTheme.colors.separatorNorm
                )
            }
        }
    }
}

@Composable
internal fun ContactListItem(
    modifier: Modifier = Modifier,
    contact: ContactListItemUiModel.Contact,
    actions: ContactListScreen.Actions
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                role = Role.Button,
                enabled = ContactDetails.value,
                onClick = {
                    actions.onContactSelected(contact.id)
                }
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(
            avatarUiModel = contact.avatar,
            outerContainerSize = MailDimens.AvatarSize,
            onClick = { }
        )
        Column(
            modifier = Modifier.padding(
                start = ProtonDimens.ListItemTextStartPadding,
                end = ProtonDimens.Spacing.Large
            )
        ) {
            Text(
                text = contact.name,
                style = ProtonTheme.typography.bodyLargeNorm,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val subtext = contact.emailSubtext.string()
            // Contacts without an email (most phone-only contacts) get a single-line row, and so do contacts
            // whose name is their email address.
            if (subtext.isNotBlank() && subtext != contact.name) {
                Spacer(modifier = Modifier.height(ProtonDimens.Spacing.Tiny))
                Text(
                    text = subtext,
                    style = ProtonTheme.typography.bodyMediumWeak,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun ContactListItemPreview() {
    ContactListItem(
        contact = ContactListPreviewData.contactSampleData,
        actions = ContactListScreen.Actions.Empty
    )
}
