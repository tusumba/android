package com.example.tusumba.ui.purchases

import androidx.lifecycle.SavedStateHandle
import com.example.tusumba.R
import com.example.tusumba.data.purchases.PurchaseAttempt
import com.example.tusumba.data.purchases.PurchaseAttempts
import com.example.tusumba.data.purchases.PurchaseRepository
import com.example.tusumba.data.purchases.PurchaseRequestException
import com.example.tusumba.data.ticketing.model.Money
import com.example.tusumba.data.ticketing.model.Purchase
import com.example.tusumba.data.ticketing.model.PurchaseStatus
import com.example.tusumba.data.ticketing.model.PurchaseTotal
import com.example.tusumba.data.ticketing.model.TicketSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PurchaseViewModelTest {
    private val event = UUID.randomUUID()
    private val account = "buyer"
    private val purchaseId = UUID.randomUUID()
    private val now = OffsetDateTime.parse("2026-12-14T05:00:00Z")
    private val pending =
        Purchase(
            id = purchaseId,
            eventId = event,
            status = PurchaseStatus.pending,
            quantity = 2,
            total = PurchaseTotal(20000, PurchaseTotal.Currency.RUB),
            expiresAt = now.plusMinutes(15),
            createdAt = now,
        )
    private val repository = mockk<PurchaseRepository>()
    private val attempts = mockk<PurchaseAttempts>()

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun internalReservationFailureShowsSupportMessageAndKeepsTheAttempt() = runTest {
        coEvery { attempts.read(account, event) } returns null
        coEvery { attempts.write(account, event, any()) } returns Unit
        coEvery { repository.getSettings(event) } returns
            TicketSettings(event, Money(10000, Money.Currency.RUB), 5, 2, true)
        val requests = mutableListOf<PurchaseAttempt>()
        coEvery { repository.createPurchase(event, capture(requests)) } throws
            PurchaseRequestException(500, "internal_error")
        val viewModel = viewModel()
        viewModel.resume(account)
        runCurrent()
        viewModel.reserve()
        runCurrent()
        assertEquals(R.string.ticket_purchase_issue_error, viewModel.state.value.error)
        assertEquals(requests.single().key, viewModel.state.value.attempt?.key)
    }

    @Test
    fun returningToTheAppRefreshesPendingPurchaseUntilItIsPaid() = runTest {
        val known = PurchaseAttempt(UUID.randomUUID(), 2, purchaseId)
        coEvery { attempts.read(account, event) } returns known
        coEvery { repository.getPurchase(event, purchaseId) } returns
            pending andThen
            pending andThen
            pending.copy(status = PurchaseStatus.paid)
        val viewModel = viewModel()
        viewModel.resume(account)
        runCurrent()
        assertEquals(PurchaseStatus.pending, viewModel.state.value.purchase?.status)

        viewModel.pause()
        advanceTimeBy(4_000)
        coVerify(exactly = 1) { repository.getPurchase(event, purchaseId) }
        viewModel.resume(account)
        runCurrent()
        assertEquals(PurchaseStatus.pending, viewModel.state.value.purchase?.status)

        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(PurchaseStatus.paid, viewModel.state.value.purchase?.status)
        viewModel.pause()
    }

    @Test
    fun unconfiguredSalesShowAnExplanation() = runTest {
        coEvery { attempts.read(account, event) } returns null
        coEvery { repository.getSettings(event) } throws
            PurchaseRequestException(404, "ticket_settings_not_found")
        val viewModel = viewModel()
        viewModel.resume(account)
        runCurrent()
        assertEquals(R.string.ticket_purchase_not_configured, viewModel.state.value.error)
        viewModel.reserve()
        coVerify(exactly = 0) { repository.createPurchase(event, any()) }
    }

    @Test
    fun providerFailureAllowsANewReservationWithANewKey() = runTest {
        coEvery { attempts.read(account, event) } returns null
        coEvery { attempts.write(account, event, any()) } returns Unit
        coEvery { attempts.write(account, event, null) } returns Unit
        coEvery { repository.getSettings(event) } returns
            TicketSettings(event, Money(10000, Money.Currency.RUB), 5, 2, true)
        val requests = mutableListOf<PurchaseAttempt>()
        coEvery { repository.createPurchase(event, capture(requests)) } throws
            PurchaseRequestException(502, "payment_provider_error") andThen
            pending.copy(quantity = 1, status = PurchaseStatus.paid)
        val viewModel = viewModel()
        viewModel.resume(account)
        runCurrent()
        viewModel.reserve()
        runCurrent()
        assertEquals(R.string.ticket_purchase_payment_error, viewModel.state.value.error)
        assertEquals(null, viewModel.state.value.attempt)
        viewModel.reserve()
        runCurrent()
        org.junit.Assert.assertNotEquals(requests[0].key, requests[1].key)
    }

    @Test
    fun networkRetryKeepsQuantityAndReusesThePersistedKey() = runTest {
        coEvery { attempts.read(account, event) } returns null
        coEvery { attempts.write(account, event, any()) } returns Unit
        coEvery { repository.getSettings(event) } returns
            TicketSettings(event, Money(10000, Money.Currency.RUB), 5, 2, true)
        val requests = mutableListOf<PurchaseAttempt>()
        coEvery { repository.createPurchase(event, capture(requests)) } throws
            IOException("Offline") andThen
            pending.copy(status = PurchaseStatus.paid)
        val viewModel = viewModel()
        viewModel.resume(account)
        runCurrent()

        viewModel.selectQuantity(3)
        assertEquals(1, viewModel.state.value.quantity)
        viewModel.selectQuantity(2)
        viewModel.reserve()
        runCurrent()
        assertEquals(R.string.ticket_purchase_create_error, viewModel.state.value.error)
        viewModel.selectQuantity(1)
        viewModel.reserve()
        runCurrent()

        assertEquals(2, requests.size)
        assertEquals(requests[0], requests[1])
        assertEquals(2, requests[1].quantity)
        assertEquals(PurchaseStatus.paid, viewModel.state.value.purchase?.status)
        coVerify { attempts.write(account, event, requests[0]) }
        coVerify { attempts.write(account, event, requests[0].copy(purchaseId = purchaseId)) }
    }

    private fun viewModel() =
        PurchaseViewModel(
            SavedStateHandle(mapOf("eventId" to event.toString())),
            repository,
            attempts,
        )
}
