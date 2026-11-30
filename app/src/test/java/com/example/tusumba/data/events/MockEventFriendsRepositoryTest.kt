package com.example.tusumba.data.events

import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MockEventFriendsRepositoryTest {
    private val repository = MockEventFriendsRepository()

    @Test
    fun duplicateDependsOnTheSenderEventAndRecipient() = runTest {
        val event = UUID.randomUUID()
        val otherEvent = UUID.randomUUID()
        val friends = repository.getFriends(event)
        val recipient = friends.first().id

        assertEquals(
            FriendInvitationResult.Sent,
            repository.inviteFriend(event, "viewer", recipient),
        )
        assertEquals(
            FriendInvitationResult.AlreadySent,
            repository.inviteFriend(event, "viewer", recipient),
        )
        assertEquals(
            FriendInvitationResult.Sent,
            repository.inviteFriend(event, "viewer", friends.last().id),
        )
        assertEquals(
            FriendInvitationResult.Sent,
            repository.inviteFriend(otherEvent, "viewer", recipient),
        )
        assertEquals(
            FriendInvitationResult.Sent,
            repository.inviteFriend(event, "other-viewer", recipient),
        )
    }

    @Test
    fun missingFriendsAndFailedDeliveryAreReproducible() = runTest {
        val noFriends = UUID.fromString("9f1e6a52-3c4b-4d7e-8a10-000000000005")
        val sendError = UUID.fromString("9f1e6a52-3c4b-4d7e-8a10-000000000006")
        assertTrue(repository.getFriends(noFriends).isEmpty())
        val recipient = repository.getFriends(sendError).first().id
        repeat(2) {
            assertEquals(
                FriendInvitationResult.Failed,
                repository.inviteFriend(sendError, "viewer", recipient),
            )
        }
        assertEquals(
            FriendInvitationResult.Failed,
            repository.inviteFriend(noFriends, "viewer", recipient),
        )
    }
}
