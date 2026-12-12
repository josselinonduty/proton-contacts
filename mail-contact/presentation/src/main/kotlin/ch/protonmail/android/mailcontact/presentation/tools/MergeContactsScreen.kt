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

package ch.protonmail.android.mailcontact.presentation.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.protonmail.android.design.compose.component.ProtonCenteredProgress
import ch.protonmail.android.design.compose.component.appbar.ProtonTopAppBar
import ch.protonmail.android.design.compose.theme.ProtonDimens
import ch.protonmail.android.design.compose.theme.ProtonTheme
import ch.protonmail.android.mailcontact.presentation.R

@Composable
fun MergeContactsScreen(onBack: () -> Unit, viewModel: ContactToolsViewModel = hiltViewModel()) {
    val state by viewModel.mergeState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) { viewModel.scanDuplicates() }
    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            if (effect is ContactToolsEffect.Message) snackbarHostState.showSnackbar(effect.text)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ProtonTopAppBar(
                title = {
                    Text(stringResource(R.string.contact_merge_title), style = ProtonTheme.typography.titleLarge)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.presentation_back),
                            tint = ProtonTheme.colors.iconNorm
                        )
                    }
                },
                actions = {
                    if (state.isMerging) {
                        CircularProgressIndicator(
                            modifier = Modifier
                                .padding(end = ProtonDimens.Spacing.Large)
                                .size(24.dp),
                            strokeWidth = 2.dp
                        )
                    } else if (state.groups.isNotEmpty()) {
                        TextButton(onClick = { viewModel.merge(state.groups) }) {
                            Text(stringResource(R.string.contact_merge_all), color = ProtonTheme.colors.textAccent)
                        }
                    }
                }
            )
        }
    ) { padding ->
        when {
            state.isScanning -> ProtonCenteredProgress(Modifier.padding(padding).fillMaxSize())
            state.groups.isEmpty() -> Box(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.contact_merge_empty),
                    style = ProtonTheme.typography.bodyLarge,
                    color = ProtonTheme.colors.textWeak
                )
            }

            else -> LazyColumn(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(horizontal = ProtonDimens.Spacing.Large),
                verticalArrangement = Arrangement.spacedBy(ProtonDimens.Spacing.Standard)
            ) {
                items(state.groups) { group ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = ProtonTheme.colors.backgroundSecondary)
                    ) {
                        Column(modifier = Modifier.padding(ProtonDimens.Spacing.Large)) {
                            group.forEach { contact ->
                                Text(contact.name, style = ProtonTheme.typography.bodyLarge)
                                contact.emails.firstOrNull()?.let {
                                    Text(
                                        text = it.email,
                                        style = ProtonTheme.typography.bodySmall,
                                        color = ProtonTheme.colors.textWeak
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    modifier = Modifier.weight(1f),
                                    text = stringResource(R.string.contact_merge_group_hint, group.size),
                                    style = ProtonTheme.typography.bodySmall,
                                    color = ProtonTheme.colors.textHint
                                )
                                TextButton(enabled = !state.isMerging, onClick = { viewModel.merge(listOf(group)) }) {
                                    Text(stringResource(R.string.contact_merge_action))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
