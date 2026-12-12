/*
 * Copyright (c) 2025 Proton Technologies AG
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
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.Contacts
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.protonmail.android.design.compose.component.appbar.ProtonTopAppBar
import ch.protonmail.android.design.compose.theme.ProtonDimens
import ch.protonmail.android.design.compose.theme.ProtonTheme
import ch.protonmail.android.design.compose.theme.bodyLargeNorm
import ch.protonmail.android.design.compose.theme.bodyMediumWeak
import ch.protonmail.android.mailcontact.presentation.R as ContactR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * Answers ACTION_PICK / ACTION_GET_CONTENT for contacts, phone numbers, emails and postal addresses, so other apps
 * (messaging, calendar, …) can pick a contact without holding the contacts permission. It lists every contact the
 * system knows (Proton contacts are synced there) and returns the standard ContactsContract URI of the choice, with a
 * read grant, exactly like the system contacts app does.
 */
class ContactPickerActivity : ComponentActivity() {

    private enum class Mode(val uri: Uri, val dataBased: Boolean) {
        Contact(Contacts.CONTENT_URI, dataBased = false),
        Phone(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, dataBased = true),
        Email(ContactsContract.CommonDataKinds.Email.CONTENT_URI, dataBased = true),
        Postal(StructuredPostal.CONTENT_URI, dataBased = true)
    }

    private data class PickRow(val id: Long, val lookupKey: String?, val name: String, val detail: String)

