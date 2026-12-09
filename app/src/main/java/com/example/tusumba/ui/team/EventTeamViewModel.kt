package com.example.tusumba.ui.team

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.R
import com.example.tusumba.data.events.EventTeam
import com.example.tusumba.data.events.EventTeamRepository
import com.example.tusumba.data.events.EventTeamRequestException
import com.example.tusumba.data.events.model.TeamMember
import com.example.tusumba.data.events.model.TeamRole
import com.example.tusumba.data.identity.model.UserSearchItem
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal val assignableRoles = listOf(TeamRole.owner, TeamRole.admin, TeamRole.editor)

@StringRes
internal fun TeamRole.label() =
    when (this) {
        TeamRole.owner -> R.string.team_role_owner
        TeamRole.admin -> R.string.team_role_admin
        TeamRole.editor -> R.string.team_role_editor
        TeamRole.scanner -> R.string.team_role_scanner
    }

internal data class TeamMessage(@StringRes val text: Int, val role: TeamRole? = null)

internal fun teamError(error: Exception, @StringRes fallback: Int): TeamMessage {
    val serverError = error as? EventTeamRequestException
    return when (serverError?.code) {
        "already_in_team" ->
            TeamMessage(
                if (serverError.existingRole != null) R.string.team_already_member_role
                else R.string.team_already_member,
                serverError.existingRole,
            )
        "invitation_already_sent" -> TeamMessage(R.string.team_duplicate_invite)
        "invitation_already_processed",
        "invitation_not_found" -> TeamMessage(R.string.team_invite_processed)
        "last_owner" -> TeamMessage(R.string.team_last_owner_change)
        "team_member_not_found" -> TeamMessage(R.string.team_member_missing)
        "event_not_found" -> TeamMessage(R.string.team_event_unavailable)
        else ->
            TeamMessage(
                when (serverError?.status) {
                    401 -> R.string.team_session_expired
                    403 -> R.string.team_forbidden
                    else -> fallback
                }
            )
    }
}

internal data class TeamInviteForm(
    val byEmail: Boolean = false,
    val input: String = "",
    val role: TeamRole = TeamRole.editor,
    val selected: UserSearchItem? = null,
    val results: List<UserSearchItem>? = null,
    val page: Int = 0,
    val hasMore: Boolean = false,
    val error: TeamMessage? = null,
)

internal data class EventTeamState(
    val team: EventTeam? = null,
    val loading: Boolean = true,
    val loadError: TeamMessage? = null,
    val busy: Boolean = false,
    val invite: TeamInviteForm? = null,
    val message: TeamMessage? = null,
    val changed: Boolean = false,
)

