package com.example.tusumba.ui.friends

import androidx.lifecycle.ViewModelStore
import com.example.tusumba.data.friends.ApiFriendsRepository
import com.example.tusumba.data.friends.FriendApiException
import com.example.tusumba.data.friends.FriendRequestStatus
import com.example.tusumba.data.friends.FriendsRepository
import com.example.tusumba.data.friends.FriendshipStatus
import com.example.tusumba.data.identity.api.DefaultApi
import com.example.tusumba.di.NetworkModule
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlin.time.Duration.Companion.seconds

/** Local HTTP contract flow; the shared fixture replaces Identity, not the ViewModel or repository. */
@OptIn(ExperimentalCoroutinesApi::class)
class FriendsFlowIntegrationTest {
    private val aliceId = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val bobId = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val friendshipDate = "2026-12-08T08:30:00+07:00"
    private val json = NetworkModule.provideJson()
    private val server = MockWebServer()
    private val clients = mutableListOf<OkHttpClient>()
    private val store = ViewModelStore()
    private lateinit var fixture: IdentityFixture
    private lateinit var aliceRepository: FriendsRepository
    private lateinit var bobRepository: FriendsRepository

    @Before fun setup() {
        Dispatchers.setMain(StandardTestDispatcher())
        fixture = IdentityFixture()
        server.dispatcher = fixture
        server.start()
        aliceRepository = repository("local-A")
        bobRepository = repository("local-B")
    }

    @After fun cleanup() {
        store.clear()
        clients.forEach {
            it.dispatcher.cancelAll()
            it.connectionPool.evictAll()
            it.dispatcher.executorService.shutdown()
        }
        server.shutdown()
        Dispatchers.resetMain()
    }

    @Test fun acceptanceRefreshesBothAccountsAndPreservesServerFriendshipDate() = runTest(timeout = 30.seconds) {
        val alice = viewModel("alice", aliceRepository)
        val bob = viewModel("bob", bobRepository)
        start(alice, aliceId); start(bob, bobId)

        alice.selectTab(FriendsTab.SEARCH)
        alice.setQuery("Bo")
        await(alice) { it.search.loaded && it.search.items.singleOrNull()?.status == FriendshipStatus.NONE }
        alice.send(bobId)
        await(alice) { !it.busy && it.search.items.singleOrNull()?.status == FriendshipStatus.REQUEST_SENT }
        alice.selectTab(FriendsTab.OUTGOING)
        val pending = await(alice) { it.outgoing.loaded && it.outgoing.items.singleOrNull()?.status == FriendRequestStatus.PENDING }
            .outgoing.items.single()

        // A sender cannot process a request addressed to the other authenticated account.
        apiError(404, "friend_request_not_found") { aliceRepository.accept(pending.id) }
        assertEquals(0, fixture.friendshipCount())
        bob.selectTab(FriendsTab.INCOMING)
        await(bob) { it.incoming.loaded && it.incoming.items.singleOrNull()?.id == pending.id }
        bob.accept(pending.id)
        val accepted = await(bob) { !it.busy && it.friends.items.singleOrNull()?.user?.id == aliceId && !it.friends.loading }
        assertEquals(OffsetDateTime.parse(friendshipDate), accepted.friends.items.single().since)
        await(bob) { it.incoming.loaded && !it.incoming.loading && it.incoming.items.isEmpty() }

        alice.selectTab(FriendsTab.FRIENDS)
        alice.refresh()
        val aliceFriends = await(alice) { !it.friends.loading && it.friends.items.singleOrNull()?.user?.id == bobId }
        assertEquals(OffsetDateTime.parse(friendshipDate), aliceFriends.friends.items.single().since)
        alice.selectTab(FriendsTab.OUTGOING)
        alice.refresh()
        await(alice) { !it.outgoing.loading && it.outgoing.items.singleOrNull()?.status == FriendRequestStatus.ACCEPTED }
        alice.selectTab(FriendsTab.SEARCH)
        alice.refresh()
        await(alice) { !it.search.loading && it.search.items.singleOrNull()?.status == FriendshipStatus.FRIENDS }

        apiError(409, "friend_request_not_pending") { bobRepository.accept(pending.id) }
        assertEquals(1, fixture.friendshipCount())
        assertEquals(1, fixture.acceptanceCount())
    }

