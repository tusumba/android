package com.example.tusumba.data.events

import com.example.tusumba.data.ticketing.model.RegistrationStatus
import java.io.IOException
import java.util.UUID

data class EventFriend(val id: UUID, val nickname: String, val status: RegistrationStatus? = null)

enum class FriendInvitationResult {
    Sent,
    AlreadySent,
    Failed,
    Unavailable,
}

class FriendStatusesUnavailable(
    val friends: List<EventFriend>,
    cause: IOException,
) : IOException("Friend statuses unavailable", cause)

interface EventFriendsRepository {
    suspend fun getFriends(eventId: UUID): List<EventFriend>

    suspend fun inviteFriend(
        eventId: UUID,
        senderId: String,
        friendId: UUID,
    ): FriendInvitationResult
}
