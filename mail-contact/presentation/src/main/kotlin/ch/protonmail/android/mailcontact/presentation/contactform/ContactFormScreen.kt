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

package ch.protonmail.android.mailcontact.presentation.contactform

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.protonmail.android.design.compose.component.ProtonCenteredProgress
import ch.protonmail.android.design.compose.component.appbar.ProtonTopAppBar
import ch.protonmail.android.design.compose.theme.ProtonDimens
import ch.protonmail.android.design.compose.theme.ProtonTheme
import ch.protonmail.android.mailcontact.domain.model.form.AddressKind
import ch.protonmail.android.mailcontact.domain.model.form.ContactForm
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormDate
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormEffect
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormEvent
import ch.protonmail.android.mailcontact.domain.model.form.EmailKind
import ch.protonmail.android.mailcontact.domain.model.form.OtherKind
import ch.protonmail.android.mailcontact.domain.model.form.PhoneKind
import ch.protonmail.android.mailcontact.presentation.R

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

object ContactFormScreen {

    const val CONTACT_FORM_ID_KEY = "ContactFormIdKey"
    const val NEW_CONTACT = "new"
}

@Composable
fun ContactFormScreen(onClose: () -> Unit, viewModel: ContactFormViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    var showDiscardDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                ContactFormEffect.Dismissed -> onClose()
                ContactFormEffect.NameMissing ->
                    snackbarHostState.showSnackbar(context.getString(R.string.contact_form_name_missing))

                is ContactFormEffect.Error -> snackbarHostState.showSnackbar(
                    effect.message.ifBlank { context.getString(R.string.contact_form_save_error) }
                )
            }
        }
    }

    val editing = state as? ContactFormState.Editing
    val requestClose = {
        if (editing?.hasChanges == true) showDiscardDialog = true else onClose()
    }
    BackHandler(onBack = requestClose)

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.contact_form_discard_title)) },
            text = { Text(stringResource(R.string.contact_form_discard_message)) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    viewModel.onEvent(ContactFormEvent.Cancel)
                    onClose()
                }) { Text(stringResource(R.string.contact_form_discard_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(stringResource(R.string.contact_form_keep_editing))
                }
            }
        )
    }

    Scaffold(
        // The form content handles the IME and navigation bar insets itself. Using the full
        // safeDrawing insets here would count the keyboard twice and squeeze the form away.
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ProtonTopAppBar(
                title = {
                    Text(
                        text = stringResource(
                            if (editing?.isNew == false) R.string.contact_form_edit_title
                            else R.string.contact_form_new_title
                        ),
                        style = ProtonTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    IconButton(onClick = requestClose) {
                        Icon(
                            painter = painterResource(R.drawable.ic_proton_cross),
                            contentDescription = stringResource(R.string.contact_form_close),
                            tint = ProtonTheme.colors.iconNorm
                        )
                    }
                },
                actions = {
                    if (editing != null) {
                        if (editing.form.submitting) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = ProtonDimens.Spacing.Large)
                                    .size(24.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            TextButton(onClick = { viewModel.onEvent(ContactFormEvent.Submit) }) {
                                Text(
                                    text = stringResource(R.string.contact_form_save),
                                    color = ProtonTheme.colors.textAccent,
                                    style = ProtonTheme.typography.titleMedium
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        when (val current = state) {
            ContactFormState.Loading -> ProtonCenteredProgress(Modifier.padding(padding).fillMaxSize())
            ContactFormState.LoadingFailed -> Box(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.contact_form_load_error),
                    style = ProtonTheme.typography.bodyLarge,
                    color = ProtonTheme.colors.textWeak
                )
            }

            is ContactFormState.Editing -> ContactFormContent(
                form = current.form,
                onEvent = viewModel::onEvent,
                modifier = Modifier.padding(padding)
            )
        }
    }
}

@Composable
private fun ContactFormContent(
    form: ContactForm,
    onEvent: (ContactFormEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = ProtonDimens.Spacing.Large)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(ProtonDimens.Spacing.Standard)
    ) {
        Spacer(Modifier.height(ProtonDimens.Spacing.Standard))
        FormTextField(
            value = form.firstName,
            label = R.string.contact_form_first_name,
            capitalization = KeyboardCapitalization.Words,
            onValueChange = { onEvent(ContactFormEvent.UpdateFirstName(it)) }
        )
        FormTextField(
            value = form.lastName,
            label = R.string.contact_form_last_name,
            capitalization = KeyboardCapitalization.Words,
            onValueChange = { onEvent(ContactFormEvent.UpdateLastName(it)) }
        )
        FormTextField(
            value = form.displayName,
            label = R.string.contact_form_display_name,
            capitalization = KeyboardCapitalization.Words,
            onValueChange = { onEvent(ContactFormEvent.UpdateDisplayName(it)) }
        )

        SectionHeader(R.string.contact_form_section_phones)
        form.phones.forEachIndexed { index, phone ->
            KindRow(
                selected = phone.kind,
                options = PhoneKind.entries,
                label = { it.label() },
                onSelect = { onEvent(ContactFormEvent.UpdatePhoneKind(index, it)) },
                onRemove = { onEvent(ContactFormEvent.DeletePhone(index)) }
            )
            FormTextField(
                value = phone.number,
                label = R.string.contact_form_phone,
                keyboardType = KeyboardType.Phone,
                onValueChange = { onEvent(ContactFormEvent.UpdatePhoneValue(index, it)) }
            )
        }
        AddButton(R.string.contact_form_add_phone) { onEvent(ContactFormEvent.AddPhone) }

        SectionHeader(R.string.contact_form_section_emails)
        form.emails.forEachIndexed { index, email ->
            KindRow(
                selected = email.kind,
                options = EmailKind.entries,
                label = { it.label() },
                onSelect = { onEvent(ContactFormEvent.UpdateEmailKind(index, it)) },
                onRemove = { onEvent(ContactFormEvent.DeleteEmail(index)) }
            )
            FormTextField(
                value = email.address,
                label = R.string.contact_form_email,
                keyboardType = KeyboardType.Email,
                onValueChange = { onEvent(ContactFormEvent.UpdateEmailValue(index, it)) }
            )
        }
        AddButton(R.string.contact_form_add_email) { onEvent(ContactFormEvent.AddEmail) }

        SectionHeader(R.string.contact_form_section_addresses)
        form.addresses.forEachIndexed { index, address ->
            KindRow(
                selected = address.kind,
                options = AddressKind.entries,
                label = { it.label() },
                onSelect = { onEvent(ContactFormEvent.UpdateAddressKind(index, it)) },
                onRemove = { onEvent(ContactFormEvent.DeleteAddress(index)) }
            )
            FormTextField(address.street, R.string.contact_form_street, KeyboardCapitalization.Words) {
                onEvent(ContactFormEvent.UpdateAddressStreet(index, it))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(ProtonDimens.Spacing.Standard)) {
                FormTextField(
                    value = address.postalCode,
                    label = R.string.contact_form_postal_code,
                    modifier = Modifier.weight(1f)
                ) { onEvent(ContactFormEvent.UpdateAddressPostalCode(index, it)) }
                FormTextField(
                    value = address.city,
                    label = R.string.contact_form_city,
                    capitalization = KeyboardCapitalization.Words,
                    modifier = Modifier.weight(2f)
                ) { onEvent(ContactFormEvent.UpdateAddressCity(index, it)) }
            }
            FormTextField(address.region, R.string.contact_form_region, KeyboardCapitalization.Words) {
                onEvent(ContactFormEvent.UpdateAddressRegion(index, it))
            }
            FormTextField(address.country, R.string.contact_form_country, KeyboardCapitalization.Words) {
                onEvent(ContactFormEvent.UpdateAddressCountry(index, it))
            }
        }
        AddButton(R.string.contact_form_add_address) { onEvent(ContactFormEvent.AddAddress) }

        SectionHeader(R.string.contact_form_section_dates)
        DateField(
            label = R.string.contact_form_birthday,
            addLabel = R.string.contact_form_add_birthday,
            date = form.birthday,
            onSet = { onEvent(ContactFormEvent.UpdateBirthday(it)) },
            onRemove = { onEvent(ContactFormEvent.DeleteBirthday) }
        )
        DateField(
            label = R.string.contact_form_anniversary,
            addLabel = R.string.contact_form_add_anniversary,
            date = form.anniversary,
            onSet = { onEvent(ContactFormEvent.UpdateAnniversary(it)) },
            onRemove = { onEvent(ContactFormEvent.DeleteAnniversary) }
        )

        SectionHeader(R.string.contact_form_section_notes)
        form.notes.forEachIndexed { index, note ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                FormTextField(
                    value = note,
                    label = R.string.contact_form_note,
                    capitalization = KeyboardCapitalization.Sentences,
                    singleLine = false,
                    modifier = Modifier.weight(1f)
                ) { onEvent(ContactFormEvent.UpdateNote(index, it)) }
                RemoveButton { onEvent(ContactFormEvent.DeleteNote(index)) }
            }
        }
        AddButton(R.string.contact_form_add_note) { onEvent(ContactFormEvent.AddNote) }

        SectionHeader(R.string.contact_form_section_other)
        form.others.forEachIndexed { index, other ->
            KindRow(
                selected = other.kind,
                options = OtherKind.entries,
                label = { it.label() },
                onSelect = { onEvent(ContactFormEvent.UpdateOtherKind(index, it)) },
                onRemove = { onEvent(ContactFormEvent.DeleteOther(index)) }
            )
            FormTextField(
                value = other.value,
                label = R.string.contact_form_value,
                keyboardType = if (other.kind == OtherKind.Url) KeyboardType.Uri else KeyboardType.Text
            ) { onEvent(ContactFormEvent.UpdateOtherValue(index, it)) }
        }
        AddButton(R.string.contact_form_add_other) { onEvent(ContactFormEvent.AddOther) }

        val gender = form.gender
        if (gender == null) {
            AddButton(R.string.contact_form_add_gender) { onEvent(ContactFormEvent.UpdateGender("")) }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FormTextField(
                    value = gender,
                    label = R.string.contact_form_gender,
                    modifier = Modifier.weight(1f)
                ) { onEvent(ContactFormEvent.UpdateGender(it)) }
                RemoveButton { onEvent(ContactFormEvent.DeleteGender) }
            }
        }
        Spacer(Modifier.height(ProtonDimens.Spacing.ExtraLarge))
    }
}