    @Test fun declineCreatesNoFriendshipAndAllowsAnotherRequest() = runTest(timeout = 30.seconds) {
        val alice = viewModel("alice", aliceRepository)
        val bob = viewModel("bob", bobRepository)
        start(alice, aliceId); start(bob, bobId)
        alice.selectTab(FriendsTab.SEARCH)
        alice.setQuery("Bo")
        await(alice) { it.search.loaded && it.search.items.singleOrNull()?.status == FriendshipStatus.NONE }
        alice.send(bobId)
        await(alice) { !it.busy && it.search.items.singleOrNull()?.status == FriendshipStatus.REQUEST_SENT }
        bob.selectTab(FriendsTab.INCOMING)
        val requestId = await(bob) { it.incoming.loaded && it.incoming.items.size == 1 }.incoming.items.single().id
        bob.decline(requestId)
        await(bob) { !it.busy && !it.incoming.loading && it.incoming.items.isEmpty() }
        assertTrue(bob.state.value.friends.items.isEmpty())

        alice.selectTab(FriendsTab.OUTGOING)
        await(alice) { it.outgoing.loaded && it.outgoing.items.singleOrNull()?.status == FriendRequestStatus.DECLINED }
        alice.selectTab(FriendsTab.FRIENDS)
        alice.refresh()
        await(alice) { !it.friends.loading && it.friends.loaded && it.friends.items.isEmpty() }
        alice.selectTab(FriendsTab.SEARCH)
        alice.refresh()
        val available = await(alice) { !it.search.loading && it.search.items.singleOrNull()?.status == FriendshipStatus.NONE }
        assertNull(available.search.items.single().requestId)
        alice.send(bobId)
        await(alice) { !it.busy && it.search.items.singleOrNull()?.status == FriendshipStatus.REQUEST_SENT }
        val outgoing = await(alice) { !it.outgoing.loading && it.outgoing.items.size == 2 }.outgoing.items
        assertEquals(listOf(FriendRequestStatus.PENDING, FriendRequestStatus.DECLINED), outgoing.map { it.status })
        assertNotEquals(requestId, outgoing.first().id)
        assertEquals(0, fixture.friendshipCount())
    }

