package com.example.tusumba.ui.navigation

import android.net.Uri
import com.example.tusumba.ui.applications.ApplicationsScreen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.example.tusumba.ui.auth.AuthScreen
import com.example.tusumba.ui.auth.AuthViewModel
import com.example.tusumba.ui.clubs.ClubDetailScreen
import com.example.tusumba.ui.clubs.ClubsScreen
import com.example.tusumba.ui.clubs.ClubEditScreen
import com.example.tusumba.ui.clubs.ClubStatsScreen
import com.example.tusumba.ui.events.EventEditScreen
import com.example.tusumba.ui.purchases.PurchaseScreen
import com.example.tusumba.ui.registrations.MyRegistrationsScreen
import com.example.tusumba.ui.screens.CatalogScreen
import com.example.tusumba.ui.screens.EventDetailScreen
import com.example.tusumba.ui.screens.ProfileScreen
import com.example.tusumba.ui.team.EventTeamScreen
import com.example.tusumba.ui.team.TeamInvitationsScreen
import com.example.tusumba.ui.tickets.TicketSettingsScreen
import com.example.tusumba.notifications.PushDestination
import com.example.tusumba.ui.notifications.PushNotificationSettings
import com.example.tusumba.ui.notifications.NotificationPreferencesScreen
import com.example.tusumba.ui.notifications.rememberPushNotificationActions
import com.example.tusumba.ui.participants.EventParticipantsScreen
import com.example.tusumba.ui.sales.EventSalesScreen
import com.example.tusumba.ui.tickets.MyTicketsScreen
import com.example.tusumba.ui.tickets.NotificationTicketScreen
import com.example.tusumba.ui.friends.FriendsScreen
import com.example.tusumba.ui.catalog.CatalogNavigation
import com.example.tusumba.ui.catalog.CatalogTab
import com.example.tusumba.data.moderation.model.ComplaintTargetType
import com.example.tusumba.ui.complaints.ComplaintsScreen
import java.util.UUID

private const val EventEdited = "eventEdited"

private fun NavHostController.openCatalogTab(tab: CatalogTab) {
    val route = when (tab) {
        CatalogTab.Events -> Screen.Catalog.route
        CatalogTab.Clubs -> Screen.Clubs.route
        CatalogTab.Friends -> Screen.Friends.route
        CatalogTab.Profile -> Screen.Profile.route
    }
    if (currentDestination?.route == route) return
    popBackStack(Screen.Catalog.route, inclusive = false)
    if (tab != CatalogTab.Events) navigate(route) { launchSingleTop = true }
}

@Composable
private fun CatalogTabBar(navController: NavHostController, selected: CatalogTab) {
    CatalogNavigation(
        onProfileClick = { navController.openCatalogTab(CatalogTab.Profile) },
        onClubsClick = { navController.openCatalogTab(CatalogTab.Clubs) },
        onEventsClick = { navController.openCatalogTab(CatalogTab.Events) },
        onFriendsClick = { navController.openCatalogTab(CatalogTab.Friends) },
        selectedTab = selected,
    )
}

sealed class Screen(val route: String) {
    data object Catalog : Screen("catalog")
    data object Clubs : Screen("clubs")
    data object ClubDetail : Screen("club_detail/{clubId}") {
        fun createRoute(clubId: String) = "club_detail/${Uri.encode(clubId)}"
    }
    data object ClubEdit : Screen("club_edit/{clubId}") {
        fun createRoute(clubId: String) = "club_edit/${Uri.encode(clubId)}"
    }
    data object ClubStats : Screen("club_stats/{clubId}") {
        fun createRoute(clubId: String) = "club_stats/${Uri.encode(clubId)}"
    }
    data object EventDetail : Screen("event_detail/{eventId}") {
        fun createRoute(eventId: String) = "event_detail/${Uri.encode(eventId)}"
    }
    data object TicketPurchase : Screen("ticket_purchase/{eventId}") {
        fun createRoute(eventId: String) = "ticket_purchase/${Uri.encode(eventId)}"
    }
data object EventEdit : Screen("event_edit/{eventId}") {
        fun createRoute(eventId: String) = "event_edit/${Uri.encode(eventId)}"
    }
        data object EventParticipants : Screen("event_participants/{eventId}") {
        fun createRoute(eventId: String) = "event_participants/${Uri.encode(eventId)}"
    }
    data object EventTeam : Screen("event_team/{eventId}") {
        fun createRoute(eventId: String) = "event_team/${Uri.encode(eventId)}"
    }
    data object TicketSettings : Screen("ticket_settings/{eventId}") {
        fun createRoute(eventId: String) = "ticket_settings/${Uri.encode(eventId)}"
    }
    data object EventSales : Screen("event_sales/{eventId}") {
        fun createRoute(eventId: String) = "event_sales/${Uri.encode(eventId)}"
    }
    data object TeamInvitations : Screen("team_invitations")
    data object Profile : Screen("profile")
    data object NotificationPreferences : Screen("notification_preferences")
    data object Friends : Screen("friends")
    data object MyRegistrations : Screen("my_registrations")
    data object RegistrationDetail : Screen("my_registration/{registrationId}") {
        fun createRoute(id: String) = "my_registration/${Uri.encode(id)}"
    }
    data object MyTickets : Screen("my_tickets")
    data object TicketDetail : Screen("ticket/{ticketId}") {
        fun createRoute(id: String) = "ticket/${Uri.encode(id)}"
    }
    data object Moderation : Screen("moderation")
    data object MyApplications : Screen("my_applications")
    data object MyObjects : Screen("my_objects")
    data object NewApplication : Screen("new_application")
    data object MyComplaints : Screen("my_complaints")
    data object NewComplaint : Screen("new_complaint/{targetType}/{targetId}?targetTitle={targetTitle}") {
        fun createRoute(type: ComplaintTargetType, id: String, title: String): String =
            "new_complaint/${type.value}/${Uri.encode(id)}?targetTitle=${Uri.encode(title)}"
    }
    data object ComplaintDetail : Screen("complaint/{complaintId}") {
        fun createRoute(id: UUID) = "complaint/$id"
    }
    data object ApplicationDetail : Screen("application/{applicationId}") {
        fun createRoute(id: String) = "application/${Uri.encode(id)}"
    }
    data object SignIn : Screen("sign_in")
    data object Registration : Screen("registration")
}

