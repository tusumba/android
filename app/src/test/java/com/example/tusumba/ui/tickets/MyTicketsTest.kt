package com.example.tusumba.ui.tickets

import com.example.tusumba.data.ticketing.api.TicketsApi
import com.example.tusumba.data.ticketing.model.Money
import com.example.tusumba.data.ticketing.model.Ticket
import com.example.tusumba.data.ticketing.model.TicketPage
import com.google.zxing.qrcode.decoder.Decoder
import com.google.zxing.qrcode.detector.Detector
import io.mockk.coEvery
import io.mockk.mockk
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class MyTicketsTest {
    private val api = mockk<TicketsApi>()
    private val ticket =
        Ticket(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "NSU-1234",
            Money(10000, Money.Currency.RUB),
            OffsetDateTime.parse("2026-12-10T09:00:00Z"),
        )

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun refreshShowsAnEmptyListBeforePurchaseAndLoadsTheIssuedTicket() = runTest {
        coEvery { api.listMyTickets(page = 1) } returns
            Response.success(TicketPage(emptyList(), 0, 1, 20)) andThen
            Response.success(TicketPage(listOf(ticket), 1, 1, 20))
        val viewModel = MyTicketsViewModel(api)

        viewModel.refresh("owner")
        runCurrent()
        assertTrue(viewModel.state.value.tickets.isEmpty())
        assertFalse(viewModel.state.value.error)
        assertNull(viewModel.state.value.nextPage)

        viewModel.refresh("owner")
        runCurrent()
        assertEquals(listOf(ticket), viewModel.state.value.tickets)
    }

    @Test
    fun loadingTheNextPageKeepsEarlierTicketsAndRetriesTheSamePage() = runTest {
        val next = ticket.copy(id = UUID.randomUUID())
        coEvery { api.listMyTickets(page = 1) } returns
            Response.success(TicketPage(listOf(ticket), 2, 1, 1))
        coEvery { api.listMyTickets(page = 2) } returns
            Response.error(503, "".toResponseBody()) andThen
            Response.success(TicketPage(listOf(next), 2, 2, 1))
        val viewModel = MyTicketsViewModel(api)

        viewModel.refresh("owner")
        runCurrent()
        viewModel.loadMore()
        runCurrent()
        assertTrue(viewModel.state.value.error)
        assertEquals(listOf(ticket), viewModel.state.value.tickets)

        viewModel.loadMore()
        runCurrent()
        assertEquals(listOf(ticket, next), viewModel.state.value.tickets)
        assertNull(viewModel.state.value.nextPage)
    }

    @Test
    fun qrEncodesTheExactTicketCodeFromTheService() {
        val code = "НСУ-${ticket.code}"
        val qr = encodeTicketQr(code, 256)
        assertEquals(code, Decoder().decode(Detector(qr).detect().bits).text)
    }
}
