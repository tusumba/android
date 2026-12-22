package com.example.tusumba.ui.tickets

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.tusumba.data.ticketing.model.*
import com.example.tusumba.ui.registrations.*
import io.mockk.every
import io.mockk.mockk
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MyParticipationScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun ticketAndFreeRegistrationShareTheListWithoutDuplicatingTicketRegistrations() {
        val event = UUID.randomUUID()
        val ticketId = UUID.randomUUID()
        val now = OffsetDateTime.parse("2026-12-01T04:00:00Z")
        val ticket = Ticket(ticketId, event, "ABC-123", Money(50000, Money.Currency.RUB), now)
        val registration = Registration(UUID.randomUUID(), event, RegistrationStatus.going,
            Visibility.public, RegistrationSource.free_signup, now)
        val tickets = mockk<MyTicketsViewModel>(relaxed = true)
        val registrations = mockk<MyRegistrationsViewModel>(relaxed = true)
        every { tickets.state } returns MutableStateFlow(MyTicketsState(userId = "buyer", tickets = listOf(ticket), nextPage = null))
        every { registrations.state } returns MutableStateFlow(MyRegistrationsSession("buyer", MyRegistrationsState.Data(
            rows = listOf(MyRegistrationRow(registration, null),
                MyRegistrationRow(registration.copy(id = UUID.randomUUID(), source = RegistrationSource.ticket), null)),
            nextPage = null)))
        var selectedTicket: String? = null
        var selectedEvent: String? = null
        compose.setContent {
            MaterialTheme {
                MyTicketsScreen("buyer", {}, {}, { selectedTicket = it }, { selectedEvent = it }, tickets, registrations)
            }
        }
        compose.onNodeWithText("Билеты и записи").assertIsDisplayed()
        compose.onNodeWithText("ABC-123", substring = true).assertIsDisplayed().performClick()
        assertEquals(ticketId.toString(), selectedTicket)
        compose.onAllNodesWithText("Пойду", substring = true).assertCountEquals(1)
        compose.onNodeWithText("Пойду", substring = true).performScrollTo().performClick()
        assertEquals(event.toString(), selectedEvent)
    }
}
