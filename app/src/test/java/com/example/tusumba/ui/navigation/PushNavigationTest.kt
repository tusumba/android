package com.example.tusumba.ui.navigation

import android.content.Intent
import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.tusumba.notifications.PushDestination
import java.util.UUID
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PushNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun coldStartAndLaterTapsOpenExactTargetsWithoutReusingAnEntryForAnotherId() {
        lateinit var navController: NavHostController
        val first = UUID.fromString("550e8400-e29b-41d4-a716-446655440000")
        val second = UUID.fromString("550e8400-e29b-41d4-a716-446655440001")
        compose.setContent {
            navController = rememberNavController()
            NavHost(navController, startDestination = Screen.Catalog.route) {
                composable(Screen.Catalog.route) { Text("Каталог") }
                composable(Screen.EventDetail.route) { Text("Событие ${it.arguments?.getString("eventId")}") }
                composable(Screen.RegistrationDetail.route) { Text("Запись ${it.arguments?.getString("registrationId")}") }
                composable(Screen.TicketDetail.route) { Text("Билет ${it.arguments?.getString("ticketId")}") }
            }
        }

        compose.runOnIdle {
            val extras = Intent().putExtra("event_id", first.toString())
            navController.openPushDestination(requireNotNull(PushDestination.from(extras)))
        }
        compose.onNodeWithText("Событие $first").assertExists()
        compose.runOnIdle {
            val firstEntry = navController.currentBackStackEntry
            navController.openPushDestination(PushDestination.Event(first))
            assertSame(firstEntry, navController.currentBackStackEntry)
            navController.openPushDestination(PushDestination.Event(second))
            assertNotSame(firstEntry, navController.currentBackStackEntry)
        }
        compose.onNodeWithText("Событие $second").assertExists()

        compose.runOnIdle { navController.openPushDestination(PushDestination.Registration(first)) }
        compose.onNodeWithText("Запись $first").assertExists()
        compose.runOnIdle { navController.openPushDestination(PushDestination.Ticket(second)) }
        compose.onNodeWithText("Билет $second").assertExists()
    }
}