@Composable
private fun SectionHeader(@StringRes title: Int) {
    Text(
        modifier = Modifier.padding(top = ProtonDimens.Spacing.Large),
        text = stringResource(title),
        style = ProtonTheme.typography.titleMedium,
        color = ProtonTheme.colors.textWeak
    )
}

@Composable
private fun FormTextField(
    value: String,
    @StringRes label: Int,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    singleLine: Boolean = true,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        modifier = modifier.fillMaxWidth(),
        value = value,
        onValueChange = onValueChange,
        label = { Text(stringResource(label)) },
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(capitalization = capitalization, keyboardType = keyboardType)
    )
}

@Composable
private fun <T> KindRow(
    selected: T,
    options: List<T>,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onRemove: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = ProtonDimens.Spacing.Small),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(modifier = Modifier.weight(1f)) {
            TextButton(onClick = { expanded = true }) {
                Text(text = label(selected), color = ProtonTheme.colors.textAccent)
                Icon(
                    modifier = Modifier.padding(start = ProtonDimens.Spacing.Small),
                    painter = painterResource(R.drawable.ic_proton_chevron_down),
                    contentDescription = null,
                    tint = ProtonTheme.colors.iconAccent
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                options.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(label(option)) },
                        onClick = {
                            expanded = false
                            onSelect(option)
                        }
                    )
                }
            }
        }
        RemoveButton(onRemove)
    }
}

