package com.example.tusumba.data.events

import com.example.tusumba.data.auth.AuthUser
import com.example.tusumba.data.identity.api.DefaultApi
import com.example.tusumba.data.identity.model.Friend
import com.example.tusumba.data.identity.model.FriendList
import com.example.tusumba.data.identity.model.UserPublic
import com.example.tusumba.data.local.TokenManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Response

class AvailableUserNamesTest {
    private val identity = mockk<DefaultApi>()
    private val session = mockk<TokenManager>()
    private val owner = UUID.randomUUID()
    private val friend = UUID.randomUUID()

    @Test
    fun findsNamesFromFriendsAndSearchAndClearsThemWhenAccountChanges() = runTest {
        every { session.getUser() } returns AuthUser(owner.toString(), "owner@example.org", "Owner")
        coEvery { identity.listMyFriends(page = 1, size = 100) } returns Response.success(
            FriendList(1, 1, 100, listOf(Friend(UserPublic(friend, "Friend"), OffsetDateTime.now())))
        )
        val names = AvailableUserNames(identity, session)
        val searched = UUID.randomUUID()
        names.remember(searched, "Searched")
        assertEquals(
            mapOf(owner to "Owner", friend to "Friend", searched to "Searched"),
            names.find(setOf(owner, friend, searched)),
        )
        coVerify(exactly = 1) { identity.listMyFriends(page = 1, size = 100) }
        every { session.getUser() } returns null
        assertEquals(emptyMap<UUID, String>(), names.find(setOf(owner, friend, searched)))
    }
}
