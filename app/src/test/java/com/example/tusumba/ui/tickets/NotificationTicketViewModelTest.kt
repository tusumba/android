package com.example.tusumba.ui.tickets

import androidx.lifecycle.SavedStateHandle
import com.example.tusumba.data.ticketing.api.TicketsApi
import com.example.tusumba.data.ticketing.model.Money
import com.example.tusumba.data.ticketing.model.Ticket
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationTicketViewModelTest {
    private val id = UUID.fromString("ffc15e73-3acf-4da6-922e-b33095b76e8b")
    private val eventId = UUID.fromString("4b986cf1-1b1b-4a2a-a29e-3cdd9931fa33")
    private val ticket = Ticket(id, eventId, "ticket-code", Money(10000, Money.Currency.RUB),
        OffsetDateTime.parse("2026-12-08T10:00:00Z"))
    private val api = mockk<TicketsApi>()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun opensTheRequestedTicketAfterSignInAndRetriesNetworkFailure() = runTest {
        coEvery { api.getTicket(id) } throws IOException("Offline") andThen Response.success(ticket)
        val viewModel = viewModel()

        viewModel.refresh(null)
        runCurrent()
        assertEquals(NotificationTicketContent.SignInRequired, viewModel.state.value.content)
        coVerify(exactly = 0) { api.getTicket(any()) }

        viewModel.refresh("owner")
        runCurrent()
        assertEquals(NotificationTicketContent.Error, viewModel.state.value.content)

        viewModel.refresh("owner")
        runCurrent()
        assertEquals(NotificationTicketContent.Data(ticket), viewModel.state.value.content)
        coVerify(exactly = 2) { api.getTicket(id) }
    }

    @Test
    fun accountChangeHidesAnUnavailableTicketAndDiscardsLatePreviousResponse() = runTest {
        val previousResponse = CompletableDeferred<Response<Ticket>>()
        coEvery { api.getTicket(id) } coAnswers {
            withContext(NonCancellable) { previousResponse.await() }
        } andThen Response.error(404, "".toResponseBody())
        val viewModel = viewModel()
        viewModel.refresh("owner")
        runCurrent()

        viewModel.refresh("other")
        runCurrent()
        previousResponse.complete(Response.success(ticket))
        runCurrent()

        assertEquals(NotificationTicketState("other", NotificationTicketContent.NotFound), viewModel.state.value)
    }

    private fun viewModel() = NotificationTicketViewModel(
        SavedStateHandle(mapOf("ticketId" to id.toString())), api,
    )
}
