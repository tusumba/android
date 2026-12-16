package com.example.tusumba.notifications

import android.content.Intent
import android.os.Bundle
import java.util.UUID

sealed interface PushDestination {
    data class Event(val id: UUID) : PushDestination
    data class Registration(val id: UUID) : PushDestination
    data class Ticket(val id: UUID) : PushDestination

    fun toExtras(): Bundle = Bundle().apply {
        when (val destination = this@PushDestination) {
            is Event -> putString(EventId, destination.id.toString())
            is Registration -> putString(RegistrationId, destination.id.toString())
            is Ticket -> putString(TicketId, destination.id.toString())
        }
    }

    companion object {
        private const val EventId = "event_id"
        private const val RegistrationId = "registration_id"
        private const val TicketId = "ticket_id"

        fun from(data: Map<String, String>): PushDestination? {
            validId(data[TicketId])?.let { return Ticket(it) }
            validId(data[RegistrationId])?.let { return Registration(it) }
            validId(data[EventId])?.let { return Event(it) }
            return null
        }

        fun from(intent: Intent): PushDestination? = from(intent.extras)

        fun from(extras: Bundle?): PushDestination? = from(
            listOf(EventId, RegistrationId, TicketId).mapNotNull { key ->
                extras?.getString(key)?.let { key to it }
            }.toMap()
        )

        private fun validId(value: String?): UUID? = value?.let {
            runCatching { UUID.fromString(it) }.getOrNull()?.takeIf { id ->
                id.toString().equals(value, ignoreCase = true)
            }
        }
    }
}
