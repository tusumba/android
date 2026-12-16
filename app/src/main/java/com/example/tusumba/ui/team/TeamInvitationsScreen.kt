package com.example.tusumba.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.R

@Composable
internal fun TeamInvitationsScreen(userId: String?, onBack: () -> Unit, onSignIn: () -> Unit) {
    if (userId == null) {
        TeamSignIn(R.string.team_my_invites, onBack, onSignIn)
        return
    }
    val viewModel: TeamInvitationsViewModel = hiltViewModel(key = userId)
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.load()
        onPauseOrDispose {}
    }

    val snackbar = remember(viewModel) { SnackbarHostState() }
    TeamSnackbar(state.message, snackbar, viewModel::clearMessage)
    TeamScaffold(R.string.team_my_invites, onBack, snackbar) { padding ->
        val error = state.loadError
        val invitations = state.invitations.orEmpty()
        when {
            state.loading -> TeamProgress(padding)
            error != null -> TeamProblem(error, padding, viewModel::load, onSignIn)
            else ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (invitations.isEmpty()) {
                        item { Text(stringResource(R.string.team_empty_incoming)) }
                    }
                    items(invitations, key = { it.id.toString() }) { invite ->
                        TeamCard(
                            invite.eventTitle?.takeIf(String::isNotBlank)
                                ?: stringResource(
                                    R.string.team_invite_event_id,
                                    invite.eventId.toString(),
                                ),
                            stringResource(invite.role.label()),
                        ) {
                            if (state.replyingTo == invite.id)
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { viewModel.reply(invite, accept = true) },
                                    enabled = state.replyingTo == null,
                                ) {
                                    Text(stringResource(R.string.team_accept))
                                }
                                TextButton(
                                    onClick = { viewModel.reply(invite, accept = false) },
                                    enabled = state.replyingTo == null,
                                ) {
                                    Text(stringResource(R.string.team_decline))
                                }
                            }
                        }
                    }
                }
        }
    }
}
