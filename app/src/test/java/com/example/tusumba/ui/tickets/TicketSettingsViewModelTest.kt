package com.example.tusumba.ui.tickets

import androidx.lifecycle.SavedStateHandle
import com.example.tusumba.data.events.EventEditingRepository
import com.example.tusumba.data.events.model.EventDetail
import com.example.tusumba.data.events.model.EventStatus
import com.example.tusumba.data.events.model.Organizer
import com.example.tusumba.data.events.model.TeamRole
import com.example.tusumba.data.ticketing.TicketSettingsRepository
import com.example.tusumba.data.ticketing.model.Money
import com.example.tusumba.data.ticketing.model.TicketSettings
import com.example.tusumba.ui.registrations.todayForRegistrations
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TicketSettingsViewModelTest {
    private val id = UUID.randomUUID()
    private val events = mockk<EventEditingRepository>()
    private val repository = mockk<TicketSettingsRepository>()
    private val settings = TicketSettings(id, Money(1000, Money.Currency.RUB), 20, 20, false)
    private val event = EventDetail(
        id = id, title = "Event", description = "Description", placeAddress = "Place",
        date = todayForRegistrations().plusDays(1), isFree = false, status = EventStatus.confirmed,
        organizer = Organizer(Organizer.Type.user), currentVersionId = UUID.randomUUID(),
        versionNo = 1, myRole = TeamRole.owner,
    )

    @Before fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
        coEvery { events.getEvent(id) } returns event
        coEvery { repository.save(id, any()) } returns settings
    }
    @After fun cleanup() = Dispatchers.resetMain()

    @Test fun firstSaveKeepsSalesClosedUnlessOpened() = runTest {
        coEvery { repository.load(id) } returns null
        val model = createModel()
        runCurrent()
        model.changePrice("10")
        model.changeQuantity("20")
        model.save()
        runCurrent()
        coVerify { repository.save(id, match { !it.salesOpen && it.price.amount == 1000 && it.quantity == 20 }) }
    }

    @Test fun editingPriceAndQuantityPreservesExistingSalesState() = runTest {
        for (open in listOf(false, true)) {
            coEvery { repository.load(id) } returns settings.copy(salesOpen = open)
            val model = createModel()
            runCurrent()
            model.changePrice("12")
            model.changeQuantity("25")
            model.save()
            runCurrent()
            coVerify { repository.save(id, match { it.salesOpen == open && it.price.amount == 1200 && it.quantity == 25 }) }
        }
    }

    @Test fun userCanOpenAndCloseSales() = runTest {
        for (open in listOf(false, true)) {
            coEvery { repository.load(id) } returns settings.copy(salesOpen = !open)
            val model = createModel()
            runCurrent()
            model.changeSalesOpen(open)
            model.save()
            runCurrent()
            coVerify { repository.save(id, match { it.salesOpen == open }) }
        }
    }

    private fun createModel() = TicketSettingsViewModel(SavedStateHandle(mapOf("eventId" to id.toString())), events, repository)
}
