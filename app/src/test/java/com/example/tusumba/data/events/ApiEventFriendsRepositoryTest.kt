package com.example.tusumba.data.events

import com.example.tusumba.data.friends.FriendEntry
import com.example.tusumba.data.friends.FriendUser
import com.example.tusumba.data.friends.FriendsPage
import com.example.tusumba.data.friends.FriendsRepository
import com.example.tusumba.data.ticketing.model.RegistrationStatus
import com.example.tusumba.data.identity.api.DefaultApi
import com.example.tusumba.data.identity.model.RecipientRequest
import io.mockk.coEvery
import io.mockk.mockk
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response

class ApiEventFriendsRepositoryTest {
    @Test
    fun invitationsUseServerAndReportDuplicateAndFailure() = runTest {
        val eventId = UUID.randomUUID()
        val friendId = UUID.randomUUID()
        val api = mockk<DefaultApi>()
        coEvery { api.inviteFriendToEvent(eventId, RecipientRequest(friendId)) } returnsMany listOf(
            Response.success(mockk()),
            Response.error(409, "duplicate".toResponseBody()),
            Response.error(503, "unavailable".toResponseBody()),
        )
        val repository = ApiEventFriendsRepository(mockk(), mockk(), api)
        assertEquals(FriendInvitationResult.Sent, repository.inviteFriend(eventId, "sender", friendId))
        assertEquals(FriendInvitationResult.AlreadySent, repository.inviteFriend(eventId, "sender", friendId))
        assertEquals(FriendInvitationResult.Failed, repository.inviteFriend(eventId, "sender", friendId))
    }

    @Test
    fun loadsAllFriendsAndAddsEventStatuses() = runTest {
        val first = FriendUser(UUID.randomUUID(), "Маша")
        val second = FriendUser(UUID.randomUUID(), "Оля")
        val eventId = UUID.randomUUID()
        val since = OffsetDateTime.parse("2026-01-01T00:00:00Z")
        val friends = mockk<FriendsRepository> {
            coEvery { friends(1) } returns FriendsPage(listOf(FriendEntry(first, since)), 2, 1, 1)
            coEvery { friends(2) } returns FriendsPage(listOf(FriendEntry(second, since)), 2, 2, 1)
        }
        val people = mockk<EventPeopleRepository> {
            coEvery { getFriendsGoing(eventId) } returns listOf(
                EventFriend(second.id, second.nickname, RegistrationStatus.going)
            )
        }
        val result = ApiEventFriendsRepository(friends, people, mockk()).getFriends(eventId)
        assertEquals(listOf(EventFriend(first.id, first.nickname),
            EventFriend(second.id, second.nickname, RegistrationStatus.going)), result)
    }
}