    private val permissionGranted = mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionGranted.value = it
        if (!it) cancel()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) setRecentsScreenshotEnabled(false)

        val mode = modeOf(intent) ?: run {
            Timber.w("Unsupported pick request: ${intent.action} ${intent.type}")
            cancel()
            return
        }

        permissionGranted.value =
            checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        if (!permissionGranted.value) permissionLauncher.launch(Manifest.permission.READ_CONTACTS)

        setContent {
            ProtonTheme {
                val granted by permissionGranted
                PickerScreen(
                    mode = mode,
                    granted = granted,
                    onPick = { pick(mode, it) },
                    onClose = ::cancel
                )
            }
        }
    }

    @Composable
    private fun PickerScreen(
        mode: Mode,
        granted: Boolean,
        onPick: (PickRow) -> Unit,
        onClose: () -> Unit
    ) {
        var query by remember { mutableStateOf("") }
        var rows by remember { mutableStateOf<List<PickRow>>(emptyList()) }
        LaunchedEffect(granted, query) {
            if (!granted) return@LaunchedEffect
            // Typing cancels the previous effect: wait a little so every keystroke does not query the contacts.
            if (query.isNotEmpty()) delay(QUERY_DEBOUNCE_MS)
            rows = withContext(Dispatchers.IO) { load(mode, query) }
        }
        Scaffold(
            containerColor = ProtonTheme.colors.backgroundNorm,
            topBar = {
                ProtonTopAppBar(
                    title = { Text(stringResource(ContactR.string.contact_picker_title)) },
                    navigationIcon = {
                        IconButton(onClick = onClose) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = stringResource(ContactR.string.contact_form_close),
                                tint = ProtonTheme.colors.iconNorm
                            )
                        }
                    },
                    backgroundColor = ProtonTheme.colors.backgroundNorm
                )
            }
        ) { padding ->
            Column(Modifier.padding(padding).fillMaxSize()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text(stringResource(ContactR.string.search_contacts_description)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ProtonDimens.Spacing.Large, vertical = ProtonDimens.Spacing.Standard)
                )
                LazyColumn(Modifier.fillMaxSize()) {
                    items(rows, key = { it.id }) { row -> PickerRow(row) { onPick(row) } }
                }
            }
        }
    }

    @Composable
    private fun PickerRow(row: PickRow, onClick: () -> Unit) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = ProtonDimens.Spacing.Large, vertical = ProtonDimens.Spacing.Medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(ProtonTheme.colors.brandNorm, ProtonTheme.shapes.large),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    row.name.firstOrNull()?.uppercase().orEmpty(),
                    color = ProtonTheme.colors.textInverted,
                    style = ProtonTheme.typography.bodyLarge
                )
            }
            Column(Modifier.padding(start = ProtonDimens.Spacing.Large)) {
                Text(
                    row.name,
                    style = ProtonTheme.typography.bodyLargeNorm,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (row.detail.isNotBlank()) {
                    Text(
                        row.detail,
                        style = ProtonTheme.typography.bodyMediumWeak,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    private fun load(mode: Mode, query: String): List<PickRow> = runCatching {
        val uri = if (query.isBlank()) mode.uri else when (mode) {
            Mode.Contact -> Uri.withAppendedPath(Contacts.CONTENT_FILTER_URI, Uri.encode(query))
            Mode.Phone -> Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(query))
            Mode.Email -> Uri.withAppendedPath(Email.CONTENT_FILTER_URI, Uri.encode(query))
            Mode.Postal -> mode.uri
        }
        val detailColumn = when (mode) {
            Mode.Contact -> null
            Mode.Phone -> Phone.NUMBER
            Mode.Email -> Email.ADDRESS
            Mode.Postal -> StructuredPostal.FORMATTED_ADDRESS
        }
        val projection = listOfNotNull(
            "_id",
            Contacts.LOOKUP_KEY,
            Contacts.DISPLAY_NAME_PRIMARY,
            detailColumn,
            if (mode.dataBased) ContactsContract.Data.CONTACT_ID else null
        ).toTypedArray()
        val selection = if (mode == Mode.Postal && query.isNotBlank()) {
            "${Contacts.DISPLAY_NAME_PRIMARY} LIKE ? OR ${StructuredPostal.FORMATTED_ADDRESS} LIKE ?"
        } else null
        val args = if (mode == Mode.Postal && query.isNotBlank()) arrayOf("%$query%", "%$query%") else null
        // A contact synced by several accounts (e.g. Google and Proton) has the same number once per account.
        val queryUri = if (mode.dataBased) {
            uri.buildUpon().appendQueryParameter(ContactsContract.REMOVE_DUPLICATE_ENTRIES, "true").build()
        } else uri
        val sortOrder = "${Contacts.DISPLAY_NAME_PRIMARY} COLLATE LOCALIZED ASC"
        contentResolver.query(queryUri, projection, selection, args, sortOrder)
            ?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        val name = c.getString(2).orEmpty()
                        val detail = if (detailColumn != null) c.getString(3).orEmpty() else ""
                        if (name.isNotBlank() || detail.isNotBlank()) {
                            val owner = if (mode.dataBased) c.getLong(4) else c.getLong(0)
                            add(owner to PickRow(c.getLong(0), c.getString(1), name.ifBlank { detail }, detail))
                        }
                    }
                }
                    .distinctBy { (owner, row) ->
                        owner to row.detail.lowercase().filterNot { it.isWhitespace() || it == '-' || it == '.' }
                    }
                    .map { it.second }
            }
            .orEmpty()
    }
        .onFailure { Timber.w(it, "Could not load contacts for picker") }
        .getOrDefault(emptyList())

    private fun pick(mode: Mode, row: PickRow) {
        val result = if (mode.dataBased) {
            ContentUris.withAppendedId(mode.uri, row.id)
        } else {
            Contacts.getLookupUri(row.id, row.lookupKey)
        }
        setResult(
            RESULT_OK,
            Intent().setData(result).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
        finish()
    }

    private fun cancel() {
        setResult(RESULT_CANCELED)
        finish()
    }

    private fun modeOf(intent: Intent): Mode? {
        val type = (intent.type ?: intent.data?.let { runCatching { contentResolver.getType(it) }.getOrNull() })
            ?.lowercase()
            ?: return null
        return when (type) {
            Contacts.CONTENT_TYPE, Contacts.CONTENT_ITEM_TYPE, "vnd.android.cursor.dir/person",
            "vnd.android.cursor.item/person" -> Mode.Contact

            Phone.CONTENT_TYPE, Phone.CONTENT_ITEM_TYPE, "vnd.android.cursor.dir/phone",
            "vnd.android.cursor.item/phone" -> Mode.Phone

            Email.CONTENT_TYPE, Email.CONTENT_ITEM_TYPE -> Mode.Email
            StructuredPostal.CONTENT_TYPE, StructuredPostal.CONTENT_ITEM_TYPE -> Mode.Postal
            else -> null
        }
    }

    private companion object {

        const val QUERY_DEBOUNCE_MS = 250L
    }
}