    private fun repository(token: String): FriendsRepository {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer $token").build())
        }.build().also { clients += it }
        val api = Retrofit.Builder().baseUrl(server.url("/"))
            .client(client).addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(DefaultApi::class.java)
        return ApiFriendsRepository(api, json)
    }

    private fun viewModel(key: String, repository: FriendsRepository) = FriendsViewModel(repository).also { store.put(key, it) }

    private suspend fun start(vm: FriendsViewModel, id: UUID) {
        vm.onResume(id.toString())
        await(vm) { it.friends.loaded && !it.friends.loading }
    }

    private suspend fun await(vm: FriendsViewModel, predicate: (FriendsUiState) -> Boolean): FriendsUiState =
        // Retrofit resumes from real HTTP threads; use a real timeout rather than advancing virtual polling delays.
        withContext(Dispatchers.Default) { withTimeout(10.seconds) { vm.state.first(predicate) } }

    private suspend fun apiError(status: Int, code: String, call: suspend () -> Any) {
        try { call(); fail("Expected $code") } catch (error: FriendApiException) {
            assertEquals(status, error.status)
            assertEquals(code, error.code)
        }
    }

    private data class Request(val id: UUID, val from: UUID, val to: UUID, var status: String = "pending")

    private inner class IdentityFixture : Dispatcher() {
        private val names = mapOf(aliceId to "Alice", bobId to "Bob")
        private val requests = mutableListOf<Request>()
        private val friendships = mutableSetOf<Set<UUID>>()
        private var acceptances = 0

        @Synchronized fun friendshipCount() = friendships.size
        @Synchronized fun acceptanceCount() = acceptances

        @Synchronized override fun dispatch(request: RecordedRequest): MockResponse {
            val me = when (request.getHeader("Authorization")) {
                "Bearer local-A" -> aliceId
                "Bearer local-B" -> bobId
                else -> return error(401, "not_authenticated")
            }
            val url = request.requestUrl ?: return error(404, "not_found")
            val path = url.encodedPath
            if (request.method == "GET") return when (path) {
                "/v1/users" -> page(request, names.filter { (id, name) ->
                    id != me && name.contains(url.queryParameter("query").orEmpty(), ignoreCase = true)
                }.map { (id, _) ->
                    val pending = requests.find { it.status == "pending" && setOf(it.from, it.to) == setOf(me, id) }
                    val status = when {
                        setOf(me, id) in friendships -> "friends"
                        pending == null -> "none"
                        pending.from == me -> "request_sent"
                        else -> "request_received"
                    }
                    """{"id":"$id","nickname":"${names.getValue(id)}","friendship_status":"$status","friend_request_id":${pending?.let { "\"${it.id}\"" } ?: "null"}}"""
                })
                "/v1/me/friends" -> page(request, friendships.filter { me in it }.map { pair ->
                    """{"user":${user(pair.single { it != me })},"since":"$friendshipDate"}"""
                })
                "/v1/friend-requests" -> page(request, requests.asReversed().filter {
                    if (url.queryParameter("direction") == "outgoing") it.from == me else it.to == me && it.status == "pending"
                }.map { entry(it) })
                else -> error(404, "not_found")
            }
            if (request.method != "POST") return error(404, "not_found")
            if (path == "/v1/friend-requests") {
                val target = UUID.fromString(json.parseToJsonElement(request.body.readUtf8()).jsonObject.getValue("to_user_id").jsonPrimitive.content)
                if (target == me) return error(422, "cannot_friend_self")
                if (target !in names) return error(404, "user_not_found")
                if (setOf(me, target) in friendships) return error(409, "already_friends")
                if (requests.any { it.status == "pending" && setOf(it.from, it.to) == setOf(me, target) }) return error(409, "friend_request_already_exists")
                val created = Request(UUID(0, requests.size.toLong() + 100), me, target)
                requests += created
                return response(entry(created), 201)
            }
            val parts = path.split('/')
            if (parts.size == 5 && parts[2] == "friend-requests" && parts[4] in setOf("accept", "decline")) {
                val found = requests.find { it.id.toString() == parts[3] && it.to == me }
                    ?: return error(404, "friend_request_not_found")
                if (found.status != "pending") return error(409, "friend_request_not_pending")
                found.status = if (parts[4] == "accept") "accepted" else "declined"
                if (found.status == "accepted") { friendships += setOf(found.from, found.to); acceptances++ }
                return response(entry(found))
            }
            return error(404, "not_found")
        }

        private fun page(request: RecordedRequest, items: List<String>): MockResponse {
            val page = request.requestUrl?.queryParameter("page")?.toInt() ?: 1
            val size = request.requestUrl?.queryParameter("size")?.toInt() ?: 20
            return response("""{"items":[${items.drop((page - 1) * size).take(size).joinToString(",")}],"total":${items.size},"page":$page,"size":$size}""")
        }
        private fun user(id: UUID) = """{"id":"$id","nickname":"${names.getValue(id)}"}"""
        private fun entry(request: Request) = """{"id":"${request.id}","from_user":${user(request.from)},"to_user":${user(request.to)},"status":"${request.status}","created_at":"2026-12-08T01:00:00Z"}"""
        private fun error(status: Int, code: String) = response("""{"error":{"code":"$code","message":"$code"}}""", status)
        private fun response(body: String, status: Int = 200) = MockResponse().setResponseCode(status)
            .setHeader("Content-Type", "application/json").setBody(body)
    }
}
