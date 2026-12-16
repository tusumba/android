package com.example.tusumba.ui.team

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.R
import com.example.tusumba.data.events.EventTeamRepository
import com.example.tusumba.data.events.EventTeamRequestException
import com.example.tusumba.data.events.model.TeamInvitation
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class TeamInvitationsState(
    val invitations: List<TeamInvitation>? = null,
    val loading: Boolean = true,
    val loadError: TeamMessage? = null,
    val replyingTo: UUID? = null,
    val message: TeamMessage? = null,
)

@HiltViewModel
internal class TeamInvitationsViewModel
@Inject
constructor(private val repository: EventTeamRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(TeamInvitationsState())
    val state = mutableState.asStateFlow()
    private var loading = false

    fun load() {
        if (loading || state.value.replyingTo != null) return
        loading = true
        mutableState.update { it.copy(loading = true, loadError = null) }
        viewModelScope.launch {
            try {
                val invitations = repository.getInvitations()
                mutableState.update { it.copy(invitations = invitations) }
            } catch (error: IOException) {
                showLoadError(error)
            } catch (error: IllegalArgumentException) {
                showLoadError(error)
            } finally {
                loading = false
                mutableState.update { it.copy(loading = false) }
            }
        }
    }

    fun reply(invitation: TeamInvitation, accept: Boolean) {
        if (loading || state.value.replyingTo != null) return
        mutableState.update { it.copy(replyingTo = invitation.id, message = null) }
        viewModelScope.launch {
            try {
                repository.reply(invitation.id, accept)
                removeInvitation(
                    invitation,
                    TeamMessage(
                        if (accept) R.string.team_invite_accepted else R.string.team_invite_declined
                    ),
                )
            } catch (error: IOException) {
                val message = teamError(error, R.string.team_reply_error)
                val code = (error as? EventTeamRequestException)?.code
                if (code == "invitation_already_processed" || code == "invitation_not_found") {
                    removeInvitation(invitation, message)
                } else {
                    mutableState.update { it.copy(message = message) }
                }
            } catch (_: IllegalArgumentException) {
                mutableState.update { it.copy(message = TeamMessage(R.string.team_reply_error)) }
            } finally {
                mutableState.update { it.copy(replyingTo = null) }
            }
        }
    }

    fun clearMessage() = mutableState.update { it.copy(message = null) }

    private fun removeInvitation(invitation: TeamInvitation, message: TeamMessage) {
        mutableState.update { state ->
            state.copy(
                invitations = state.invitations?.filterNot { it.id == invitation.id },
                message = message,
            )
        }
    }

    private fun showLoadError(error: Exception) {
        mutableState.update {
            it.copy(invitations = null, loadError = teamError(error, R.string.team_incoming_error))
        }
    }
}
