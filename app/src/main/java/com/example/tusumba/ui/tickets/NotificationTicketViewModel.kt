package com.example.tusumba.ui.tickets

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.data.ticketing.api.TicketsApi
import com.example.tusumba.data.ticketing.model.Ticket
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.time.DateTimeException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface NotificationTicketContent {
    data object SignInRequired : NotificationTicketContent
    data object Loading : NotificationTicketContent
    data object NotFound : NotificationTicketContent
    data object Error : NotificationTicketContent
    data class Data(val ticket: Ticket) : NotificationTicketContent
}

internal data class NotificationTicketState(
    val userId: String? = null,
    val content: NotificationTicketContent = NotificationTicketContent.SignInRequired,
)

@HiltViewModel
class NotificationTicketViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val api: TicketsApi,
) : ViewModel() {
    private val ticketId = savedStateHandle.get<String>("ticketId")?.let {
        runCatching { UUID.fromString(it) }.getOrNull()
    }
    private val mutableState = MutableStateFlow(NotificationTicketState())
    internal val state = mutableState.asStateFlow()
    private var request: Job? = null

    fun refresh(userId: String?) {
        request?.cancel()
        val initialContent = when {
            userId == null -> NotificationTicketContent.SignInRequired
            ticketId == null -> NotificationTicketContent.NotFound
            else -> NotificationTicketContent.Loading
        }
        mutableState.value = NotificationTicketState(userId, initialContent)
        if (userId == null || ticketId == null) return

        request = viewModelScope.launch {
            val content = loadTicket(ticketId)
            currentCoroutineContext().ensureActive()
            mutableState.value = NotificationTicketState(userId, content)
        }
    }

    private suspend fun loadTicket(id: UUID): NotificationTicketContent = try {
        val response = api.getTicket(id)
        response.errorBody()?.close()
        when (response.code()) {
            200 -> response.body()?.takeIf { it.id == id }?.let { NotificationTicketContent.Data(it) }
                ?: NotificationTicketContent.Error
            401 -> NotificationTicketContent.SignInRequired
            404 -> NotificationTicketContent.NotFound
            else -> NotificationTicketContent.Error
        }
    } catch (_: IOException) {
        NotificationTicketContent.Error
    } catch (_: IllegalArgumentException) {
        NotificationTicketContent.Error
    } catch (_: DateTimeException) {
        NotificationTicketContent.Error
    }
}
