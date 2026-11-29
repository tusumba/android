package com.example.tusumba.ui.events

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DateRange
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.R
import com.example.tusumba.data.events.model.EventDetail
import com.example.tusumba.data.events.model.EventStatus
import com.example.tusumba.ui.catalog.CatalogDateFilter
import com.example.tusumba.ui.catalog.CatalogTheme
import com.example.tusumba.ui.catalog.labelResource
import com.example.tusumba.ui.components.ContentCover
import com.example.tusumba.ui.components.ContentEmpty
import com.example.tusumba.ui.components.ContentError
import com.example.tusumba.ui.components.ContentLoading
import com.example.tusumba.ui.components.ContentStateAction
import com.example.tusumba.data.catalog.EventStatus as CatalogEventStatus

@Composable
internal fun EventEditScreen(
    userId: String?,
    onClose: (Boolean) -> Unit,
    onSignIn: () -> Unit,
    viewModel: EventEditViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(viewModel::selectPhoto)
    }
    LaunchedEffect(userId) { viewModel.accountChanged(userId) }
    LaunchedEffect(viewModel) { viewModel.saved.collect { onClose(viewModel.hasSavedChanges) } }
    EventEditScreenContent(
        state = state,
        partiallySaved = viewModel.hasSavedChanges,
        onClose = { onClose(viewModel.hasSavedChanges) },
        onSave = viewModel::save,
        onEdit = viewModel::edit,
        onPickPhoto = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onDeletePhoto = viewModel::deletePhoto,
        onRetry = viewModel::refresh,
        onSignIn = onSignIn,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EventEditScreenContent(
    state: EventEditContent,
    partiallySaved: Boolean,
    onClose: () -> Unit,
    onSave: () -> Unit,
    onEdit: (EventEditField?, (EventEditDraft) -> EventEditDraft) -> Unit,
    onPickPhoto: () -> Unit,
    onDeletePhoto: () -> Unit,
    onRetry: () -> Unit,
    onSignIn: () -> Unit,
) {
    val editing = state as? EventEditContent.Editing
    val scroll = rememberScrollState()
    LaunchedEffect(editing?.error, editing?.serverError) {
        if (editing?.error != null) scroll.animateScrollTo(0)
    }
    BackHandler { if (editing?.saving != true) onClose() }
    CatalogTheme {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.event_edit_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        TextButton(onClose, enabled = editing?.saving != true) {
                            Text(stringResource(if (partiallySaved) R.string.event_edit_close else R.string.event_edit_cancel))
                        }
                    },
                    actions = {
                        if (editing != null) {
                            TextButton(onSave, enabled = editing.dirty && !editing.saving && !editing.readingPhoto) {
                                Text(stringResource(if (editing.saving) R.string.event_edit_saving else R.string.event_edit_save))
                            }
                        }
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(scroll).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (partiallySaved && editing?.saving != true) {
                    Text(stringResource(R.string.event_edit_partial))
                }
                when (state) {
                    EventEditContent.Loading -> ContentLoading()
                    EventEditContent.Error -> ContentError(R.string.event_edit_load_error, onRetry)
                    EventEditContent.Forbidden -> ContentEmpty(R.string.event_edit_forbidden)
                    EventEditContent.Unavailable -> ContentEmpty(R.string.event_detail_unavailable)
                    EventEditContent.SignInRequired -> ContentEmpty(
                        R.string.event_edit_sign_in,
                        action = ContentStateAction(R.string.auth_sign_in, onSignIn),
                    )
                    is EventEditContent.Editing -> EventEditFields(state, onEdit, onPickPhoto, onDeletePhoto)
                }
            }
        }
    }
}

