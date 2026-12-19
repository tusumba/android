package com.example.tusumba.ui.sales

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.data.ticketing.api.SalesApi
import com.example.tusumba.data.ticketing.model.EventSalesStatistics
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface EventSalesContent {
    data object SignInRequired : EventSalesContent
    data object Loading : EventSalesContent
    data object Forbidden : EventSalesContent
    data object TemporarilyUnavailable : EventSalesContent
    data object Error : EventSalesContent
    data class Loaded(val statistics: EventSalesStatistics) : EventSalesContent
}

internal data class EventSalesState(
    val userId: String? = null,
    val content: EventSalesContent = EventSalesContent.SignInRequired,
)

@HiltViewModel
internal class EventSalesViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val salesApi: SalesApi,
) : ViewModel() {
    private val eventId = savedState.get<String>("eventId")?.let {
        runCatching { UUID.fromString(it) }.getOrNull()
    }
    private val mutableState = MutableStateFlow(EventSalesState())
    val state = mutableState.asStateFlow()
    private var request: Job? = null

    fun refresh(userId: String?) {
        request?.cancel()
        val content = when {
            userId == null -> EventSalesContent.SignInRequired
            eventId == null -> EventSalesContent.Error
            else -> EventSalesContent.Loading
        }
        mutableState.value = EventSalesState(userId, content)
        if (userId == null || eventId == null) return

        request = viewModelScope.launch {
            val result = loadStatistics(eventId)
            ensureActive()
            mutableState.value = EventSalesState(userId, result)
        }
    }

    private suspend fun loadStatistics(id: UUID): EventSalesContent = try {
        val response = salesApi.getEventSalesStatistics(id)
        response.errorBody()?.close()
        when (response.code()) {
            200 -> response.body()?.takeIf {
                it.eventId == id && it.ticketsSold >= 0 && it.revenue.amount >= 0
            }?.let { EventSalesContent.Loaded(it) } ?: EventSalesContent.Error
            401 -> EventSalesContent.SignInRequired
            403 -> EventSalesContent.Forbidden
            503 -> EventSalesContent.TemporarilyUnavailable
            else -> EventSalesContent.Error
        }
    } catch (_: IOException) {
        EventSalesContent.Error
    } catch (_: IllegalArgumentException) {
        EventSalesContent.Error
    }
}
