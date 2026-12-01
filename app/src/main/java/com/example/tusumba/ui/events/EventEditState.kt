package com.example.tusumba.ui.events

import com.example.tusumba.R
import com.example.tusumba.data.events.model.EventDetail
import com.example.tusumba.data.events.model.EventStatus
import com.example.tusumba.data.events.model.EventUpdate
import com.example.tusumba.data.events.model.Money
import com.example.tusumba.data.photos.CoverPhoto
import java.math.BigDecimal
import java.time.LocalDate

internal data class EventEditDraft(
    val title: String,
    val description: String,
    val date: LocalDate,
    val place: String,
    val isFree: Boolean,
    val price: String,
    val status: EventStatus,
) {
    private val priceAmount: Int?
        get() {
            val input = price.trim()
            if (!PricePattern.matches(input)) return null
            return input.replace(',', '.').toBigDecimal().movePointRight(2).longValueExact()
                .takeIf { it in 1..Int.MAX_VALUE.toLong() }?.toInt()
        }

    fun validationErrors(original: EventDetail, today: LocalDate): Map<EventEditField, Int> = buildMap {
        textError(title, 255, R.string.event_edit_required)?.let { put(EventEditField.Title, it) }
        textError(description, 1000, R.string.event_edit_required)?.let { put(EventEditField.Description, it) }
        textError(place, 500, R.string.event_edit_place_required)?.let { put(EventEditField.Place, it) }
        if (date != original.date && date.isBefore(today)) {
            put(EventEditField.Date, R.string.event_edit_date_past)
        }
        if (!isFree && priceAmount == null) {
            put(EventEditField.Price, R.string.event_edit_price_invalid)
        }
    }

    fun changes(original: EventDetail): EventUpdate? {
        val update = EventUpdate(
            title = title.trim().takeIf { it != original.title.trim() },
            description = description.trim().takeIf { it != original.description.trim() },
            date = date.takeIf { it != original.date },
            placeAddress = place.trim().takeIf { it != original.placeAddress.trim() },
            isFree = isFree.takeIf { it != original.isFree },
            price = priceAmount?.takeIf { !isFree && (original.isFree || it != original.price?.amount) }
                ?.let { Money(it, Money.Currency.RUB) },
            status = status.takeIf { it != original.status },
        )
        return update.takeUnless { it == EventUpdate() }
    }

    private fun textError(value: String, limit: Int, required: Int): Int? {
        val text = value.trim()
        return when {
            text.isEmpty() -> required
            text.codePointCount(0, text.length) > limit -> R.string.event_edit_too_long
            else -> null
        }
    }

    companion object {
        private val PricePattern = Regex("[0-9]{1,8}([.,][0-9]{1,2})?")

        fun from(event: EventDetail) = EventEditDraft(
            title = event.title,
            description = event.description,
            date = event.date,
            place = event.placeAddress,
            isFree = event.isFree,
            price = event.price?.takeUnless { event.isFree }
                ?.let { BigDecimal.valueOf(it.amount.toLong(), 2).stripTrailingZeros().toPlainString().replace('.', ',') }
                .orEmpty(),
            status = event.status,
        )
    }
}

internal enum class EventEditField { Title, Description, Date, Place, Price }

internal sealed interface EventPhotoChange {
    data object Keep : EventPhotoChange
    data object Delete : EventPhotoChange
    data class Replace(val photo: CoverPhoto) : EventPhotoChange
}

internal sealed interface EventEditContent {
    data object Loading : EventEditContent
    data object Error : EventEditContent
    data object Forbidden : EventEditContent
    data object SignInRequired : EventEditContent
    data object Unavailable : EventEditContent

    data class Editing(
        val event: EventDetail,
        val draft: EventEditDraft = EventEditDraft.from(event),
        val photo: EventPhotoChange = EventPhotoChange.Keep,
        val readingPhoto: Boolean = false,
        val saving: Boolean = false,
        val fieldErrors: Map<EventEditField, Int> = emptyMap(),
        val error: Int? = null,
        val serverError: String? = null,
    ) : EventEditContent {
        val dirty: Boolean get() = draft != EventEditDraft.from(event) || photo != EventPhotoChange.Keep
    }
}
