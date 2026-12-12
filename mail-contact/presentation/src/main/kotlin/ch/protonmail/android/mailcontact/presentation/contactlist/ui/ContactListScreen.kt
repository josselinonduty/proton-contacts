package ch.protonmail.android.mailcontact.presentation.contactlist.ui

import ch.protonmail.android.mailcontact.presentation.tools.PendingVCardImport
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import ch.protonmail.android.mailcontact.presentation.share.VCardFiles
import ch.protonmail.android.mailcontact.presentation.tools.ContactToolsEffect
import ch.protonmail.android.mailcontact.presentation.tools.ContactToolsViewModel
import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ch.protonmail.android.design.compose.component.ProtonCenteredProgress
import ch.protonmail.android.design.compose.component.ProtonModalBottomSheetLayout
import ch.protonmail.android.design.compose.component.ProtonSnackbarHostState
import ch.protonmail.android.design.compose.component.ProtonSnackbarType
import ch.protonmail.android.design.compose.theme.ProtonTheme
import ch.protonmail.android.mailcommon.presentation.ConsumableLaunchedEffect
import ch.protonmail.android.mailcommon.presentation.ConsumableTextEffect
import ch.protonmail.android.mailcommon.presentation.model.BottomSheetVisibilityEffect
import ch.protonmail.android.mailcommon.presentation.ui.CommonTestTags
import ch.protonmail.android.mailcontact.domain.model.ContactGroupId
import ch.protonmail.android.mailcontact.domain.model.ContactId
import ch.protonmail.android.mailcontact.presentation.R
import ch.protonmail.android.mailcontact.presentation.contactlist.ContactListState
import ch.protonmail.android.mailcontact.presentation.contactlist.ContactListViewAction
import ch.protonmail.android.mailcontact.presentation.contactlist.ContactListViewModel
import ch.protonmail.android.mailcontact.presentation.contactlist.ui.ContactListScreen.DELAY_SHOWING
import ch.protonmail.android.mailcontact.presentation.dialogs.ContactDeleteConfirmationDialog
import ch.protonmail.android.mailcontact.presentation.model.ContactListItemUiModel
import ch.protonmail.android.mailcontact.presentation.ui.RedirectToWebBottomSheetContent
import ch.protonmail.android.uicomponents.snackbar.DismissableSnackbarHost
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContactListScreen(listActions: ContactListScreen.Actions, viewModel: ContactListViewModel = hiltViewModel()) {
    val bottomSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val snackbarHostState = remember { ProtonSnackbarHostState() }

    val state = viewModel.state.collectAsStateWithLifecycle().value
    var showBottomSheet by remember { mutableStateOf(false) }

    val backgroundColor = ProtonTheme.colors.backgroundSecondary
    val context = LocalContext.current

    val deleteDialogState = remember { mutableStateOf<ContactListItemUiModel.Contact?>(null) }

    val toolsViewModel: ContactToolsViewModel = hiltViewModel()
    val toolsBusy = toolsViewModel.busy.collectAsStateWithLifecycle().value
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(toolsViewModel::importVCardFile)
    }
    LaunchedEffect(Unit) {
        toolsViewModel.effects.collect { effect ->
            when (effect) {
                is ContactToolsEffect.Message -> snackbarHostState.showSnackbar(ProtonSnackbarType.NORM, effect.text)
                is ContactToolsEffect.Share -> VCardFiles.share(context, effect.fileName, effect.vCard)
            }
        }
    }

    val pendingVCard = PendingVCardImport.uri.collectAsStateWithLifecycle().value
    if (pendingVCard != null) {
        AlertDialog(
            onDismissRequest = { PendingVCardImport.dismiss() },
            containerColor = ProtonTheme.colors.backgroundNorm,
            title = { Text(stringResource(R.string.contact_list_import_vcard_title), color = ProtonTheme.colors.textNorm) },
            text = {
                Text(stringResource(R.string.contact_list_import_vcard_message), color = ProtonTheme.colors.textWeak)
            },
            confirmButton = {
                TextButton(onClick = { PendingVCardImport.take()?.let(toolsViewModel::importVCardFile) }) {
                    Text(stringResource(R.string.contact_list_import_vcard_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { PendingVCardImport.dismiss() }) {
                    Text(stringResource(R.string.contact_details_delete_cancel))
                }
            }
        )
    }

    val actions = listActions.copy(
        onBackClick = listActions.onBackClick,
        onDeleteContactRequest = { contact ->
            viewModel.submit(ContactListViewAction.OnDeleteContactRequested(contact))
        }
    )

    BackHandler(bottomSheetState.isVisible) {
        viewModel.submit(ContactListViewAction.OnDismissBottomSheet)
    }

    ProtonModalBottomSheetLayout(
        showBottomSheet = showBottomSheet,
        sheetState = bottomSheetState,
        onDismissed = { showBottomSheet = false },
        dismissOnBack = true,
        sheetContent = {
            if (state is ContactListState.Loaded) {
                when (state.bottomSheetType) {
                    ContactListState.BottomSheetType.RedirectToWeb -> Unit

                    ContactListState.BottomSheetType.Menu -> {
                        ContactBottomSheetContent(
                            actions = ContactBottomSheet.Actions(
                                onNewContactClick = {
                                    showBottomSheet = false
                                    actions.onNavigateToNewContactForm()
                                },
                                onNewContactGroupClick = { showBottomSheet = false },
                                onImportContactClick = {
                                    showBottomSheet = false
                                    importLauncher.launch(arrayOf("text/x-vcard", "text/vcard", "*/*"))
                                }
                            )
                        )
                    }

                    ContactListState.BottomSheetType.Upselling -> Unit
                }
            }
        }
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
            containerColor = backgroundColor,
            topBar = {
                ContactListTopBar(
                    actions = ContactListTopBar.Actions(
                        onBackClick = actions.onBackClick,
                        onAddClick = actions.onNavigateToNewContactForm,
                        onSearchClick = {
                            viewModel.submit(ContactListViewAction.OnOpenContactSearch)
                        },
                        onSettingsClick = actions.onNavigateToSettings,
                        onImportVCard = {
                            importLauncher.launch(arrayOf("text/x-vcard", "text/vcard", "text/directory", "*/*"))
                        },
                        onImportDeviceContacts = actions.onNavigateToImportDeviceContacts,
                        onExportAll = toolsViewModel::exportAll,
                        onMergeDuplicates = actions.onNavigateToMergeContacts
                    ),
                    isAddButtonVisible = true,
                    isBusy = toolsBusy
                )
            },
            content = { paddingValues ->
                if (state is ContactListState.Loaded) {
                    ConsumableLaunchedEffect(effect = state.openContactSearch) {
                        actions.onNavigateToContactSearch()
                    }
                    ConsumableLaunchedEffect(effect = state.bottomSheetVisibilityEffect) { bottomSheetEffect ->
                        when (bottomSheetEffect) {
                            BottomSheetVisibilityEffect.Hide -> {
                                bottomSheetState.hide()
                            }

                            BottomSheetVisibilityEffect.Show -> {
                                if (!showBottomSheet) {
                                    showBottomSheet = true
                                    delay(DELAY_SHOWING)
                                }
                                bottomSheetState.show()
                            }
                        }
                    }
                }

                when (state) {
                    is ContactListState.Loaded.Data -> {
                        ConsumableLaunchedEffect(effect = state.showDeleteConfirmDialog) { contact ->
                            deleteDialogState.value = contact
                        }
                        ConsumableTextEffect(effect = state.showDeleteConfirmationSnackbar) { message ->
                            snackbarHostState.showSnackbar(ProtonSnackbarType.NORM, message)
                        }

                        ContactListScreenContent(
                            modifier = Modifier.padding(paddingValues),
                            state = state,
                            actions = actions
                        )
                    }

                    is ContactListState.Loaded.Empty -> {
                        ContactEmptyDataScreen(
                            iconResId = R.drawable.ic_proton_users_plus,
                            title = stringResource(R.string.no_contacts),
                            description = stringResource(R.string.no_contacts_description),
                            buttonText = stringResource(R.string.add_contact),
                            showAddButton = true,
                            onAddClick = actions.onNavigateToNewContactForm
                        )
                    }

                    is ContactListState.Loading -> {
                        ProtonCenteredProgress(modifier = Modifier.fillMaxSize())

                        ConsumableTextEffect(effect = state.errorLoading) { message ->
                            actions.exitWithErrorMessage(message)
                        }
                    }
                }
            },
            snackbarHost = {
                DismissableSnackbarHost(
                    modifier = Modifier
                        .testTag(CommonTestTags.SnackbarHost)
                        .padding(
                            bottom = WindowInsets.navigationBars
                                .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                                .asPaddingValues()
                                .calculateBottomPadding()
                        ),
                    protonSnackbarHostState = snackbarHostState
                )
            }
        )
    }

    ContactDeleteConfirmationDialog(
        contactToDelete = deleteDialogState.value,
        onDeleteConfirmed = { viewModel.submit(ContactListViewAction.OnDeleteContactConfirmed(it)) },
        onDismissRequest = { deleteDialogState.value = null }
    )
}


