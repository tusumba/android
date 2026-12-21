package com.example.tusumba.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.tusumba.R
import com.example.tusumba.data.auth.AuthUser
import com.example.tusumba.data.auth.GlobalRole

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    user: AuthUser?,
    onBackClick: () -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onMyRegistrations: (() -> Unit)? = null,
    isSigningOut: Boolean = false,
    onMyApplications: (() -> Unit)? = null,
    onNotificationPreferences: (() -> Unit)? = null,
    notificationSettings: (@Composable () -> Unit)? = null,
    onTeamInvitations: (() -> Unit)? = null,
    onFriends: (() -> Unit)? = null,
    onMyComplaints: (() -> Unit)? = null,
    onMyTickets: (() -> Unit)? = null,
    onModeration: (() -> Unit)? = null,
    onMyObjects: (() -> Unit)? = null,
    bottomBar: @Composable () -> Unit = {},
) {
    BackHandler(enabled = isSigningOut) {}
    Scaffold(
        bottomBar = bottomBar,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.profile_title)) },
                navigationIcon = {
                    IconButton(onClick = onBackClick, enabled = !isSigningOut) {
                        Icon(Icons.Default.ArrowBack, stringResource(R.string.auth_back))
                    }
                },
                windowInsets = WindowInsets(0, 0, 0, 0),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding)
                .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp)
                .widthIn(max = 480.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (user == null) {
                Text(stringResource(R.string.profile_guest), style = MaterialTheme.typography.bodyLarge)
                Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.auth_sign_in))
                }
            } else {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Box(
                            modifier = Modifier.size(60.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                user.nickname.take(1).uppercase(),
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(user.nickname, Modifier.semantics { heading() },
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer)
                            Text(user.email, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer)
                            val role = when (user.globalRole) {
                                GlobalRole.USER -> R.string.profile_role_user
                                GlobalRole.MODERATOR -> R.string.profile_role_moderator
                            }
                            Text(stringResource(role), style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }
                }

                val items = buildList {
                    if (user.globalRole == GlobalRole.MODERATOR && onModeration != null) add(ProfileAction("Модерация", Icons.Default.Check, onModeration))
                    if (onMyRegistrations != null) add(ProfileAction(stringResource(R.string.my_registrations_title), Icons.Default.DateRange, onMyRegistrations))
                    if (onMyTickets != null) add(ProfileAction(stringResource(R.string.my_tickets_title), Icons.Default.Star, onMyTickets))
                    if (onTeamInvitations != null) add(ProfileAction(stringResource(R.string.team_my_invites), Icons.Default.Email, onTeamInvitations))
                    if (onMyApplications != null) add(ProfileAction("Мои заявки", Icons.Default.List, onMyApplications))
                    if (onMyObjects != null) add(ProfileAction("Мои секции и мероприятия", Icons.Default.List, onMyObjects))
                    if (onFriends != null) add(ProfileAction(stringResource(R.string.friends_title), Icons.Default.Person, onFriends))
                    if (onNotificationPreferences != null) add(ProfileAction(stringResource(R.string.notification_preferences_title), Icons.Default.Settings, onNotificationPreferences))
                    if (onMyComplaints != null) add(ProfileAction(stringResource(R.string.complaints_title), Icons.Default.Warning, onMyComplaints))
                }
                if (items.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column {
                            items.forEachIndexed { index, item ->
                                ProfileActionRow(item, enabled = !isSigningOut)
                                if (index < items.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 64.dp, end = 16.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                notificationSettings?.invoke()
                OutlinedButton(
                    onClick = onSignOut,
                    enabled = !isSigningOut,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Icon(Icons.Default.ExitToApp, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        stringResource(if (isSigningOut) R.string.profile_signing_out else R.string.profile_sign_out),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    )
                }
            }
        }
    }
}

private data class ProfileAction(val title: String, val icon: ImageVector, val onClick: () -> Unit)

@Composable
private fun ProfileActionRow(action: ProfileAction, enabled: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = action.onClick)
            .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(action.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(action.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Icon(Icons.Default.KeyboardArrowRight, contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
