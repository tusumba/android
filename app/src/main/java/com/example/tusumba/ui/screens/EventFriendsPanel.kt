package com.example.tusumba.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.tusumba.R
import com.example.tusumba.data.events.EventFriend
import com.example.tusumba.data.events.FriendInvitationResult
import java.util.UUID

@Composable
internal fun EventFriendsPanel(
    state: EventDetailContent.Loaded,
    isAuthenticated: Boolean,
    onSignIn: () -> Unit,
    onInviteFriend: (UUID) -> Unit,
) {
    var choosingFriend by
        rememberSaveable(state.event.id, state.accountId) { mutableStateOf(false) }

    OutlinedCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.event_friends),
                Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            if (!isAuthenticated) {
                OutlinedButton(onClick = onSignIn) {
                    Text(stringResource(R.string.event_friend_sign_in))
                }
            } else {
                val attending =
                    state.friends.mapNotNull { friend ->
                        friend.status?.let { friend.nickname to it }
                    }
                if (state.friendsLoadFailed) {
                    Text(stringResource(R.string.event_friends_load_error))
                } else if (state.friendStatusesUnavailable) {
                    Text(stringResource(R.string.event_friend_statuses_unavailable))
                } else if (attending.isEmpty()) {
                    Text(stringResource(R.string.event_friends_empty))
                } else {
                    attending.forEach { (nickname, status) ->
                        Text(
                            stringResource(
                                R.string.event_friend_status,
                                nickname,
                                stringResource(status.label()),
                            )
                        )
                    }
                }
                OutlinedButton(
                    onClick = { choosingFriend = true },
                    enabled = state.friends.isNotEmpty() && !state.invitingFriend,
                ) {
                    Text(stringResource(R.string.event_friend_invite))
                }
                state.friendInvitationResult?.let { result ->
                    val message =
                        when (result) {
                            FriendInvitationResult.Sent -> R.string.event_friend_invited
                            FriendInvitationResult.AlreadySent ->
                                R.string.event_friend_invitation_duplicate
                            FriendInvitationResult.Failed -> R.string.event_friend_invitation_error
                            FriendInvitationResult.Unavailable -> R.string.event_friend_invitation_unavailable
                        }
                    Text(
                        stringResource(message),
                        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color =
                            if (result == FriendInvitationResult.Failed || result == FriendInvitationResult.Unavailable)
                                MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    if (isAuthenticated && choosingFriend && state.friends.isNotEmpty()) {
        ChooseFriendDialog(
            friends = state.friends,
            onDismiss = { choosingFriend = false },
            onInvite = { friendId ->
                choosingFriend = false
                onInviteFriend(friendId)
            },
        )
    }
}

@Composable
private fun ChooseFriendDialog(
    friends: List<EventFriend>,
    onDismiss: () -> Unit,
    onInvite: (UUID) -> Unit,
) {
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = friends.firstOrNull { it.id.toString() == selectedId }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.event_friend_invite)) },
        text = {
            Column(
                Modifier.heightIn(max = 288.dp)
                    .verticalScroll(rememberScrollState())
                    .selectableGroup()
            ) {
                friends.forEach { friend ->
                    val isSelected = friend.id == selected?.id
                    Row(
                        Modifier.fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(
                                selected = isSelected,
                                role = Role.RadioButton,
                                onClick = { selectedId = friend.id.toString() },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = isSelected, onClick = null)
                        Text(friend.nickname, Modifier.padding(start = 12.dp))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { selected?.let { onInvite(it.id) } },
                enabled = selected != null,
            ) {
                Text(stringResource(R.string.event_friend_send_invitation))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.event_friend_cancel_invitation))
            }
        },
    )
}
