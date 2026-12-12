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

import android.content.Context
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.RawContacts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import ch.protonmail.android.design.compose.component.ProtonCenteredProgress
import ch.protonmail.android.design.compose.component.appbar.ProtonTopAppBar
import ch.protonmail.android.design.compose.theme.ProtonDimens
import ch.protonmail.android.design.compose.theme.ProtonTheme
import ch.protonmail.android.mailcontact.domain.model.form.AddressKind
import ch.protonmail.android.mailcontact.domain.model.form.ContactForm
import ch.protonmail.android.mailcontact.domain.model.form.ContactFormDate
import ch.protonmail.android.mailcontact.domain.model.form.EmailKind
import ch.protonmail.android.mailcontact.domain.model.form.OtherKind
import ch.protonmail.android.mailcontact.domain.model.form.PhoneKind
import ch.protonmail.android.mailcontact.domain.usecase.MergeContacts
import ch.protonmail.android.mailcontact.domain.usecase.SaveContactForm
import ch.protonmail.android.mailcontact.presentation.share.VCardFiles
import ch.protonmail.android.mailsession.domain.usecase.ObservePrimaryUserId
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import javax.inject.Inject
import ch.protonmail.android.mailcontact.presentation.R as ContactR

object DeviceContactScreen {

    const val DEVICE_CONTACT_ID_KEY = "DeviceContactIdKey"
}

data class DeviceContactState(
    val isLoading: Boolean = true,
    val name: String = "",
    val accounts: String = "",
    val form: ContactForm? = null,
    val isSaving: Boolean = false,
    val savedToProton: Boolean = false,
    val saveFailed: Boolean = false
)

@HiltViewModel
class DeviceContactViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    observePrimaryUserId: ObservePrimaryUserId,
    private val accounts: DeviceContactsAccounts,
    private val saveContactForm: SaveContactForm
) : ViewModel() {

    private val contactId: Long? = savedStateHandle.get<String>(DeviceContactScreen.DEVICE_CONTACT_ID_KEY)?.toLongOrNull()
    private val primaryUserId = observePrimaryUserId().filterNotNull()

    private val mutableState = MutableStateFlow(DeviceContactState())
    val state: StateFlow<DeviceContactState> = mutableState.asStateFlow()

    init {
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { contactId?.let(::read) }
            mutableState.update {
                it.copy(
                    isLoading = false,
                    form = loaded?.first,
                    name = loaded?.first?.let(::nameOf).orEmpty(),
                    accounts = loaded?.second.orEmpty()
                )
            }
        }
    }

    fun saveToProton() {
        val form = mutableState.value.form ?: return
        if (mutableState.value.isSaving) return
        viewModelScope.launch {
            mutableState.update { it.copy(isSaving = true, saveFailed = false) }
            val userId = primaryUserId.first()
            val ok = saveContactForm.create(userId, form).isRight()
            mutableState.update { it.copy(isSaving = false, savedToProton = ok, saveFailed = !ok) }
            if (ok) accounts.accountFor(userId)?.let { accounts.requestSync(it, manual = true) }
        }
    }

    fun consumeSaveFailed() = mutableState.update { it.copy(saveFailed = false) }

    /** The aggregated contact's raw contacts merged into one form, plus the accounts they come from. */
    private fun read(contactId: Long): Pair<ContactForm, String>? = runCatching {
        val resolver = context.contentResolver
        val accountNames = mutableSetOf<String>()
        resolver.query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts.ACCOUNT_NAME, RawContacts.ACCOUNT_TYPE),
            "${RawContacts.CONTACT_ID} = ? AND ${RawContacts.DELETED} = 0",
            arrayOf(contactId.toString()),
            null
        )?.use { c ->
            while (c.moveToNext()) {
                accountNames += c.getString(0) ?: c.getString(1) ?: continue
            }
        }
        val forms = resolver.query(
            Data.CONTENT_URI,
            DeviceContactMapper.projection,
            "${Data.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            null
        )?.use { DeviceContactMapper.readForms(it) }.orEmpty()
        if (forms.isEmpty()) return@runCatching null
        forms.values.reduce { acc, form -> MergeContacts.mergeForms(acc, form) } to accountNames.joinToString(", ")
    }.onFailure { Timber.w(it, "Could not read device contact") }.getOrNull()

    private fun nameOf(form: ContactForm) = form.displayName
        .ifBlank { listOf(form.firstName, form.lastName).joinToString(" ").trim() }
        .ifBlank { form.emails.firstOrNull()?.address ?: form.phones.firstOrNull()?.number.orEmpty() }
}

