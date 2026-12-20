package com.example.tusumba.ui.tickets

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.R
import com.example.tusumba.data.events.EventEditApiException
import com.example.tusumba.data.events.EventEditingRepository
import com.example.tusumba.data.ticketing.TicketSettingsException
import com.example.tusumba.data.ticketing.TicketSettingsRepository
import com.example.tusumba.data.ticketing.canManageTicketSales
import com.example.tusumba.data.ticketing.model.Money
import com.example.tusumba.data.ticketing.model.TicketSettings
import com.example.tusumba.data.ticketing.model.TicketSettingsRequest
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.math.BigDecimal
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private val PricePattern = Regex("[0-9]+([.,][0-9]{1,2})?")

internal sealed interface TicketSettingsState {
    data object Loading : TicketSettingsState
    data object Saved : TicketSettingsState
    data class LoadError(val message: Int, val retry: Boolean = false) : TicketSettingsState

    data class Form(
        val settings: TicketSettings?,
        val price: String = settings?.let {
            BigDecimal.valueOf(it.price.amount.toLong(), 2).stripTrailingZeros()
                .toPlainString().replace('.', ',')
        }.orEmpty(),
        val quantity: String = settings?.quantity?.toString().orEmpty(),
        val salesOpen: Boolean = settings?.salesOpen ?: false,
        val saving: Boolean = false,
        val priceError: Int? = null,
        val quantityError: Int? = null,
        val saveError: Int? = null,
        val validationMessage: String? = null,
    ) : TicketSettingsState {
        val allocated: Int get() = settings?.let { it.quantity - it.available } ?: 0
    }
}

@HiltViewModel
internal class TicketSettingsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val events: EventEditingRepository,
    private val repository: TicketSettingsRepository,
) : ViewModel() {
    private val eventId = savedState.get<String>("eventId")?.let {
        runCatching { UUID.fromString(it) }.getOrNull()
    }
    private val mutableState = MutableStateFlow<TicketSettingsState>(TicketSettingsState.Loading)
    val state = mutableState.asStateFlow()

    init {
        load()
    }

    fun retry() {
        if ((state.value as? TicketSettingsState.LoadError)?.retry == true) load()
    }

    private fun load() {
        val id = eventId
        if (id == null) {
            mutableState.value = TicketSettingsState.LoadError(R.string.event_detail_unavailable)
            return
        }
        mutableState.value = TicketSettingsState.Loading
        viewModelScope.launch {
            mutableState.value = try {
                val event = events.getEvent(id)
                when {
                    !event.canManageTicketSales -> TicketSettingsState.LoadError(R.string.ticket_settings_forbidden)
                    event.isFree -> TicketSettingsState.LoadError(R.string.ticket_settings_free_event)
                    else -> TicketSettingsState.Form(repository.load(id))
                }
            } catch (error: IOException) {
                val status = when (error) {
                    is TicketSettingsException -> error.status
                    is EventEditApiException -> error.statusCode
                    else -> null
                }
                when {
                    status == 401 -> TicketSettingsState.LoadError(R.string.ticket_settings_sign_in)
                    status == 403 -> TicketSettingsState.LoadError(R.string.ticket_settings_forbidden)
                    status == 404 && (error !is TicketSettingsException ||
                        error.error?.error?.code == "event_not_found") ->
                        TicketSettingsState.LoadError(R.string.event_detail_unavailable)
                    else -> TicketSettingsState.LoadError(R.string.ticket_settings_load_error, retry = true)
                }
            } catch (_: IllegalArgumentException) {
                TicketSettingsState.LoadError(R.string.ticket_settings_load_error, retry = true)
            }
        }
    }

    fun changePrice(value: String) = edit { copy(price = value, priceError = null) }

    fun changeQuantity(value: String) = edit { copy(quantity = value, quantityError = null) }

    fun changeSalesOpen(value: Boolean) = edit { copy(salesOpen = value) }

    private fun edit(update: TicketSettingsState.Form.() -> TicketSettingsState.Form) {
        val form = state.value as? TicketSettingsState.Form ?: return
        if (!form.saving) mutableState.value = form.update().copy(saveError = null, validationMessage = null)
    }

    fun save() {
        val id = eventId ?: return
        val form = state.value as? TicketSettingsState.Form ?: return
        if (form.saving) return

        val priceInput = form.price.trim()
        val amount = priceInput.takeIf(PricePattern::matches)?.replace(',', '.')?.toBigDecimal()
            ?.movePointRight(2)?.toPlainString()?.toIntOrNull()
        val quantity = form.quantity.trim().toIntOrNull()
        val priceError = when {
            amount != null -> null
            priceInput.startsWith('-') -> R.string.ticket_settings_invalid_price
            else -> R.string.ticket_settings_price_format
        }
        val quantityError = R.string.ticket_settings_invalid_quantity.takeIf { quantity == null || quantity <= 0 }
        val checked = form.copy(
            priceError = priceError, quantityError = quantityError, saveError = null, validationMessage = null,
        )
        if (amount == null || quantity == null || quantityError != null) {
            mutableState.value = checked
            return
        }

        val request = TicketSettingsRequest(
            price = Money(amount, Money.Currency.RUB),
            quantity = quantity,
            salesOpen = form.salesOpen,
        )
        mutableState.value = checked.copy(saving = true)
        viewModelScope.launch {
            mutableState.value = try {
                repository.save(id, request)
                TicketSettingsState.Saved
            } catch (error: TicketSettingsException) {
                checked.withServerError(error)
            } catch (_: IOException) {
                checked.copy(saveError = R.string.ticket_settings_save_error)
            } catch (_: IllegalArgumentException) {
                checked.copy(saveError = R.string.ticket_settings_save_error)
            }
        }
    }

    private fun TicketSettingsState.Form.withServerError(failure: TicketSettingsException): TicketSettingsState.Form {
        val error = failure.error?.error
        return when {
            failure.status == 401 -> copy(saveError = R.string.ticket_settings_sign_in)
            failure.status == 403 -> copy(saveError = R.string.ticket_settings_forbidden)
            error?.code == "quantity_below_sold" -> copy(quantityError = R.string.ticket_settings_below_sold)
            error?.code == "event_is_free" -> copy(saveError = R.string.ticket_settings_free_event)
            error?.code == "event_has_registrations" -> copy(saveError = R.string.ticket_settings_has_registrations)
            error?.code == "event_not_found" -> copy(saveError = R.string.event_detail_unavailable)
            failure.status == 422 -> {
                val fields = error?.details.orEmpty().map { it.field }
                val priceInvalid = fields.any { it == "price.amount" || it == "price" }
                val quantityInvalid = "quantity" in fields
                val message = error?.message?.takeIf { !priceInvalid && !quantityInvalid && it.isNotBlank() }
                copy(
                    priceError = R.string.ticket_settings_invalid_price.takeIf { priceInvalid },
                    quantityError = R.string.ticket_settings_invalid_quantity.takeIf { quantityInvalid },
                    validationMessage = message,
                    saveError = R.string.ticket_settings_save_error.takeIf { !priceInvalid && !quantityInvalid && message == null },
                )
            }
            else -> copy(saveError = R.string.ticket_settings_save_error)
        }
    }
}