object ContactListScreen {

    const val DELAY_SHOWING = 100L

    data class Actions(
        val onBackClick: () -> Unit,
        val onContactSelected: (ContactId) -> Unit,
        val onContactGroupSelected: (ContactGroupId) -> Unit,
        val onNavigateToNewContactForm: () -> Unit,
        val onNavigateToNewGroupForm: () -> Unit,
        val onNavigateToContactSearch: () -> Unit,
        val onNewGroupClick: () -> Unit,
        val openImportContact: () -> Unit,
        val exitWithErrorMessage: (String) -> Unit,
        val onDeleteContactRequest: (ContactListItemUiModel.Contact) -> Unit,
        val onNavigateToSettings: () -> Unit = {},
        val onNavigateToMergeContacts: () -> Unit = {},
        val onNavigateToImportDeviceContacts: () -> Unit = {}
    ) {

        companion object {

            val Empty = Actions(
                onBackClick = {},
                onContactSelected = {},
                onContactGroupSelected = {},
                onNavigateToNewContactForm = {},
                onNavigateToNewGroupForm = {},
                onNavigateToContactSearch = {},
                openImportContact = {},
                onNewGroupClick = {},
                exitWithErrorMessage = {},
                onDeleteContactRequest = {}
            )

            fun fromContactSearchActions(
                onContactClick: (ContactId) -> Unit = {},
                onContactGroupClick: (ContactGroupId) -> Unit = {}
            ) = Empty.copy(
                onContactSelected = onContactClick,
                onContactGroupSelected = onContactGroupClick
            )
        }
    }
}
