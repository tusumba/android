package com.example.tusumba.data.events

import com.example.tusumba.data.friends.FriendsRepository
import com.example.tusumba.data.identity.api.DefaultApi
import com.example.tusumba.data.identity.model.RecipientRequest
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ApiEventFriendsRepository @Inject constructor(
    private val friends: FriendsRepository,
    private val people: EventPeopleRepository,
    private val identity: DefaultApi,
) : EventFriendsRepository {

    override suspend fun getFriends(eventId: UUID): List<EventFriend> {
        val entries = linkedMapOf<UUID, EventFriend>()
        var page: Int? = 1
        while (page != null) {
            val requestedPage = page
            val result = friends.friends(requestedPage)
            if (result.page != requestedPage) throw IOException("Invalid friends page")
            result.items.forEach { entries[it.user.id] = EventFriend(it.user.id, it.user.nickname) }
            page = result.nextPage
        }
        val statuses = try {
            people.getFriendStatuses(eventId)
        } catch (error: IOException) {
            throw FriendStatusesUnavailable(entries.values.toList(), error)
        }
        return entries.values.map { it.copy(status = statuses[it.id]) }
    }

    override suspend fun inviteFriend(eventId: UUID, senderId: String, friendId: UUID): FriendInvitationResult =
        try {
            val response = identity.inviteFriendToEvent(eventId, RecipientRequest(friendId))
            when {
                response.isSuccessful -> FriendInvitationResult.Sent
                response.code() == 409 -> FriendInvitationResult.AlreadySent
                response.code() in listOf(404, 501, 502, 503, 504) -> FriendInvitationResult.Unavailable
                else -> FriendInvitationResult.Failed
            }.also { response.errorBody()?.close() }
        } catch (_: IOException) {
            FriendInvitationResult.Unavailable
        } catch (_: IllegalArgumentException) {
            FriendInvitationResult.Failed
        }
}