@Composable
fun DeviceContactScreen(
    onBack: () -> Unit,
    onSavedToProton: () -> Unit,
    viewModel: DeviceContactViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.savedToProton) {
        if (state.savedToProton) onSavedToProton()
    }
    LaunchedEffect(state.saveFailed) {
        if (state.saveFailed) {
            snackbarHostState.showSnackbar(context.getString(ContactR.string.contact_form_save_error))
            viewModel.consumeSaveFailed()
        }
    }

    Scaffold(
        containerColor = ProtonTheme.colors.backgroundSecondary,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ProtonTopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(ContactR.string.presentation_back),
                            tint = ProtonTheme.colors.iconNorm
                        )
                    }
                },
                backgroundColor = ProtonTheme.colors.backgroundSecondary
            )
        }
    ) { padding ->
        val form = state.form
        when {
            state.isLoading -> ProtonCenteredProgress(Modifier.padding(padding))
            form == null -> Box(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .padding(ProtonDimens.Spacing.Large),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(ContactR.string.contact_form_load_error),
                    style = ProtonTheme.typography.bodyLarge,
                    color = ProtonTheme.colors.textWeak,
                    textAlign = TextAlign.Center
                )
            }

            else -> Column(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = ProtonDimens.Spacing.Large)
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(96.dp)
                        .background(ProtonTheme.colors.brandNorm, ProtonTheme.shapes.huge),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = state.name.firstOrNull()?.uppercase().orEmpty(),
                        style = ProtonTheme.typography.headlineLarge,
                        color = ProtonTheme.colors.textInverted
                    )
                }
                Spacer(Modifier.height(ProtonDimens.Spacing.Large))
                Text(state.name, style = ProtonTheme.typography.headlineSmall, color = ProtonTheme.colors.textNorm)
                if (state.accounts.isNotBlank()) {
                    Text(
                        stringResource(ContactR.string.device_contact_source, state.accounts),
                        style = ProtonTheme.typography.bodyMedium,
                        color = ProtonTheme.colors.textWeak,
                        textAlign = TextAlign.Center
                    )
                }
                Spacer(Modifier.height(ProtonDimens.Spacing.Large))
                Button(
                    onClick = viewModel::saveToProton,
                    enabled = !state.isSaving,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(stringResource(ContactR.string.device_contact_save_to_proton))
                }
                Spacer(Modifier.height(ProtonDimens.Spacing.Large))

                form.phones.forEach { phone ->
                    DetailCard(phone.kind.label(), phone.number, onClick = { VCardFiles.dial(context, phone.number) }) {
                        IconButton(onClick = { VCardFiles.sms(context, phone.number) }) {
                            Icon(
                                painterResource(ContactR.drawable.ic_proton_speech_bubble),
                                contentDescription = stringResource(ContactR.string.contact_details_quick_action_sms),
                                tint = ProtonTheme.colors.iconNorm
                            )
                        }
                    }
                }
                form.emails.forEach { email ->
                    DetailCard(email.kind.label(), email.address, onClick = { VCardFiles.email(context, email.address) })
                }
                form.addresses.filterNot { it.isBlank }.forEach { address ->
                    val text = listOf(
                        address.street,
                        listOf(address.postalCode, address.city).filter { it.isNotBlank() }.joinToString(" "),
                        address.region,
                        address.country
                    ).filter { it.isNotBlank() }.joinToString("\n")
                    DetailCard(address.kind.label(), text)
                }
                form.birthday?.let { DetailCard(ContactR.string.contact_form_birthday, it.format()) }
                form.anniversary?.let { DetailCard(ContactR.string.contact_form_anniversary, it.format()) }
                form.others.filter { it.value.isNotBlank() }.forEach { DetailCard(it.kind.label(), it.value) }
                form.notes.filter { it.isNotBlank() }.forEach { DetailCard(ContactR.string.contact_form_note, it) }
                Spacer(Modifier.height(ProtonDimens.Spacing.Large))
            }
        }
    }
}

@Composable
private fun DetailCard(
    @StringRes label: Int,
    value: String,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = ProtonDimens.Spacing.Standard)
            .background(ProtonTheme.colors.backgroundNorm, ProtonTheme.shapes.extraLarge)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(ProtonDimens.Spacing.Large),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(label), style = ProtonTheme.typography.bodyMedium, color = ProtonTheme.colors.textWeak)
            Text(
                value,
                style = ProtonTheme.typography.bodyLarge,
                color = if (onClick != null) ProtonTheme.colors.textAccent else ProtonTheme.colors.textNorm
            )
        }
        trailing?.invoke()
    }
}

private fun ContactFormDate.format(): String = listOfNotNull(
    day?.toString()?.padStart(2, '0'),
    month?.toString()?.padStart(2, '0'),
    year?.toString()
).joinToString("/")

@StringRes
private fun PhoneKind.label() = when (this) {
    PhoneKind.Phone -> ContactR.string.contact_kind_phone
    PhoneKind.Mobile -> ContactR.string.contact_kind_mobile
    PhoneKind.Home -> ContactR.string.contact_kind_home
    PhoneKind.Work -> ContactR.string.contact_kind_work
    PhoneKind.Main -> ContactR.string.contact_kind_main
    PhoneKind.Fax -> ContactR.string.contact_kind_fax
    PhoneKind.Pager -> ContactR.string.contact_kind_pager
    PhoneKind.Other -> ContactR.string.contact_kind_other
}

@StringRes
private fun EmailKind.label() = when (this) {
    EmailKind.Email -> ContactR.string.contact_kind_email
    EmailKind.Home -> ContactR.string.contact_kind_home
    EmailKind.Work -> ContactR.string.contact_kind_work
    EmailKind.Other -> ContactR.string.contact_kind_other
}

@StringRes
private fun AddressKind.label() = when (this) {
    AddressKind.Address -> ContactR.string.contact_kind_address
    AddressKind.Home -> ContactR.string.contact_kind_home
    AddressKind.Work -> ContactR.string.contact_kind_work
    AddressKind.Other -> ContactR.string.contact_kind_other
}

@StringRes
private fun OtherKind.label() = when (this) {
    OtherKind.Organization -> ContactR.string.contact_kind_organization
    OtherKind.Title -> ContactR.string.contact_kind_title
    OtherKind.Role -> ContactR.string.contact_kind_role
    OtherKind.Url -> ContactR.string.contact_kind_url
    OtherKind.Language -> ContactR.string.contact_kind_language
    OtherKind.TimeZone -> ContactR.string.contact_kind_timezone
    OtherKind.Member -> ContactR.string.contact_kind_member
    OtherKind.Photo -> ContactR.string.contact_kind_photo
    OtherKind.Logo -> ContactR.string.contact_kind_logo
}
