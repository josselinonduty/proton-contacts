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
package ch.protonmail.android.feature.devicecontacts

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.protonmail.android.design.compose.component.ProtonCenteredProgress
import ch.protonmail.android.design.compose.component.appbar.ProtonTopAppBar
import ch.protonmail.android.design.compose.theme.ProtonDimens
import ch.protonmail.android.design.compose.theme.ProtonTheme
import ch.protonmail.android.mailcontact.presentation.R as ContactR

@Composable
fun ImportDeviceContactsScreen(onBack: () -> Unit, viewModel: ImportDeviceContactsViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        viewModel.onPermissionResult(it.values.all { granted -> granted })
    }

    LaunchedEffect(state.resultMessage) {
        val (ok, failed) = state.resultMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(
            if (failed == 0) context.getString(ContactR.string.contact_list_import_done, ok)
            else context.getString(ContactR.string.contact_list_import_partial, ok, failed)
        )
        viewModel.consumeResult()
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ProtonTopAppBar(
                title = {
                    Text(stringResource(ContactR.string.device_import_title), style = ProtonTheme.typography.titleLarge)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(ContactR.string.presentation_back),
                            tint = ProtonTheme.colors.iconNorm
                        )
                    }
                },
                actions = {
                    val selectableCount = state.items.count { !it.alreadyInProton }
                    if (selectableCount > 0 && !state.isImporting) {
                        val allSelected = state.selected.size == selectableCount
                        TextButton(onClick = { viewModel.selectAll(!allSelected) }) {
                            Text(
                                stringResource(
                                    if (allSelected) ContactR.string.device_import_deselect_all
                                    else ContactR.string.device_import_select_all
                                ),
                                color = ProtonTheme.colors.textAccent
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (state.items.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(ProtonDimens.Spacing.Large)
                ) {
                    if (state.isImporting) {
                        LinearProgressIndicator(
                            progress = { state.progress.toFloat() / state.selected.size.coerceAtLeast(1) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = ProtonDimens.Spacing.Standard)
                        )
                    }
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = state.selected.isNotEmpty() && !state.isImporting,
                        onClick = viewModel::import
                    ) {
                        Text(stringResource(ContactR.string.device_import_action, state.selected.size))
                    }
                }
            }
        }
    ) { padding ->
        when {
            !state.hasPermission -> Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(ProtonDimens.Spacing.ExtraLarge),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(ContactR.string.device_import_permission),
                    textAlign = TextAlign.Center,
                    style = ProtonTheme.typography.bodyLarge
                )
                Button(
                    modifier = Modifier.padding(top = ProtonDimens.Spacing.Large),
                    onClick = {
                        permissionLauncher.launch(
                            arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)
                        )
                    }
                ) { Text(stringResource(ContactR.string.device_import_grant)) }
            }

            state.isLoading -> ProtonCenteredProgress(Modifier.padding(padding).fillMaxSize())

            state.items.isEmpty() -> Box(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(ProtonDimens.Spacing.ExtraLarge),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(ContactR.string.device_import_empty),
                    textAlign = TextAlign.Center,
                    color = ProtonTheme.colors.textWeak
                )
            }

            else -> LazyColumn(modifier = Modifier.padding(padding).fillMaxSize()) {
                item {
                    Text(
                        modifier = Modifier.padding(ProtonDimens.Spacing.Large),
                        text = stringResource(ContactR.string.device_import_description),
                        style = ProtonTheme.typography.bodyMedium,
                        color = ProtonTheme.colors.textWeak
                    )
                }
                items(state.items, key = { it.key }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !state.isImporting) { viewModel.toggle(item.key) }
                            .padding(horizontal = ProtonDimens.Spacing.Large, vertical = ProtonDimens.Spacing.Small),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = item.key in state.selected,
                            enabled = !state.isImporting,
                            onCheckedChange = { viewModel.toggle(item.key) }
                        )
                        Column(modifier = Modifier.padding(start = ProtonDimens.Spacing.Standard)) {
                            Text(item.name, style = ProtonTheme.typography.bodyLarge)
                            val subtitle = if (item.alreadyInProton) {
                                stringResource(ContactR.string.device_import_already_in_proton)
                            } else {
                                item.subtitle
                            }
                            if (subtitle.isNotBlank()) {
                                Text(
                                    text = subtitle,
                                    style = ProtonTheme.typography.bodySmall,
                                    color = ProtonTheme.colors.textWeak
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
