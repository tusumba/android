package com.example.tusumba.ui.purchases

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.R
import com.example.tusumba.data.purchases.PurchaseAttempt
import com.example.tusumba.data.purchases.PurchaseAttempts
import com.example.tusumba.data.purchases.PurchaseRepository
import com.example.tusumba.data.purchases.PurchaseRequestException
import com.example.tusumba.data.ticketing.model.Purchase
import com.example.tusumba.data.ticketing.model.PurchaseStatus
import com.example.tusumba.data.ticketing.model.TicketSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class PurchaseState(
    val userId: String? = null,
    val settings: TicketSettings? = null,
    val quantity: Int = 1,
    val attempt: PurchaseAttempt? = null,
    val purchase: Purchase? = null,
    val busy: Boolean = false,
    @StringRes val error: Int? = null,
) {
    val maxQuantity
        get() = (settings?.available ?: 0).coerceIn(0, 10)
}

@HiltViewModel
internal class PurchaseViewModel
@Inject
constructor(
    savedState: SavedStateHandle,
    private val repository: PurchaseRepository,
    private val attempts: PurchaseAttempts,
) : ViewModel() {
    private val eventId = UUID.fromString(checkNotNull(savedState.get<String>("eventId")))
    private val mutableState = MutableStateFlow(PurchaseState())
    val state = mutableState.asStateFlow()
    private var action: Job? = null
    private var polling: Job? = null
    private var resumed = false

    fun resume(userId: String?) {
        if (state.value.userId != userId) {
            pause()
            action?.cancel()
            mutableState.value = PurchaseState(userId = userId)
        }
        resumed = true
        reload()
    }

    fun pause() {
        resumed = false
        polling?.cancel()
        polling = null
    }

    fun reload() {
        val user = state.value.userId ?: return
        if (state.value.busy) return
        if (state.value.attempt?.purchaseId != null) {
            poll()
            return
        }
        runAction(R.string.ticket_purchase_load_error) {
            val attempt = attempts.read(user, eventId)
            currentCoroutineContext().ensureActive()
            mutableState.update {
                it.copy(attempt = attempt, quantity = attempt?.quantity ?: it.quantity)
            }
            when {
                attempt?.purchaseId != null -> poll()
                attempt == null -> loadSettings()
            }
        }
    }

    fun selectQuantity(quantity: Int) {
        val current = state.value
        if (current.busy || current.attempt != null || quantity !in 1..current.maxQuantity) return
        mutableState.update { it.copy(quantity = quantity, error = null) }
    }

    fun reserve() {
        val current = state.value
        val user = current.userId ?: return
        if (current.busy || current.attempt?.purchaseId != null) return
        if (
            current.attempt == null &&
                (current.settings?.salesOpen != true || current.quantity !in 1..current.maxQuantity)
        )
            return

        runAction(R.string.ticket_purchase_create_error) {
            val attempt = current.attempt ?: PurchaseAttempt(UUID.randomUUID(), current.quantity)
            attempts.write(user, eventId, attempt)
            currentCoroutineContext().ensureActive()
            mutableState.update { it.copy(attempt = attempt) }
            val purchase =
                try {
                    repository.createPurchase(eventId, attempt)
                } catch (error: PurchaseRequestException) {
                    if (
                        error.code in
                            setOf(
                                "tickets_sold_out",
                                "sales_closed",
                                "event_is_free",
                                "payment_provider_error",
                            ) || error.status == 422
                    ) {
                        attempts.write(user, eventId, null)
                        currentCoroutineContext().ensureActive()
                        mutableState.update { it.copy(attempt = null) }
                        try {
                            loadSettings()
                        } catch (_: IOException) {
                            currentCoroutineContext().ensureActive()
                            mutableState.update { it.copy(settings = null) }
                        }
                    }
                    throw error
                }
            val saved = attempt.copy(purchaseId = purchase.id)
            // If saving the ID fails, the original key can still recover the purchase.
            currentCoroutineContext().ensureActive()
            mutableState.update { it.copy(attempt = saved, purchase = purchase) }
            attempts.write(user, eventId, saved)
            if (purchase.status == PurchaseStatus.pending) poll()
        }
    }

    fun startNew() {
        val current = state.value
        val user = current.userId ?: return
        if (current.purchase == null || current.purchase.status == PurchaseStatus.pending) return
        runAction(R.string.ticket_purchase_load_error) {
            attempts.write(user, eventId, null)
            currentCoroutineContext().ensureActive()
            mutableState.update {
                it.copy(attempt = null, purchase = null, settings = null, quantity = 1)
            }
            loadSettings()
        }
    }

    private suspend fun loadSettings() {
        val settings = repository.getSettings(eventId)
        currentCoroutineContext().ensureActive()
        mutableState.update {
            it.copy(
                settings = settings,
                quantity = it.quantity.coerceAtMost(settings.available.coerceAtLeast(1)),
            )
        }
    }

    private fun poll() {
        val id = state.value.attempt?.purchaseId ?: return
        if (!resumed || polling?.isActive == true) return
        mutableState.update { it.copy(error = null) }
        polling =
            viewModelScope.launch {
                try {
                    do {
                        val purchase = repository.getPurchase(eventId, id)
                        currentCoroutineContext().ensureActive()
                        mutableState.update { it.copy(purchase = purchase) }
                        if (purchase.status != PurchaseStatus.pending) break
                        delay(2_000)
                    } while (true)
                } catch (error: IOException) {
                    currentCoroutineContext().ensureActive()
                    showError(error, R.string.ticket_purchase_status_error)
                }
            }
    }

    private fun runAction(@StringRes fallback: Int, work: suspend () -> Unit) {
        if (state.value.busy) return
        mutableState.update { it.copy(busy = true, error = null) }
        action =
            viewModelScope.launch {
                try {
                    work()
                } catch (error: IOException) {
                    currentCoroutineContext().ensureActive()
                    showError(error, fallback)
                } finally {
                    currentCoroutineContext().ensureActive()
                    mutableState.update { it.copy(busy = false) }
                }
            }
    }

    private fun showError(error: IOException, @StringRes fallback: Int) {
        val failure = error as? PurchaseRequestException
        val message =
            when {
                failure?.status == 401 -> R.string.ticket_purchase_sign_in
                failure?.code == "tickets_sold_out" -> R.string.ticket_purchase_sold_out
                failure?.code == "sales_closed" || failure?.code == "event_is_free" ->
                    R.string.ticket_purchase_closed
                failure?.code == "purchase_not_found" -> R.string.ticket_purchase_not_found
                failure?.code == "ticket_settings_not_found" -> R.string.ticket_purchase_not_configured
                failure?.code == "event_not_found" -> R.string.ticket_purchase_event_unavailable
                failure?.code == "payment_provider_error" -> R.string.ticket_purchase_payment_error
                failure?.status == 502 && fallback == R.string.ticket_purchase_create_error ->
                    R.string.ticket_purchase_payment_error
                failure != null && failure.status >= 500 && fallback == R.string.ticket_purchase_create_error ->
                    R.string.ticket_purchase_issue_error
                failure != null && failure.status >= 500 -> R.string.ticket_purchase_service_error
                else -> fallback
            }
        mutableState.update { it.copy(error = message) }
    }
}