@Composable
private fun RemoveButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            painter = painterResource(R.drawable.ic_proton_trash),
            contentDescription = stringResource(R.string.contact_form_remove),
            tint = ProtonTheme.colors.iconWeak
        )
    }
}

@Composable
private fun AddButton(@StringRes label: Int, onClick: () -> Unit) {
    TextButton(onClick = onClick) {
        Icon(
            painter = painterResource(R.drawable.ic_proton_plus),
            contentDescription = null,
            tint = ProtonTheme.colors.iconAccent
        )
        Text(
            modifier = Modifier.padding(start = ProtonDimens.Spacing.Standard),
            text = stringResource(label),
            color = ProtonTheme.colors.textAccent
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateField(
    @StringRes label: Int,
    @StringRes addLabel: Int,
    date: ContactFormDate?,
    onSet: (ContactFormDate) -> Unit,
    onRemove: () -> Unit
) {
    var showPicker by remember { mutableStateOf(false) }
    if (date == null) {
        AddButton(addLabel) { showPicker = true }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(label),
                    style = ProtonTheme.typography.bodySmall,
                    color = ProtonTheme.colors.textHint
                )
                TextButton(onClick = { showPicker = true }) {
                    Text(date.format(), style = ProtonTheme.typography.bodyLarge, color = ProtonTheme.colors.textNorm)
                }
            }
            RemoveButton(onRemove)
        }
    }
    if (showPicker) {
        val initialMillis = date?.toLocalDate()?.atStartOfDay()?.toInstant(ZoneOffset.UTC)?.toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        // Keep a birthday without a year (vCard "--MM-DD") year-less: the picker always picks one.
                        val year = if (date != null && date.year == null) null else picked.year
                        onSet(ContactFormDate(year, picked.monthValue, picked.dayOfMonth))
                    }
                    showPicker = false
                }) { Text(stringResource(R.string.contact_form_date_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.contact_form_date_cancel)) }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

