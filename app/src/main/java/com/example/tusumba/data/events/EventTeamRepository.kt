package com.example.tusumba.data.events

import com.example.tusumba.data.events.api.TeamApi
import com.example.tusumba.data.events.model.Error as EventsError
import com.example.tusumba.data.events.model.Team
import com.example.tusumba.data.events.model.TeamInvitation
import com.example.tusumba.data.events.model.TeamInvitationCreate
import com.example.tusumba.data.events.model.TeamMember
import com.example.tusumba.data.events.model.TeamMemberUpdate
import com.example.tusumba.data.events.model.TeamRole
import com.example.tusumba.data.identity.api.DefaultApi as IdentityApi
import com.example.tusumba.data.identity.model.UserSearchItem
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import retrofit2.Response

internal class EventTeamRequestException(
    val status: Int,
    val code: String?,
    val existingRole: TeamRole?,
) : IOException("Team request failed with HTTP $status")

internal data class EventTeam(val team: Team, val nicknames: Map<UUID, String>)

internal class EventTeamRepository(
    private val teamApi: TeamApi,
    private val identityApi: IdentityApi,
    private val json: Json,
    private val availableNames: AvailableUserNames? = null,
) {
    suspend fun getTeam(eventId: UUID, knownNames: Map<UUID, String>): EventTeam {
        val team = teamApi.getEventTeam(eventId).requireBody()
        val userIds =
            (team.members.map { it.userId } + team.invitations.mapNotNull { it.inviteeUserId })
                .distinct()
        val nicknames = coroutineScope {
            val permits = Semaphore(4)
            userIds
                .filterNot(knownNames::containsKey)
                .map { id -> async { permits.withPermit { getNickname(id)?.let { id to it } } } }
                .awaitAll()
                .filterNotNull()
                .toMap()
        }
        val resolved = knownNames + nicknames
        val fallback = availableNames?.find(userIds.filterNot(resolved::containsKey).toSet()).orEmpty()
        return EventTeam(team, resolved + fallback)
    }

    suspend fun searchUsers(nickname: String, page: Int) =
        identityApi.searchUsers(nickname, page = page).requireBody().also { result ->
            result.items.forEach { availableNames?.remember(it.id, it.nickname) }
        }

    suspend fun inviteUser(eventId: UUID, user: UserSearchItem, role: TeamRole) =
        teamApi
            .inviteToTeam(eventId, TeamInvitationCreate(role = role, userId = user.id))
            .requireBody()

    suspend fun inviteEmail(eventId: UUID, email: String, role: TeamRole) =
        teamApi
            .inviteToTeam(eventId, TeamInvitationCreate(role = role, email = email))
            .requireBody()

    suspend fun updateMember(eventId: UUID, member: TeamMember, role: TeamRole) =
        teamApi
            .updateTeamMember(eventId, member.userId, TeamMemberUpdate(role = role))
            .requireBody()

    suspend fun removeMember(eventId: UUID, member: TeamMember) {
        teamApi.removeTeamMember(eventId, member.userId).requireSuccess()
    }

    suspend fun getInvitations(): List<TeamInvitation> {
        val invitations = linkedMapOf<UUID, TeamInvitation>()
        var page = 1
        while (true) {
            val result = teamApi.listMyTeamInvitations(page = page, size = 100).requireBody()
            if (result.page != page || result.propertySize !in 1..100 || result.total < 0) {
                throw IOException("Invalid team invitations pagination")
            }
            result.items.forEach { invitations[it.id] = it }
            if (result.items.isEmpty() || page.toLong() * result.propertySize >= result.total) break
            page++
        }
        return invitations.values.toList()
    }

    suspend fun reply(invitationId: UUID, accept: Boolean) {
        if (accept) teamApi.acceptTeamInvitation(invitationId).requireSuccess()
        else teamApi.declineTeamInvitation(invitationId).requireSuccess()
    }

    private suspend fun getNickname(id: UUID): String? =
        try {
            val response = identityApi.getUser(id)
            response.errorBody()?.close()
            response
                .body()
                ?.takeIf { response.isSuccessful && it.id == id }
                ?.nickname
                ?.takeIf(String::isNotBlank)
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun <T> Response<T>.requireBody(): T {
        requireSuccess()
        return body() ?: throw IOException("Empty team response")
    }

    private fun Response<*>.requireSuccess() {
        if (isSuccessful) return
        val error =
            try {
                errorBody()?.use { json.decodeFromString<EventsError>(it.string()).error }
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        val role = error?.details?.firstOrNull { it.field == "role" }?.message
        throw EventTeamRequestException(
            code(),
            error?.code,
            TeamRole.entries.firstOrNull { it.value == role },
        )
    }
}
