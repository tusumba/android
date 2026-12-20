package com.example.tusumba.data.events

import com.example.tusumba.data.friends.FriendsRepository
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ApiEventFriendsRepository @Inject constructor(
    private val friends: FriendsRepository,
    private val people: EventPeopleRepository,
) : EventFriendsRepository {
    private val invitations = mutableSetOf<Triple<UUID, String, UUID>>()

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
        val statuses = people.getFriendsGoing(eventId).associateBy { it.id }
        return entries.values.map { it.copy(status = statuses[it.id]?.status) }
    }

    override suspend fun inviteFriend(eventId: UUID, senderId: String, friendId: UUID): FriendInvitationResult =
        synchronized(invitations) {
            if (invitations.add(Triple(eventId, senderId, friendId))) FriendInvitationResult.Sent
            else FriendInvitationResult.AlreadySent
        }
}
