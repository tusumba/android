package com.example.tusumba.ui.navigation

import androidx.navigation.NavHostController
import com.example.tusumba.notifications.PushDestination

internal fun NavHostController.openPushDestination(destination: PushDestination) {
    val (screen, argument, id) = when (destination) {
        is PushDestination.Event -> Triple(Screen.EventDetail, "eventId", destination.id)
        is PushDestination.Registration -> Triple(Screen.RegistrationDetail, "registrationId", destination.id)
        is PushDestination.Ticket -> Triple(Screen.TicketDetail, "ticketId", destination.id)
    }
    val current = currentBackStackEntry
    if (current?.destination?.route == screen.route && current.arguments?.getString(argument) == id.toString()) return

    // A different ID must get its own back stack entry and ViewModel.
    when (destination) {
        is PushDestination.Event -> navigate(Screen.EventDetail.createRoute(id.toString()))
        is PushDestination.Registration -> navigate(Screen.RegistrationDetail.createRoute(id.toString()))
        is PushDestination.Ticket -> navigate(Screen.TicketDetail.createRoute(id.toString()))
    }
}
