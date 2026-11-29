package com.example.tusumba.ui.events

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.R
import com.example.tusumba.data.events.EventEditApiException
import com.example.tusumba.data.events.EventEditingRepository
import com.example.tusumba.data.events.canEdit
import com.example.tusumba.data.local.TokenManager
import com.example.tusumba.data.photos.CoverPhotoReader
import com.example.tusumba.ui.registrations.todayForRegistrations
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

@HiltViewModel
class EventEditViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repository: EventEditingRepository,
    private val photoReader: CoverPhotoReader,
    private val session: TokenManager,
) : ViewModel() {
    private val eventId = savedState.get<String>("eventId")
        ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
    private val mutableState = MutableStateFlow<EventEditContent>(EventEditContent.Loading)
    internal val state = mutableState.asStateFlow()
    private val savedEvents = Channel<Unit>(Channel.BUFFERED)
    internal val saved = savedEvents.receiveAsFlow()
    private var request: Job? = null
    private var photoRequest: Job? = null
    private var accountId: String? = null
    internal var hasSavedChanges = false
        private set

    init {
        refresh()
    }

    internal fun accountChanged(userId: String?) {
        if (accountId != userId) refresh()
    }

    internal fun refresh() {
        request?.cancel()
        photoRequest?.cancel()
        accountId = session.getUser()?.id
        val id = eventId
        if (!hasSession() || id == null) {
            mutableState.value = if (id == null) EventEditContent.Unavailable else EventEditContent.SignInRequired
            return
        }
        mutableState.value = EventEditContent.Loading
        request = viewModelScope.launch {
            try {
                val event = repository.getEvent(id)
                currentCoroutineContext().ensureActive()
                mutableState.value = when {
                    !hasSession() -> EventEditContent.SignInRequired
                    !event.canEdit -> EventEditContent.Forbidden
                    else -> EventEditContent.Editing(event)
                }
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                mutableState.value = accessError(error) ?: EventEditContent.Error
            }
        }
    }

    internal fun edit(field: EventEditField? = null, transform: (EventEditDraft) -> EventEditDraft) {
        val current = state.value as? EventEditContent.Editing ?: return
        if (current.saving) return
        val draft = transform(current.draft)
        val errors = if (field == null) current.fieldErrors - EventEditField.Price else current.fieldErrors - field
        mutableState.value = current.copy(draft = draft, fieldErrors = errors, error = null, serverError = null)
    }

    internal fun selectPhoto(uri: Uri) {
        val current = state.value as? EventEditContent.Editing ?: return
        if (current.saving) return
        photoRequest?.cancel()
        mutableState.value = current.copy(readingPhoto = true, error = null, serverError = null)
        photoRequest = viewModelScope.launch {
            try {
                val photo = photoReader.read(uri)
                currentCoroutineContext().ensureActive()
                val latest = state.value as? EventEditContent.Editing ?: return@launch
                mutableState.value = latest.copy(readingPhoto = false, photo = EventPhotoChange.Replace(photo))
            } catch (_: IOException) {
                currentCoroutineContext().ensureActive()
                val latest = state.value as? EventEditContent.Editing ?: return@launch
                mutableState.value = latest.copy(readingPhoto = false, error = R.string.event_edit_file_invalid)
            }
        }
    }

    internal fun deletePhoto() {
        val current = state.value as? EventEditContent.Editing ?: return
        if (current.saving) return
        photoRequest?.cancel()
        val change = if (current.event.photoUrl.isNullOrBlank()) EventPhotoChange.Keep else EventPhotoChange.Delete
        mutableState.value = current.copy(photo = change, readingPhoto = false, error = null, serverError = null)
    }

    internal fun save() {
        val current = state.value as? EventEditContent.Editing ?: return
        if (current.saving || current.readingPhoto || !current.dirty) return
        if (!hasSession()) {
            mutableState.value = EventEditContent.SignInRequired
            return
        }
        val validationErrors = current.draft.validationErrors(current.event, todayForRegistrations())
        if (validationErrors.isNotEmpty()) {
            mutableState.value = current.copy(
                fieldErrors = validationErrors,
                error = validationErrors.values.first(),
                serverError = null,
            )
            return
        }
        var latest = current.copy(saving = true, fieldErrors = emptyMap(), error = null, serverError = null)
        mutableState.value = latest
        request = viewModelScope.launch {
            val id = current.event.id
            var savingPhoto = false
            try {
                val changes = current.draft.changes(current.event)
                if (changes != null) {
                    val updated = repository.updateEvent(id, changes)
                    currentCoroutineContext().ensureActive()
                    hasSavedChanges = true
                    latest = latest.copy(event = updated, draft = EventEditDraft.from(updated))
                    mutableState.value = latest
                }
                if (!hasSession()) {
                    mutableState.value = EventEditContent.SignInRequired
                    return@launch
                }
                savingPhoto = current.photo != EventPhotoChange.Keep
                when (val photo = current.photo) {
                    EventPhotoChange.Keep -> Unit
                    EventPhotoChange.Delete -> repository.deletePhoto(id)
                    is EventPhotoChange.Replace -> repository.uploadPhoto(id, photo.photo)
                }
                currentCoroutineContext().ensureActive()
                if (savingPhoto) hasSavedChanges = true
                savedEvents.send(Unit)
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                val apiError = error as? EventEditApiException
                val message = when {
                    savingPhoto && apiError?.statusCode in setOf(413, 415, 422) -> R.string.event_edit_file_invalid
                    apiError?.statusCode == 422 -> R.string.event_edit_validation_error
                    else -> R.string.event_edit_save_error
                }
                mutableState.value = accessError(error) ?: latest.copy(
                    saving = false,
                    error = message,
                    serverError = apiError?.validationMessage?.takeUnless { savingPhoto },
                )
            }
        }
    }

    private fun hasSession(): Boolean = accountId != null && accountId == session.getUser()?.id &&
        !session.getAccessToken().isNullOrBlank()

    private fun accessError(error: IOException): EventEditContent? =
        when ((error as? EventEditApiException)?.statusCode) {
            401 -> EventEditContent.SignInRequired
            403 -> EventEditContent.Forbidden
            404 -> EventEditContent.Unavailable
            else -> null
        }
}
