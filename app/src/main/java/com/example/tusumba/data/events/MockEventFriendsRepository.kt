package com.example.tusumba.data.events

import com.example.tusumba.data.ticketing.model.RegistrationStatus
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MockEventFriendsRepository @Inject constructor() : EventFriendsRepository {
    private data class Invitation(val eventId: UUID, val senderId: String, val friendId: UUID)

    private val invitations = mutableSetOf<Invitation>()

    override suspend fun getFriends(eventId: UUID): List<EventFriend> =
        if (eventId == eventWithoutFriends) emptyList() else demoFriends

    override suspend fun inviteFriend(
        eventId: UUID,
        senderId: String,
        friendId: UUID,
    ): FriendInvitationResult {
        if (eventId == eventWithInvitationError || getFriends(eventId).none { it.id == friendId }) {
            return FriendInvitationResult.Failed
        }
        val invitation = Invitation(eventId, senderId, friendId)
        return synchronized(invitations) {
            if (invitations.add(invitation)) FriendInvitationResult.Sent
            else FriendInvitationResult.AlreadySent
        }
    }

    private companion object {
        // ID мероприятий из scripts/event_detail_stub.py: шахматы и экскурсия.
        val eventWithoutFriends = UUID.fromString("9f1e6a52-3c4b-4d7e-8a10-000000000005")
        val eventWithInvitationError = UUID.fromString("9f1e6a52-3c4b-4d7e-8a10-000000000006")

        val demoFriends =
            listOf(
                EventFriend(
                    UUID.fromString("5b0d3a4e-2c1f-4e8a-9d7b-000000000003"),
                    "Маша",
                    RegistrationStatus.going,
                ),
                EventFriend(
                    UUID.fromString("5b0d3a4e-2c1f-4e8a-9d7b-000000000004"),
                    "Руслан",
                    RegistrationStatus.interested,
                ),
                EventFriend(UUID.fromString("5b0d3a4e-2c1f-4e8a-9d7b-000000000005"), "Оля"),
            )
    }
}
