package com.example.tusumba.ui.friends

import com.example.tusumba.data.friends.*
import java.io.IOException
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.*
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FriendsViewModelTest {
    private val me = FriendUser(UUID.fromString("00000000-0000-0000-0000-000000000001"), "Анна")
    private val peer = FriendUser(UUID.fromString("00000000-0000-0000-0000-000000000002"), "Мария")
    private val third = FriendUser(UUID.fromString("00000000-0000-0000-0000-000000000003"), "Дмитрий")
    private val id = UUID.fromString("00000000-0000-0000-0000-000000000004")
    private val time = OffsetDateTime.parse("2026-12-08T01:00:00Z")
    private val incoming = FriendRequestEntry(id, peer, me, FriendRequestStatus.PENDING, time)

    @Before fun setup() { Dispatchers.setMain(StandardTestDispatcher()) }
    @After fun cleanup() { Dispatchers.resetMain() }

    private open inner class Repository : FriendsRepository {
        override suspend fun search(query: String, page: Int) = FriendsPage(emptyList<SearchUser>(), 0, page, 20)
        override suspend fun friends(page: Int) = FriendsPage(emptyList<FriendEntry>(), 0, page, 20)
        override suspend fun requests(direction: RequestDirection, page: Int) = FriendsPage(emptyList<FriendRequestEntry>(), 0, page, 20)
        override suspend fun send(userId: UUID): FriendRequestEntry = error("Unexpected send")
        override suspend fun accept(requestId: UUID): FriendRequestEntry = error("Unexpected accept")
        override suspend fun decline(requestId: UUID): FriendRequestEntry = error("Unexpected decline")
    }

    private fun vm(repository: FriendsRepository) = FriendsViewModel(repository).also { it.setAccount(me.id.toString()) }

    @Test fun searchDebouncesAndRejectsShortOrLongQueriesIncludingUnicode() = runTest {
        val queries = mutableListOf<String>()
        val vm = vm(object : Repository() {
            override suspend fun search(query: String, page: Int): FriendsPage<SearchUser> {
                queries += query
                return FriendsPage(emptyList(), 0, page, 20)
            }
        })
        vm.setQuery("М"); advanceUntilIdle()
        vm.setQuery("🙂"); advanceUntilIdle()
        assertTrue(queries.isEmpty())
        vm.setQuery(" Ма "); advanceTimeBy(299); runCurrent()
        assertTrue(queries.isEmpty())
        vm.setQuery("Мар"); advanceTimeBy(300); runCurrent()
        assertEquals(listOf("Мар"), queries)
        vm.setQuery("я".repeat(33)); advanceUntilIdle()
        assertEquals(1, queries.size)
        vm.setQuery(""); assertTrue(vm.state.value.search.items.isEmpty())
        assertFalse(vm.state.value.search.loading)
    }

    @Test fun lateSearchResponseCannotReplaceNewerQuery() = runTest {
        val old = CompletableDeferred<FriendsPage<SearchUser>>()
        val vm = vm(object : Repository() {
            override suspend fun search(query: String, page: Int): FriendsPage<SearchUser> = if (query == "Ма") {
                withContext(NonCancellable) { old.await() }
            } else FriendsPage(listOf(SearchUser(third, FriendshipStatus.NONE, null)), 1, 1, 20)
        })
        vm.setQuery("Ма"); advanceTimeBy(300); runCurrent()
        vm.setQuery("Дм"); advanceTimeBy(300); runCurrent()
        old.complete(FriendsPage(listOf(SearchUser(peer, FriendshipStatus.NONE, null)), 1, 1, 20)); advanceUntilIdle()
        assertEquals("Дм", vm.state.value.query)
        assertEquals(listOf(third), vm.state.value.search.items.map { it.user })
    }

    @Test fun selfAndExistingRelationshipNeverSendRequests() = runTest {
        var sends = 0
        var status = FriendshipStatus.FRIENDS
        val vm = vm(object : Repository() {
            override suspend fun search(query: String, page: Int) = FriendsPage(listOf(SearchUser(peer, status, id)), 1, 1, 20)
            override suspend fun send(userId: UUID): FriendRequestEntry { sends++; return incoming }
        })
        vm.send(me.id)
        assertEquals("Нельзя добавить в друзья самого себя.", vm.state.value.message)
        vm.setQuery("Ма"); advanceUntilIdle(); vm.send(peer.id)
        assertEquals("Пользователь уже у вас в друзьях.", vm.state.value.message)
        for (next in listOf(FriendshipStatus.REQUEST_SENT, FriendshipStatus.REQUEST_RECEIVED)) {
            status = next; vm.selectTab(FriendsTab.SEARCH); vm.refresh(); advanceUntilIdle(); vm.send(peer.id)
            assertEquals("Запрос в друзья уже отправлен.", vm.state.value.message)
        }
        assertEquals(0, sends)
    }

    @Test fun doubleTapSendsOnceAndImmediatelyUpdatesSearchRelationship() = runTest {
        val pending = CompletableDeferred<FriendRequestEntry>()
        var sends = 0
        var status = FriendshipStatus.NONE
        val vm = vm(object : Repository() {
            override suspend fun search(query: String, page: Int) = FriendsPage(listOf(SearchUser(peer, status, id)), 1, 1, 20)
            override suspend fun send(userId: UUID): FriendRequestEntry {
                sends++
                val result = pending.await()
                status = FriendshipStatus.REQUEST_SENT
                return result
            }
        })
        vm.selectTab(FriendsTab.SEARCH); vm.setQuery("Ма"); advanceUntilIdle()
        vm.send(peer.id); vm.send(peer.id); runCurrent()
        assertEquals(1, sends)
        assertTrue(vm.state.value.busy)
        pending.complete(incoming.copy(from = me, to = peer)); advanceUntilIdle()
        assertFalse(vm.state.value.busy)
        assertEquals(FriendshipStatus.REQUEST_SENT, vm.state.value.search.items.single().status)
        vm.send(peer.id); assertEquals(1, sends)
    }

    @Test fun acceptingAnIncomingRequestRefreshesFriendsWithServerDateAndRejectsForeignRequest() = runTest {
        var accepted = false
        var calls = 0
        val foreign = incoming.copy(id = third.id, to = third)
        val vm = vm(object : Repository() {
            override suspend fun requests(direction: RequestDirection, page: Int) = FriendsPage(
                if (accepted) emptyList() else listOf(incoming, foreign), if (accepted) 0 else 2, 1, 20)
            override suspend fun friends(page: Int) = FriendsPage(
                if (accepted) listOf(FriendEntry(peer, time.plusDays(1))) else emptyList(), if (accepted) 1 else 0, 1, 20)
            override suspend fun accept(requestId: UUID): FriendRequestEntry { calls++; accepted = true; return incoming.copy(status = FriendRequestStatus.ACCEPTED) }
        })
        vm.selectTab(FriendsTab.INCOMING); advanceUntilIdle()
        vm.accept(foreign.id); advanceUntilIdle()
        assertEquals(0, calls)
        vm.accept(incoming.id); vm.accept(incoming.id); advanceUntilIdle()
        assertEquals(1, calls)
        assertTrue(vm.state.value.incoming.items.isEmpty())
        assertEquals(FriendEntry(peer, time.plusDays(1)), vm.state.value.friends.items.single())
    }

    @Test fun searchIncomingRequestCanBeDeclinedWithoutAddingFriendship() = runTest {
        var declined = false
        val vm = vm(object : Repository() {
            override suspend fun search(query: String, page: Int) = FriendsPage(listOf(SearchUser(peer,
                if (declined) FriendshipStatus.NONE else FriendshipStatus.REQUEST_RECEIVED, if (declined) null else id)), 1, 1, 20)
            override suspend fun decline(requestId: UUID): FriendRequestEntry { declined = true; return incoming.copy(status = FriendRequestStatus.DECLINED) }
        })
        vm.selectTab(FriendsTab.SEARCH); vm.setQuery("Ма"); advanceUntilIdle()
        vm.decline(id); advanceUntilIdle()
        assertTrue(declined)
        assertTrue(vm.state.value.friends.items.isEmpty())
        assertEquals(FriendshipStatus.NONE, vm.state.value.search.items.single().status)
        assertNull(vm.state.value.search.items.single().requestId)
    }

    @Test fun processedConflictRefreshesAuthoritativeListsAndRemovesObsoleteActions() = runTest {
        var processed = false
        var accepts = 0
        val vm = vm(object : Repository() {
            override suspend fun requests(direction: RequestDirection, page: Int) = FriendsPage(
                if (processed) emptyList() else listOf(incoming), if (processed) 0 else 1, 1, 20)
            override suspend fun friends(page: Int) = FriendsPage(
                if (processed) listOf(FriendEntry(peer, time)) else emptyList(), if (processed) 1 else 0, 1, 20)
            override suspend fun accept(requestId: UUID): FriendRequestEntry {
                accepts++; processed = true
                throw FriendApiException(409, "friend_request_not_pending", "Запрос уже обработан.")
            }
        })
        vm.selectTab(FriendsTab.INCOMING); advanceUntilIdle(); vm.accept(id); advanceUntilIdle()
        assertEquals("Запрос уже обработан.", vm.state.value.message)
        assertTrue(vm.state.value.incoming.items.isEmpty())
        assertEquals(peer, vm.state.value.friends.items.single().user)
        vm.accept(id); advanceUntilIdle()
        assertEquals(1, accepts)
    }

    @Test fun failedSecondPageKeepsRowsAndRetriesTheSamePageWithoutDuplicates() = runTest {
        val pages = mutableListOf<Int>()
        var fail = true
        val vm = vm(object : Repository() {
            override suspend fun friends(page: Int): FriendsPage<FriendEntry> {
                pages += page
                if (page == 2 && fail) throw IOException("Offline")
                return FriendsPage(listOf(FriendEntry(if (page == 1) peer else third, time)), 2, page, 1)
            }
        })
        vm.refresh(); advanceUntilIdle(); vm.loadMore(); advanceUntilIdle()
        assertEquals(listOf(peer), vm.state.value.friends.items.map { it.user })
        assertNotNull(vm.state.value.friends.error)
        assertEquals(2, vm.state.value.friends.nextPage)
        fail = false; vm.loadMore(); advanceUntilIdle()
        assertEquals(listOf(1, 2, 2), pages)
        assertEquals(listOf(peer, third), vm.state.value.friends.items.map { it.user })
        assertNull(vm.state.value.friends.nextPage)
    }

    @Test fun accountChangeDiscardsLateMutationAndAllPrivateState() = runTest {
        val pending = CompletableDeferred<FriendRequestEntry>()
        val vm = vm(object : Repository() {
            override suspend fun search(query: String, page: Int) = FriendsPage(listOf(SearchUser(peer, FriendshipStatus.NONE, null)), 1, 1, 20)
            override suspend fun send(userId: UUID): FriendRequestEntry = withContext(NonCancellable) { pending.await() }
        })
        vm.setQuery("Ма"); advanceUntilIdle(); vm.send(peer.id); runCurrent()
        vm.setAccount(third.id.toString())
        pending.complete(incoming.copy(from = me, to = peer)); advanceUntilIdle()
        assertEquals(third.id.toString(), vm.state.value.userId)
        assertFalse(vm.state.value.busy)
        assertTrue(vm.state.value.search.items.isEmpty())
        assertEquals("", vm.state.value.query)
        assertNull(vm.state.value.message)
    }

    @Test fun unauthorizedReadHidesCachedFriendsAndRequiresLogin() = runTest {
        val vm = vm(object : Repository() {
            override suspend fun friends(page: Int) = FriendsPage(listOf(FriendEntry(peer, time)), 1, 1, 20)
            override suspend fun requests(direction: RequestDirection, page: Int): FriendsPage<FriendRequestEntry> =
                throw FriendApiException(401, "invalid_token", "Войдите, чтобы продолжить.")
        })
        vm.refresh(); advanceUntilIdle()
        assertEquals(1, vm.state.value.friends.items.size)
        vm.selectTab(FriendsTab.INCOMING); advanceUntilIdle()
        assertTrue(vm.state.value.signInRequired)
        assertTrue(vm.state.value.friends.items.isEmpty())
    }

    @Test fun sendFailureKeepsSearchAndAllowsExplicitRetry() = runTest {
        var fail = true
        val vm = vm(object : Repository() {
            override suspend fun search(query: String, page: Int) = FriendsPage(listOf(SearchUser(peer, FriendshipStatus.NONE, null)), 1, 1, 20)
            override suspend fun send(userId: UUID): FriendRequestEntry {
                if (fail) throw IOException("Offline")
                return incoming.copy(from = me, to = peer)
            }
        })
        vm.setQuery("Ма"); advanceUntilIdle(); vm.send(peer.id); advanceUntilIdle()
        assertEquals("Не удалось отправить запрос в друзья. Попробуйте позже.", vm.state.value.message)
        assertEquals("Ма", vm.state.value.query)
        assertEquals(peer, vm.state.value.search.items.single().user)
        assertFalse(vm.state.value.busy)
        fail = false; vm.send(peer.id); advanceUntilIdle()
        assertEquals("Запрос в друзья отправлен.", vm.state.value.message)
    }
}
