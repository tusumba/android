package com.example.tusumba.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.R
import com.example.tusumba.data.auth.AuthUser
import com.example.tusumba.data.events.model.TeamMember
import com.example.tusumba.data.events.model.TeamRole
import java.util.UUID

@Composable
internal fun EventTeamScreen(
    user: AuthUser?,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onTeamChanged: () -> Unit,
) {
    if (user == null) {
        TeamSignIn(R.string.event_team_title, onBack, onSignIn)
        return
    }

    val viewModel: EventTeamViewModel = hiltViewModel(key = user.id)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val userId = UUID.fromString(user.id)
    LaunchedEffect(viewModel) { viewModel.load(userId, user.nickname) }
    LaunchedEffect(state.changed) { if (state.changed) onTeamChanged() }

    val snackbar = remember(viewModel) { SnackbarHostState() }
    TeamSnackbar(state.message, snackbar, viewModel::clearMessage)
    var memberToEdit by remember(viewModel) { mutableStateOf<TeamMember?>(null) }

    TeamScaffold(R.string.event_team_title, onBack, snackbar) { padding ->
        when {
            state.loading -> TeamProgress(padding)
            state.loadError != null ->
                TeamProblem(
                    message = checkNotNull(state.loadError),
                    padding = padding,
                    onRetry = { viewModel.load(userId, user.nickname) },
                    onSignIn = onSignIn,
                )
            else ->
                state.team?.let { result ->
                    val team = result.team
                    val owners = team.members.count { it.role == TeamRole.owner }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(padding),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (state.busy) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        item {
                            Text(
                                stringResource(R.string.team_member_list),
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                        items(team.members, key = { "member_${it.userId}" }) { member ->
                            val label = teamUserLabel(member.userId, result.nicknames)
                            TeamCard(label, stringResource(member.role.label())) {
                                if (member.role == TeamRole.owner && owners == 1) {
                                    Text(stringResource(R.string.team_last_owner_label))
                                }
                                TextButton(
                                    onClick = { memberToEdit = member },
                                    enabled = !state.busy,
                                ) {
                                    Text(stringResource(R.string.team_manage_member))
                                }
                            }
                        }
                        if (team.members.size == 1) {
                            item { Text(stringResource(R.string.team_empty_members)) }
                        }
                        item {
                            Button(onClick = viewModel::openInvite, enabled = !state.busy) {
                                Text(stringResource(R.string.team_invite_member))
                            }
                        }
                        item {
                            Text(
                                stringResource(R.string.team_pending_list),
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                        if (team.invitations.isEmpty()) {
                            item { Text(stringResource(R.string.team_empty_outgoing)) }
                        }
                        items(team.invitations, key = { "invite_${it.id}" }) { invite ->
                            val label =
                                invite.inviteeEmail
                                    ?: invite.inviteeUserId?.let {
                                        teamUserLabel(it, result.nicknames)
                                    }
                                    ?: stringResource(R.string.team_unknown_user)
                            TeamCard(label, stringResource(invite.role.label())) {}
                        }
                    }
                }
        }
        val team = state.team
        memberToEdit
            ?.takeIf { team != null }
            ?.let { member ->
                ManageTeamMember(
                    member = member,
                    name = teamUserLabel(member.userId, checkNotNull(team).nicknames),
                    onClose = { memberToEdit = null },
                    onChangeRole = {
                        memberToEdit = null
                        viewModel.changeRole(member, it)
                    },
                    onRemove = {
                        memberToEdit = null
                        viewModel.removeMember(member)
                    },
                )
            }
        state.invite?.let { TeamInviteDialog(form = it, busy = state.busy, viewModel = viewModel) }
    }
}

@Composable
private fun TeamInviteDialog(form: TeamInviteForm, busy: Boolean, viewModel: EventTeamViewModel) {
    AlertDialog(
        onDismissRequest = viewModel::closeInvite,
        title = { Text(stringResource(R.string.team_invite_member)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !form.byEmail,
                        onClick = { viewModel.setInviteMode(false) },
                        enabled = !busy,
                        label = { Text(stringResource(R.string.team_invite_by_nickname)) },
                    )
                    FilterChip(
                        selected = form.byEmail,
                        onClick = { viewModel.setInviteMode(true) },
                        enabled = !busy,
                        label = { Text(stringResource(R.string.team_invite_by_email)) },
                    )
                }
                OutlinedTextField(
                    value = form.input,
                    onValueChange = viewModel::setInviteInput,
                    modifier = Modifier.fillMaxWidth(),
                    label = {
                        Text(
                            stringResource(
                                if (form.byEmail) R.string.team_email else R.string.team_nickname
                            )
                        )
                    },
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions =
                        KeyboardOptions(
                            keyboardType =
                                if (form.byEmail) KeyboardType.Email else KeyboardType.Text
                        ),
                    isError = form.error?.text == R.string.team_invalid_email,
                )
                if (!form.byEmail) {
                    TextButton(onClick = { viewModel.searchUsers() }, enabled = !busy) {
                        Text(stringResource(R.string.team_search))
                    }
                    form.results?.let { users ->
                        if (users.isEmpty()) Text(stringResource(R.string.team_no_users))
                        users.forEach { user ->
                            FilterChip(
                                selected = form.selected?.id == user.id,
                                onClick = { viewModel.selectInviteUser(user) },
                                enabled = !busy,
                                label = { Text(user.nickname) },
                            )
                        }
                        if (form.hasMore) {
                            TextButton(
                                onClick = { viewModel.searchUsers(nextPage = true) },
                                enabled = !busy,
                            ) {
                                Text(stringResource(R.string.team_search_more))
                            }
                        }
                    }
                }
                RoleChoices(form.role, enabled = !busy, onSelect = viewModel::selectInviteRole)
                form.error?.let {
                    Text(teamMessageText(it), color = MaterialTheme.colorScheme.error)
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = viewModel::sendInvite, enabled = !busy) {
                Text(stringResource(R.string.team_send_invite))
            }
        },
        dismissButton = {
            TextButton(onClick = viewModel::closeInvite, enabled = !busy) {
                Text(stringResource(R.string.team_cancel))
            }
        },
    )
}

@Composable
private fun ManageTeamMember(
    member: TeamMember,
    name: String,
    onClose: () -> Unit,
    onChangeRole: (TeamRole) -> Unit,
    onRemove: () -> Unit,
) {
    var role by remember(member) { mutableStateOf(member.role) }
    var removing by remember(member) { mutableStateOf(false) }
    val confirmingOwner = role == TeamRole.owner && member.role != TeamRole.owner
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Text(
                stringResource(
                    if (removing) R.string.team_remove_member else R.string.team_manage_member
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (removing) {
                    Text(stringResource(R.string.team_confirm_remove, name))
                } else {
                    Text(name)
                    RoleChoices(role, enabled = true, onSelect = { role = it })
                    if (confirmingOwner) Text(stringResource(R.string.team_confirm_owner))
                    TextButton(onClick = { removing = true }) {
                        Text(
                            stringResource(R.string.team_remove_member),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { if (removing) onRemove() else onChangeRole(role) },
                enabled = removing || role != member.role,
            ) {
                Text(
                    stringResource(
                        when {
                            removing -> R.string.team_remove
                            confirmingOwner -> R.string.team_assign_owner
                            else -> R.string.team_save
                        }
                    )
                )
            }
        },
        dismissButton = {
            TextButton(onClick = { if (removing) removing = false else onClose() }) {
                Text(stringResource(R.string.team_cancel))
            }
        },
    )
}

@Composable
private fun RoleChoices(role: TeamRole, enabled: Boolean, onSelect: (TeamRole) -> Unit) {
    Text(stringResource(R.string.team_role), style = MaterialTheme.typography.titleSmall)
    assignableRoles.forEach { option ->
        FilterChip(
            selected = role == option,
            onClick = { onSelect(option) },
            label = { Text(stringResource(option.label())) },
            enabled = enabled,
        )
    }
}

@Composable
private fun teamUserLabel(id: UUID, nicknames: Map<UUID, String>) =
    nicknames[id] ?: stringResource(R.string.team_user_id, id.toString())

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TeamScaffold(
    title: Int,
    onBack: () -> Unit,
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text(stringResource(R.string.auth_back)) }
                },
                windowInsets = WindowInsets(0, 0, 0, 0),
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        content = content,
    )
}

@Composable
internal fun TeamSignIn(title: Int, onBack: () -> Unit, onSignIn: () -> Unit) {
    TeamScaffold(title, onBack) { padding ->
        TeamProblem(TeamMessage(R.string.team_sign_in_required), padding, {}, onSignIn)
    }
}

@Composable
internal fun TeamProblem(
    message: TeamMessage,
    padding: PaddingValues,
    onRetry: () -> Unit,
    onSignIn: () -> Unit,
) {
    Column(
        Modifier.padding(padding).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(teamMessageText(message))
        when (message.text) {
            R.string.team_sign_in_required,
            R.string.team_session_expired ->
                Button(onClick = onSignIn) { Text(stringResource(R.string.auth_sign_in)) }
            R.string.team_forbidden,
            R.string.team_event_unavailable -> Unit
            else -> Button(onClick = onRetry) { Text(stringResource(R.string.team_retry)) }
        }
    }
}

@Composable
internal fun TeamProgress(padding: PaddingValues) {
    LinearProgressIndicator(Modifier.padding(padding).fillMaxWidth())
}

@Composable
internal fun TeamCard(title: String, subtitle: String, actions: @Composable () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            actions()
        }
    }
}

@Composable
internal fun TeamSnackbar(message: TeamMessage?, snackbar: SnackbarHostState, onShown: () -> Unit) {
    val text = message?.let { teamMessageText(it) }
    LaunchedEffect(message, text) {
        if (text != null) {
            snackbar.showSnackbar(text)
            onShown()
        }
    }
}

@Composable
internal fun teamMessageText(message: TeamMessage): String =
    message.role?.let { stringResource(message.text, stringResource(it.label())) }
        ?: stringResource(message.text)