@Composable
fun AppNavigation(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    notificationDestination: PushDestination? = null,
    onNotificationHandled: () -> Unit = {},
    authViewModel: AuthViewModel = hiltViewModel()
) {
    val notifications = rememberPushNotificationActions(authViewModel.user?.id)
    LaunchedEffect(navController, notificationDestination) {
        val destination = notificationDestination ?: return@LaunchedEffect
        navController.openPushDestination(destination)
        onNotificationHandled()
    }
    LaunchedEffect(navController, authViewModel) {
        authViewModel.signedOut.collect {
            navController.navigate(Screen.SignIn.route) { launchSingleTop = true }
        }
    }
    NavHost(
        navController = navController,
        startDestination = Screen.Catalog.route,
        modifier = modifier
    ) {
        composable(Screen.Catalog.route) {
            CatalogScreen(
                isAuthenticated = authViewModel.user != null,
                onFriendsClick = { navController.navigate(Screen.Friends.route) { launchSingleTop = true } },
                onEventClick = { eventId ->
                    navController.navigate(Screen.EventDetail.createRoute(eventId))
                },
                onProfileClick = {
                    navController.navigate(Screen.Profile.route)
                },
                onClubsClick = {
                    navController.navigate(Screen.Clubs.route) { launchSingleTop = true }
                },
            )
        }
        composable(Screen.Clubs.route) {
            ClubsScreen(
                isAuthenticated = authViewModel.user != null,
                onFriendsClick = { navController.navigate(Screen.Friends.route) { launchSingleTop = true } },
                onClubClick = { clubId -> navController.navigate(Screen.ClubDetail.createRoute(clubId)) },
                onEventsClick = { navController.popBackStack(Screen.Catalog.route, inclusive = false) },
                onProfileClick = { navController.navigate(Screen.Profile.route) },
            )
        }
        composable(Screen.ClubDetail.route) {
            ClubDetailScreen(
                userId = authViewModel.user?.id,
                onEditClick = { clubId -> navController.navigate(Screen.ClubEdit.createRoute(clubId)) },
                onReport = { id, title ->
                    navController.navigate(Screen.NewComplaint.createRoute(ComplaintTargetType.club, id, title))
                },
                onStatsClick = { clubId ->
                    navController.navigate(Screen.ClubStats.createRoute(clubId)) { launchSingleTop = true }
                },
                onBackClick = { navController.popBackStack() },
                onEventClick = { eventId ->
                    navController.navigate(Screen.EventDetail.createRoute(eventId))
                },
            )
        }
        composable(Screen.ClubEdit.route) {
            ClubEditScreen(
                userId = authViewModel.user?.id,
                onCancel = { navController.popBackStack() },
                onSaved = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
            )
        }
        composable(Screen.ClubStats.route) {
            ClubStatsScreen(
                userId = authViewModel.user?.id,
                onBackClick = { navController.popBackStack() },
            )
        }
        composable(Screen.EventDetail.route) { entry ->
            EventDetailScreen(
                userId = authViewModel.user?.id,
                onBackClick = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
                onEditClick = { eventId ->
                    navController.navigate(Screen.EventEdit.createRoute(eventId)) { launchSingleTop = true }
                },
                onTicketSettings = { eventId ->
                    navController.navigate(Screen.TicketSettings.createRoute(eventId)) { launchSingleTop = true }
                },
                consumeEditResult = { entry.savedStateHandle.remove<Boolean>(EventEdited) == true },
                onReport = { id, title ->
                    navController.navigate(Screen.NewComplaint.createRoute(ComplaintTargetType.event, id, title))
                },
                onMyRegistrations = {
                    if (!navController.popBackStack(Screen.MyRegistrations.route, inclusive = false)) {
                        navController.navigate(Screen.MyRegistrations.route)
                    }
                },
                onTeam = { eventId ->
                    navController.navigate(Screen.EventTeam.createRoute(eventId)) { launchSingleTop = true }
                },
                onBuyTickets = { eventId ->
                    navController.navigate(Screen.TicketPurchase.createRoute(eventId)) { launchSingleTop = true }
                },
                onParticipants = { eventId ->
                    navController.navigate(Screen.EventParticipants.createRoute(eventId)) {
                        launchSingleTop = true
                    }
                },
                onSales = { eventId ->
                    navController.navigate(Screen.EventSales.createRoute(eventId)) { launchSingleTop = true }
                },
            )
        }
        composable(Screen.TicketPurchase.route) {
            PurchaseScreen(
                userId = authViewModel.user?.id,
                onBack = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
            )
        }
        composable(Screen.EventTeam.route) {
            EventTeamScreen(
                user = authViewModel.user,
                onBack = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
                onTeamChanged = {
                    navController.previousBackStackEntry?.savedStateHandle?.set(EventEdited, true)
                },
            )
        }
        composable(Screen.TicketSettings.route) {
            TicketSettingsScreen(
                userId = authViewModel.user?.id,
                onClose = { navController.popBackStack() },
            )
        }
        composable(Screen.TeamInvitations.route) {
            TeamInvitationsScreen(
                userId = authViewModel.user?.id,
                onBack = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
            )
        }
        composable(Screen.EventParticipants.route) {
            EventParticipantsScreen(
                userId = authViewModel.user?.id,
                onBackClick = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
            )
        }
        composable(Screen.EventSales.route) {
            EventSalesScreen(
                userId = authViewModel.user?.id,
                onBack = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
            )
        }
        composable(Screen.EventEdit.route) {
            EventEditScreen(
                userId = authViewModel.user?.id,
                onClose = { changed ->
                    if (changed) navController.previousBackStackEntry?.savedStateHandle?.set(EventEdited, true)
                    navController.popBackStack()
                },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
            )
        }
        composable(Screen.Profile.route) {
            ProfileScreen(
                user = authViewModel.user,
                bottomBar = { CatalogTabBar(navController, CatalogTab.Profile) },
                onBackClick = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
                onSignOut = authViewModel::signOut,
                onTeamInvitations = {
                    navController.navigate(Screen.TeamInvitations.route) { launchSingleTop = true }
                },
                onFriends = { navController.navigate(Screen.Friends.route) { launchSingleTop = true } },
                onMyComplaints = { navController.navigate(Screen.MyComplaints.route) { launchSingleTop = true } },
                onModeration = { navController.navigate(Screen.Moderation.route) { launchSingleTop = true } },
                onMyApplications = { navController.navigate(Screen.MyApplications.route) { launchSingleTop = true } },
                onMyObjects = { navController.navigate(Screen.MyObjects.route) { launchSingleTop = true } },
                isSigningOut = authViewModel.isSigningOut,
                onMyTickets = { navController.navigate(Screen.MyTickets.route) { launchSingleTop = true } },
                onNotificationPreferences = {
                    navController.navigate(Screen.NotificationPreferences.route) { launchSingleTop = true }
                },
                onMyRegistrations = {
                    navController.navigate(Screen.MyRegistrations.route) { launchSingleTop = true }
                },
            )
        }
        composable(Screen.NotificationPreferences.route) {
            NotificationPreferencesScreen(
                userId = authViewModel.user?.id,
                onBackClick = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
                deviceSettings = { PushNotificationSettings(notifications, enabled = !authViewModel.isSigningOut) },
            )
        }
        listOf(Screen.MyRegistrations, Screen.RegistrationDetail).forEach { screen ->
            composable(screen.route) {
                MyRegistrationsScreen(
                    userId = authViewModel.user?.id,
                    onBackClick = { navController.popBackStack() },
                    onEventClick = { eventId -> navController.navigate(Screen.EventDetail.createRoute(eventId)) },
                    onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
                )
            }
        }
        composable(Screen.Friends.route) {
            FriendsScreen(
                userId = authViewModel.user?.id,
                bottomBar = { CatalogTabBar(navController, CatalogTab.Friends) },
                onBackClick = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
            )
        }
        composable(Screen.MyTickets.route) {
            MyTicketsScreen(
                onEvent = { id -> navController.navigate(Screen.EventDetail.createRoute(id)) },
                userId = authViewModel.user?.id,
                onBack = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
                onTicket = { id ->
                    navController.navigate(Screen.TicketDetail.createRoute(id)) { launchSingleTop = true }
                },
            )
        }
        composable(Screen.TicketDetail.route) {
            NotificationTicketScreen(
                userId = authViewModel.user?.id,
                onBackClick = { navController.popBackStack() },
                onEventClick = { eventId -> navController.navigate(Screen.EventDetail.createRoute(eventId)) },
                onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
            )
        }
        listOf(Screen.MyComplaints, Screen.NewComplaint, Screen.ComplaintDetail).forEach { screen ->
            composable(screen.route) {
                ComplaintsScreen(
                    userId = authViewModel.user?.id,
                    onBack = { navController.popBackStack() },
                    onSignIn = { navController.navigate(Screen.SignIn.route) { launchSingleTop = true } },
                    onComplaint = { id -> navController.navigate(Screen.ComplaintDetail.createRoute(id)) },
                    onSubmitted = { id ->
                        navController.navigate(Screen.MyComplaints.route) {
                            popUpTo(Screen.NewComplaint.route) { inclusive = true }
                        }
                        navController.navigate(Screen.ComplaintDetail.createRoute(id))
                    },
                    onMyComplaints = {
                        navController.navigate(Screen.MyComplaints.route) {
                            popUpTo(Screen.NewComplaint.route) { inclusive = true }
                        }
                    },
                    onOpenTarget = { type, id ->
                        val route = when (type) {
                            ComplaintTargetType.event -> Screen.EventDetail.createRoute(id.toString())
                            ComplaintTargetType.club -> Screen.ClubDetail.createRoute(id.toString())
                        }
                        navController.navigate(route)
                    },
                )
            }
        }
        composable(Screen.Moderation.route) {
            if (authViewModel.user?.globalRole == com.example.tusumba.data.auth.GlobalRole.MODERATOR) {
                com.example.tusumba.ui.moderation.ModerationScreen(
                    onBack = { navController.popBackStack() },
                    onObject = { id, event -> navController.navigate(if (event) Screen.EventDetail.createRoute(id) else Screen.ClubDetail.createRoute(id)) },
                )
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }
        composable(Screen.MyObjects.route) {
            com.example.tusumba.ui.objects.MyObjectsScreen(
                userId = authViewModel.user?.id,
                onBack = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) },
                onOpen = { id, event -> navController.navigate(
                    if (event) Screen.EventDetail.createRoute(id) else Screen.ClubDetail.createRoute(id)) },
            )
        }
        composable(Screen.MyApplications.route) {
            ApplicationsScreen(userId = authViewModel.user?.id,
                onBack = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) },
                onCreate = { navController.navigate(Screen.NewApplication.route) },
                onApplication = { navController.navigate(Screen.ApplicationDetail.createRoute(it)) })
        }
        composable(Screen.NewApplication.route) {
            ApplicationsScreen(userId = authViewModel.user?.id, mode = "form",
                onBack = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) },
                onApplication = { id ->
                    navController.navigate(Screen.ApplicationDetail.createRoute(id)) {
                        popUpTo(Screen.NewApplication.route) { inclusive = true }
                    }
                })
        }
        composable(Screen.ApplicationDetail.route) { entry ->
            ApplicationsScreen(userId = authViewModel.user?.id, mode = "detail",
                applicationId = entry.arguments?.getString("applicationId"),
                onBack = { navController.popBackStack() },
                onSignIn = { navController.navigate(Screen.SignIn.route) },
                onObject = { id, event -> navController.navigate(
                    if (event) Screen.EventDetail.createRoute(id) else Screen.ClubDetail.createRoute(id)) })
        }
        composable(Screen.SignIn.route) {
            AuthScreen(
                isRegistration = false,
                onBackClick = { navController.popBackStack() },
                onSwitchMode = {
                    navController.navigate(Screen.Registration.route) { launchSingleTop = true }
                },
                onAuthenticate = { form -> authViewModel.signIn(form.login, form.password) },
                onAuthenticated = { navController.popBackStack() }
            )
        }
        composable(Screen.Registration.route) {
            AuthScreen(
                isRegistration = true,
                onBackClick = { navController.popBackStack() },
                onSwitchMode = { navController.popBackStack() },
                onAuthenticate = { form ->
                    authViewModel.register(form.login, form.password, form.nickname)
                },
                onAuthenticated = { navController.popBackStack(Screen.SignIn.route, inclusive = true) }
            )
        }
    }
}
