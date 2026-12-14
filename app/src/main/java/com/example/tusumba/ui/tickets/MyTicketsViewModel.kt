package com.example.tusumba.ui.tickets

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.data.ticketing.api.TicketsApi
import com.example.tusumba.data.ticketing.model.Ticket
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.time.DateTimeException
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class MyTicketsState(
    val userId: String? = null,
    val tickets: List<Ticket> = emptyList(),
    val loading: Boolean = false,
    val error: Boolean = false,
    val signInRequired: Boolean = false,
    val nextPage: Int? = 1,
)

@HiltViewModel
internal class MyTicketsViewModel @Inject constructor(private val api: TicketsApi) : ViewModel() {
    private val current = MutableStateFlow(MyTicketsState())
    val state = current.asStateFlow()
    private var request: Job? = null

    fun refresh(userId: String?) {
        request?.cancel()
        current.value = MyTicketsState(userId, signInRequired = userId == null)
        if (userId != null) loadMore()
    }

    fun loadMore() {
        val before = current.value
        val page = before.nextPage ?: return
        if (before.loading || before.signInRequired || before.userId == null) return
        current.value = before.copy(loading = true, error = false)
        request =
            viewModelScope.launch {
                val result = fetchPage(before, page)
                currentCoroutineContext().ensureActive()
                current.value = result
            }
    }

    private suspend fun fetchPage(before: MyTicketsState, page: Int): MyTicketsState {
        val failure = before.copy(loading = false, error = true)
        return try {
            val response = api.listMyTickets(page = page)
            response.errorBody()?.close()
            if (response.code() == 401) return MyTicketsState(before.userId, signInRequired = true)
            val result = response.body() ?: return failure
            if (result.page != page || result.propertySize !in 1..100 || result.total < 0)
                return failure
            val hasMore =
                result.items.isNotEmpty() && page.toLong() * result.propertySize < result.total
            before.copy(
                tickets = (before.tickets + result.items).distinctBy(Ticket::id),
                loading = false,
                error = false,
                nextPage = if (hasMore) page + 1 else null,
            )
        } catch (_: IOException) {
            failure
        } catch (_: IllegalArgumentException) {
            failure
        } catch (_: DateTimeException) {
            failure
        }
    }
}
