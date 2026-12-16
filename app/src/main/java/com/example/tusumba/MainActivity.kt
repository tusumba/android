package com.example.tusumba

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.tusumba.ui.auth.authColorScheme
import com.example.tusumba.ui.catalog.catalogColorScheme
import com.example.tusumba.ui.navigation.AppNavigation
import com.example.tusumba.ui.navigation.Screen
import com.example.tusumba.ui.theme.TusumbaTheme
import com.example.tusumba.notifications.PushDestination
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private var notificationDestination by mutableStateOf<PushDestination?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        notificationDestination = if (savedInstanceState == null) PushDestination.from(intent)
            else PushDestination.from(savedInstanceState.getBundle(PendingNotification))
        enableEdgeToEdge()
        setContent {
            TusumbaTheme {
                val navController = rememberNavController()
                val route = navController.currentBackStackEntryAsState().value?.destination?.route
                val background = when (route) {
                    Screen.SignIn.route, Screen.Registration.route -> authColorScheme().background
                    Screen.Clubs.route, Screen.ClubDetail.route,
                    Screen.ClubEdit.route,
                    Screen.EventDetail.route, Screen.MyRegistrations.route,
                    Screen.RegistrationDetail.route, Screen.TicketDetail.route,
                    Screen.NotificationPreferences.route -> catalogColorScheme().surface
                    else -> MaterialTheme.colorScheme.background
                }
                Scaffold(
                    modifier = Modifier.fillMaxSize(),
                    containerColor = background
                ) { innerPadding ->
                    AppNavigation(
                        navController = navController,
                        notificationDestination = notificationDestination,
                        onNotificationHandled = { notificationDestination = null },
                        modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        PushDestination.from(intent)?.let { notificationDestination = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        notificationDestination?.let { outState.putBundle(PendingNotification, it.toExtras()) }
        super.onSaveInstanceState(outState)
    }

    private companion object {
        const val PendingNotification = "pending_notification"
    }
}