@HiltViewModel
internal class EventTeamViewModel
@Inject
constructor(savedState: SavedStateHandle, private val repository: EventTeamRepository) :
    ViewModel() {
    private val eventId = UUID.fromString(checkNotNull(savedState.get<String>("eventId")))
    private val names = mutableMapOf<UUID, String>()
    private val mutableState = MutableStateFlow(EventTeamState())
    val state = mutableState.asStateFlow()

    fun load(userId: UUID, nickname: String) {
        if (state.value.busy || state.value.team != null) return
        names[userId] = nickname
        mutableState.update { it.copy(loading = true, busy = true, loadError = null) }
        viewModelScope.launch {
            try {
                reloadTeam()
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun reloadTeam() {
        try {
            val result = repository.getTeam(eventId, names)
            names.putAll(result.nicknames)
            mutableState.update { it.copy(team = result, loading = false, loadError = null) }
        } catch (error: IOException) {
            showLoadError(error)
        } catch (error: IllegalArgumentException) {
            showLoadError(error)
        }
    }

    private fun showLoadError(error: Exception) {
        mutableState.update {
            it.copy(
                team = null,
                loading = false,
                invite = null,
                loadError = teamError(error, R.string.team_load_error),
            )
        }
    }

    fun openInvite() {
        if (!state.value.busy)
            mutableState.update { it.copy(invite = TeamInviteForm(), message = null) }
    }

    fun closeInvite() {
        if (!state.value.busy) mutableState.update { it.copy(invite = null) }
    }

    fun setInviteMode(byEmail: Boolean) = editForm {
        TeamInviteForm(byEmail = byEmail, role = it.role)
    }

    fun setInviteInput(input: String) = editForm {
        it.copy(
            input = input,
            selected = null,
            results = null,
            page = 0,
            hasMore = false,
            error = null,
        )
    }

    fun selectInviteRole(role: TeamRole) = editForm { it.copy(role = role, error = null) }

    fun selectInviteUser(user: UserSearchItem) = editForm { it.copy(selected = user, error = null) }

    fun searchUsers(nextPage: Boolean = false) {
        val form = state.value.invite ?: return
        if (state.value.busy || form.byEmail || nextPage && !form.hasMore) return
        val query = form.input.trim()
        if (query.length !in 2..32) {
            editForm { it.copy(error = TeamMessage(R.string.team_search_length)) }
            return
        }
        runAction(inviteAction = true, fallback = R.string.team_search_error) {
            val page = if (nextPage) form.page + 1 else 1
            val result = repository.searchUsers(query, page)
            if (result.page != page || result.propertySize !in 1..100 || result.total < 0) {
                throw IOException("Invalid user search pagination")
            }
            val users = if (nextPage) form.results.orEmpty() + result.items else result.items
            mutableState.update {
                it.copy(
                    invite =
                        form.copy(
                            results = users.distinctBy(UserSearchItem::id),
                            page = page,
                            hasMore =
                                result.items.isNotEmpty() &&
                                    page.toLong() * result.propertySize < result.total,
                            error = null,
                        )
                )
            }
        }
    }

    fun sendInvite() {
        val form = state.value.invite ?: return
        val email = form.input.trim()
        val user = form.selected
        if (form.byEmail && !validTeamEmail(email)) {
            editForm { it.copy(error = TeamMessage(R.string.team_invalid_email)) }
            return
        }
        if (!form.byEmail && user == null) {
            editForm { it.copy(error = TeamMessage(R.string.team_select_user)) }
            return
        }
        runAction(inviteAction = true, fallback = R.string.team_invite_error) {
            if (form.byEmail) {
                repository.inviteEmail(eventId, email, form.role)
            } else {
                checkNotNull(user)
                repository.inviteUser(eventId, user, form.role)
                names[user.id] = user.nickname
            }
            mutableState.update {
                it.copy(invite = null, message = TeamMessage(R.string.team_invite_sent))
            }
            reloadTeam()
        }
    }

    fun changeRole(member: TeamMember, role: TeamRole) {
        if (role == member.role || role !in assignableRoles) return
        runAction(fallback = R.string.team_change_error) {
            repository.updateMember(eventId, member, role)
            mutableState.update {
                it.copy(changed = true, message = TeamMessage(R.string.team_role_changed))
            }
            reloadTeam()
        }
    }

    fun removeMember(member: TeamMember) {
        runAction(fallback = R.string.team_remove_error) {
            repository.removeMember(eventId, member)
            mutableState.update {
                it.copy(changed = true, message = TeamMessage(R.string.team_member_removed))
            }
            reloadTeam()
        }
    }

    fun clearMessage() = mutableState.update { it.copy(message = null) }

    private fun editForm(edit: (TeamInviteForm) -> TeamInviteForm) {
        mutableState.update { state ->
            if (state.busy) state else state.copy(invite = state.invite?.let(edit))
        }
    }

    private fun runAction(
        inviteAction: Boolean = false,
        @StringRes fallback: Int,
        action: suspend () -> Unit,
    ) {
        if (state.value.busy || state.value.team == null) return
        mutableState.update {
            it.copy(busy = true, message = null, invite = it.invite?.copy(error = null))
        }
        viewModelScope.launch {
            try {
                action()
            } catch (error: IOException) {
                showActionError(error, inviteAction, fallback)
            } catch (error: IllegalArgumentException) {
                showActionError(error, inviteAction, fallback)
            } finally {
                mutableState.update { it.copy(busy = false) }
            }
        }
    }

    private fun showActionError(error: Exception, inviteAction: Boolean, @StringRes fallback: Int) {
        val status = (error as? EventTeamRequestException)?.status
        if (status == 403 || status == 401) {
            showLoadError(error)
            return
        }
        mutableState.update { state ->
            if (inviteAction && state.invite != null) {
                val message =
                    if (
                        status == 422 &&
                            state.invite.byEmail &&
                            fallback == R.string.team_invite_error
                    )
                        TeamMessage(R.string.team_invalid_email)
                    else teamError(error, fallback)
                state.copy(invite = state.invite.copy(error = message))
            } else {
                state.copy(
                    message =
                        if (
                            fallback == R.string.team_remove_error &&
                                (error as? EventTeamRequestException)?.code == "last_owner"
                        )
                            TeamMessage(R.string.team_last_owner_remove)
                        else teamError(error, fallback)
                )
            }
        }
    }
}

private val teamEmailPattern = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

internal fun validTeamEmail(email: String): Boolean =
    email.length <= 254 && teamEmailPattern.matches(email)
