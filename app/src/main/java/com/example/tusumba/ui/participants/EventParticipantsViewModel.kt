package com.example.tusumba.ui.participants

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.data.events.EventParticipant
import com.example.tusumba.data.events.EventPeopleRepository
import com.example.tusumba.data.events.ParticipantsApiException
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface EventParticipantsContent {
    data object Loading : EventParticipantsContent
    data object Empty : EventParticipantsContent
    data object SignInRequired : EventParticipantsContent
    data object Forbidden : EventParticipantsContent
    data object Error : EventParticipantsContent
    data class Loaded(val rows: List<EventParticipant>) : EventParticipantsContent
}

internal data class EventParticipantsState(
    val accountId: String? = null,
    val content: EventParticipantsContent = EventParticipantsContent.SignInRequired,
)

@HiltViewModel
class EventParticipantsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val people: EventPeopleRepository,
) : ViewModel() {
    private val eventId = savedState.get<String>("eventId")?.let {
        runCatching { UUID.fromString(it) }.getOrNull()
    }
    private val mutableState = MutableStateFlow(EventParticipantsState())
    internal val state = mutableState.asStateFlow()
    private var loadJob: Job? = null

    fun refresh(accountId: String?) {
        loadJob?.cancel()
        if (accountId == null) {
            mutableState.value = EventParticipantsState()
            return
        }
        val id = eventId
        if (id == null) {
            mutableState.value = EventParticipantsState(accountId, EventParticipantsContent.Error)
            return
        }
        mutableState.value = EventParticipantsState(accountId, EventParticipantsContent.Loading)
        loadJob = viewModelScope.launch {
            val content = try {
                val rows = people.getParticipants(id)
                if (rows.isEmpty()) EventParticipantsContent.Empty else EventParticipantsContent.Loaded(rows)
            } catch (error: IOException) {
                when ((error as? ParticipantsApiException)?.statusCode) {
                    401 -> EventParticipantsContent.SignInRequired
                    403 -> EventParticipantsContent.Forbidden
                    else -> EventParticipantsContent.Error
                }
            }
            ensureActive()
            mutableState.value = EventParticipantsState(accountId, content)
        }
    }
}
