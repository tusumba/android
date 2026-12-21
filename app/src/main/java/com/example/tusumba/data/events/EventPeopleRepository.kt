package com.example.tusumba.data.events

import com.example.tusumba.data.events.model.Organizer
import com.example.tusumba.data.identity.api.DefaultApi as IdentityApi
import com.example.tusumba.data.ticketing.api.ParticipantsApi
import com.example.tusumba.data.ticketing.model.FriendGoing
import com.example.tusumba.data.ticketing.model.Participant
import com.example.tusumba.data.ticketing.model.RegistrationSource
import com.example.tusumba.data.ticketing.model.RegistrationStatus
import com.example.tusumba.data.ticketing.model.Visibility
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class EventParticipant(
    val registrationId: UUID,
    val source: RegistrationSource,
    val isAnonymous: Boolean,
    val nickname: String?,
)

internal class ParticipantsApiException(val statusCode: Int) :
    IOException("Participants request failed with HTTP $statusCode")

interface EventPeopleRepository {
    suspend fun getOrganizerName(organizer: Organizer): String?

    suspend fun getFriendsGoing(eventId: UUID): List<EventFriend>

    suspend fun getFriendStatuses(eventId: UUID): Map<UUID, RegistrationStatus>

    suspend fun getParticipants(eventId: UUID): List<EventParticipant>
}

class ApiEventPeopleRepository(
    private val identityApi: IdentityApi,
    private val participantsApi: ParticipantsApi,
    private val availableNames: AvailableUserNames? = null,
) : EventPeopleRepository {
    override suspend fun getOrganizerName(organizer: Organizer): String? =
        when (organizer.type) {
            Organizer.Type.club -> organizer.clubName?.takeIf { it.isNotBlank() }
            Organizer.Type.user -> organizer.userId?.let { getNickname(it) }
        }

    override suspend fun getFriendsGoing(eventId: UUID): List<EventFriend> =
        try {
            loadFriends(eventId)
        } catch (error: IllegalArgumentException) {
            throw IOException("Invalid friends response", error)
        }

    override suspend fun getParticipants(eventId: UUID): List<EventParticipant> {
        val participants = linkedMapOf<UUID, Participant>()
        var page = 1
        while (true) {
            val response = try {
                participantsApi.listParticipants(eventId, page = page, size = 100)
            } catch (error: IllegalArgumentException) {
                throw IOException("Invalid participants response", error)
            }
            if (!response.isSuccessful) {
                response.errorBody()?.close()
                throw ParticipantsApiException(response.code())
            }
            val result = response.body() ?: throw IOException("Empty participants response")
            if (result.page != page || result.propertySize !in 1..100 || result.total < 0) {
                throw IOException("Invalid participants pagination")
            }
            result.items.forEach { participants[it.registrationId] = it }
            if (result.items.isEmpty() || page.toLong() * result.propertySize >= result.total) break
            page++
        }

        val rows = coroutineScope {
            val permits = Semaphore(3)
            participants.values.map { participant ->
                async {
                    val visibleUserId = participant.userId.takeUnless {
                        participant.visibility == Visibility.anonymous
                    }
                    EventParticipant(
                        registrationId = participant.registrationId,
                        source = participant.source,
                        isAnonymous = visibleUserId == null,
                        nickname = visibleUserId?.let { permits.withPermit { getNickname(it) } },
                    )
                }
            }.awaitAll()
        }
        val missing = rows.filter { !it.isAnonymous && it.nickname == null }
            .mapNotNull { participants[it.registrationId]?.userId }.toSet()
        val fallback = availableNames?.find(missing).orEmpty()
        return rows.map { row ->
            val id = participants[row.registrationId]?.userId
            if (!row.isAnonymous && row.nickname == null) row.copy(nickname = id?.let(fallback::get)) else row
        }
    }

    override suspend fun getFriendStatuses(eventId: UUID): Map<UUID, RegistrationStatus> =
        try {
            loadFriendEntries(eventId).associate { it.userId to it.status }
        } catch (error: IllegalArgumentException) {
            throw IOException("Invalid friends response", error)
        }

    private suspend fun loadFriendEntries(eventId: UUID): List<FriendGoing> {
        val friends = mutableListOf<FriendGoing>()
        var page = 1
        while (true) {
            val response = participantsApi.listFriendsGoing(eventId, page = page, size = 100)
            if (!response.isSuccessful)
                throw IOException("Friends request failed with HTTP ${response.code()}")
            val result = response.body() ?: throw IOException("Empty friends response")
            if (result.page != page || result.propertySize !in 1..100 || result.total < 0) {
                throw IOException("Invalid friends pagination")
            }
            friends.addAll(result.items)
            if (result.items.isEmpty() || page.toLong() * result.propertySize >= result.total) break
            page++
        }
        return friends.distinctBy { it.userId }
    }

    private suspend fun loadFriends(eventId: UUID): List<EventFriend> {
        val friends = loadFriendEntries(eventId)
        return coroutineScope {
            val permits = Semaphore(3)
            friends
                .distinctBy { it.userId }
                .map { friend ->
                    async {
                        permits.withPermit {
                            getNickname(friend.userId)?.let {
                                EventFriend(friend.userId, it, friend.status)
                            }
                        }
                    }
                }
                .awaitAll()
                .filterNotNull()
        }
    }

    private suspend fun getNickname(userId: UUID): String? =
        try {
            val response = identityApi.getUser(userId)
            response
                .body()
                ?.takeIf { response.isSuccessful && it.id == userId }
                ?.nickname
                ?.takeIf { it.isNotBlank() }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
}