@Composable
private fun EventEditFields(
    state: EventEditContent.Editing,
    onEdit: (EventEditField?, (EventEditDraft) -> EventEditDraft) -> Unit,
    onPickPhoto: () -> Unit,
    onDeletePhoto: () -> Unit,
) {
    val draft = state.draft
    val enabled = !state.saving
    val errors = state.fieldErrors
    state.error?.let {
        Text(
            state.serverError ?: stringResource(it),
            Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.error,
        )
    }
    EventEditTextField(R.string.event_edit_name, draft.title, enabled, errors[EventEditField.Title]) { value ->
        onEdit(EventEditField.Title) { it.copy(title = value) }
    }
    EventEditTextField(
        R.string.event_edit_description, draft.description, enabled, errors[EventEditField.Description], lines = 4,
    ) { value -> onEdit(EventEditField.Description) { it.copy(description = value) } }
    Column {
        CatalogDateFilter(
            R.string.event_edit_date, draft.date,
            { date -> if (date != null) onEdit(EventEditField.Date) { it.copy(date = date) } },
            Modifier.fillMaxWidth(), enabled = enabled, allowClear = false,
        )
        errors[EventEditField.Date]?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    }
    EventEditTextField(R.string.event_edit_place, draft.place, enabled, errors[EventEditField.Place]) { value ->
        onEdit(EventEditField.Place) { it.copy(place = value) }
    }
    val freeLabel = stringResource(R.string.event_edit_free)
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(freeLabel)
        Switch(
            checked = draft.isFree,
            onCheckedChange = { free -> onEdit(null) { it.copy(isFree = free) } },
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = freeLabel },
        )
    }
    if (!draft.isFree) {
        EventEditTextField(
            R.string.event_edit_price, draft.price, enabled, errors[EventEditField.Price], keyboard = KeyboardType.Decimal,
        ) { value -> onEdit(EventEditField.Price) { it.copy(price = value) } }
    }
    EventStatusMenu(draft.status, enabled) { status -> onEdit(null) { it.copy(status = status) } }
    val preview = (state.photo as? EventPhotoChange.Replace)?.photo?.bytes
    val photoUrl = state.event.photoUrl.takeUnless { state.photo == EventPhotoChange.Delete }
    EventCover(state.event, photoUrl, preview)
    Text(stringResource(R.string.event_edit_photo_requirements))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onPickPhoto, enabled = enabled && !state.readingPhoto) {
            Text(stringResource(R.string.event_edit_photo_pick))
        }
        if (preview != null || !photoUrl.isNullOrBlank()) {
            TextButton(onDeletePhoto, enabled = enabled) { Text(stringResource(R.string.event_edit_photo_delete)) }
        }
    }
    if (state.readingPhoto) CircularProgressIndicator()
}

@Composable
private fun EventEditTextField(
    label: Int,
    value: String,
    enabled: Boolean,
    error: Int?,
    lines: Int = 1,
    keyboard: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit,
) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(),
        enabled = enabled,
        label = { Text(stringResource(label)) },
        minLines = lines,
        singleLine = lines == 1,
        isError = error != null,
        supportingText = error?.let { { Text(stringResource(it)) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
}

@Composable
private fun EventStatusMenu(status: EventStatus, enabled: Boolean, onChange: (EventStatus) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Box {
        OutlinedButton({ expanded = true }, Modifier.fillMaxWidth(), enabled = enabled) {
            Column {
                Text(stringResource(R.string.catalog_status_filter), style = MaterialTheme.typography.labelSmall)
                Text(stringResource(CatalogEventStatus.valueOf(status.name.uppercase()).labelResource()))
            }
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            EventStatus.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(stringResource(CatalogEventStatus.valueOf(option.name.uppercase()).labelResource())) },
                    onClick = {
                        onChange(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

@Composable
internal fun EventCover(event: EventDetail, photoUrl: String? = event.photoUrl, preview: ByteArray? = null) {
    ContentCover(
        photoUrl = photoUrl,
        version = event.currentVersionId.toString(),
        preview = preview,
        icon = Icons.Outlined.DateRange,
        defaultDescription = R.string.event_default_cover,
        photoDescription = R.string.event_photo,
        tagPrefix = "event",
    )
}