private const val DEFAULT_BIRTH_YEAR = 2000

private fun ContactFormDate.toLocalDate(): LocalDate? =
    runCatching { LocalDate.of(year ?: DEFAULT_BIRTH_YEAR, month ?: 1, day ?: 1) }.getOrNull()

private fun ContactFormDate.format(): String {
    val local = toLocalDate()
    return when {
        local == null -> listOfNotNull(day, month, year).joinToString("/")
        year == null -> "%02d/%02d".format(day ?: 1, month ?: 1)
        else -> local.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    }
}

@Composable
internal fun PhoneKind.label(): String = stringResource(
    when (this) {
        PhoneKind.Phone -> R.string.contact_kind_phone
        PhoneKind.Mobile -> R.string.contact_kind_mobile
        PhoneKind.Home -> R.string.contact_kind_home
        PhoneKind.Work -> R.string.contact_kind_work
        PhoneKind.Main -> R.string.contact_kind_main
        PhoneKind.Fax -> R.string.contact_kind_fax
        PhoneKind.Pager -> R.string.contact_kind_pager
        PhoneKind.Other -> R.string.contact_kind_other
    }
)

@Composable
internal fun EmailKind.label(): String = stringResource(
    when (this) {
        EmailKind.Email -> R.string.contact_kind_email
        EmailKind.Home -> R.string.contact_kind_home
        EmailKind.Work -> R.string.contact_kind_work
        EmailKind.Other -> R.string.contact_kind_other
    }
)

@Composable
internal fun AddressKind.label(): String = stringResource(
    when (this) {
        AddressKind.Address -> R.string.contact_kind_address
        AddressKind.Home -> R.string.contact_kind_home
        AddressKind.Work -> R.string.contact_kind_work
        AddressKind.Other -> R.string.contact_kind_other
    }
)

@Composable
internal fun OtherKind.label(): String = stringResource(
    when (this) {
        OtherKind.Organization -> R.string.contact_kind_organization
        OtherKind.Title -> R.string.contact_kind_title
        OtherKind.Role -> R.string.contact_kind_role
        OtherKind.Url -> R.string.contact_kind_url
        OtherKind.Language -> R.string.contact_kind_language
        OtherKind.TimeZone -> R.string.contact_kind_timezone
        OtherKind.Member -> R.string.contact_kind_member
        OtherKind.Photo -> R.string.contact_kind_photo
        OtherKind.Logo -> R.string.contact_kind_logo
    }
)
