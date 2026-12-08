package com.example.tusumba.data.friends

import com.example.tusumba.data.identity.api.DefaultApi
import com.example.tusumba.di.NetworkModule
import io.mockk.coEvery
import io.mockk.mockk
import java.io.IOException
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class ApiFriendsRepositoryTest {
    private val server = MockWebServer()
    private val json = NetworkModule.provideJson()
    private lateinit var repository: FriendsRepository
    private val self = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val other = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val third = UUID.fromString("00000000-0000-0000-0000-000000000003")
    private val requestId = UUID.fromString("00000000-0000-0000-0000-000000000004")

    @Before fun setup() {
        server.start()
        val api = Retrofit.Builder().baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer test-access").build())
            }.build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build().create(DefaultApi::class.java)
        repository = ApiFriendsRepository(api, json)
    }

    @After fun cleanup() { server.shutdown() }

    private fun response(body: String, status: Int = 200) = MockResponse().setResponseCode(status)
        .setHeader("Content-Type", "application/json").setBody(body)

    private fun user(id: UUID, nickname: String = "Друг") = """{"id":"$id","nickname":"$nickname"}"""

    private fun request(status: String = "pending") = """{"id":"$requestId","from_user":${user(self, "Я")},"to_user":${user(other)},"status":"$status","created_at":"2026-12-08T01:00:00Z"}"""

    @Test fun searchUsesNicknameQueryPaginationAndEveryFriendshipStatus() = runTest {
        val statuses = listOf("none", "request_sent", "request_received", "friends")
        val items = statuses.mapIndexed { index, status ->
            """{"id":"${UUID(0, (index + 10).toLong())}","nickname":"Друг $index","friendship_status":"$status","friend_request_id":${if (index in 1..2) "\"$requestId\"" else "null"}}"""
        }
        server.enqueue(response("""{"items":[${items.joinToString(",")}],"total":24,"page":2,"size":20}"""))
        val page = repository.search(" ко ", 2)
        val recorded = server.takeRequest()
        assertEquals("/v1/users", recorded.requestUrl?.encodedPath)
        assertEquals("ко", recorded.requestUrl?.queryParameter("query"))
        assertEquals("2", recorded.requestUrl?.queryParameter("page"))
        assertEquals("20", recorded.requestUrl?.queryParameter("size"))
        assertEquals("Bearer test-access", recorded.getHeader("Authorization"))
        assertEquals(FriendshipStatus.entries, page.items.map { it.status })
        assertEquals(listOf(null, requestId, requestId, null), page.items.map { it.requestId })
        assertNull(page.nextPage)
    }

    @Test fun friendsPreserveServerOrderAndDatesAndExposeNextPage() = runTest {
        server.enqueue(response("""{"items":[{"user":${user(third, "Недавно добавленный")},"since":"2026-12-08T03:00:00Z"},{"user":${user(other, "Ранее добавленный")},"since":"2026-12-01T04:30:00+07:00"}],"total":21,"page":1,"size":20}"""))
        val page = repository.friends()
        assertEquals(listOf(third, other), page.items.map { it.user.id })
        assertEquals(OffsetDateTime.parse("2026-12-01T04:30:00+07:00"), page.items.last().since)
        assertEquals(2, page.nextPage)
        assertEquals("/v1/me/friends?page=1&size=20", server.takeRequest().path)
        server.enqueue(response("""{"items":[],"total":0,"page":1,"size":20}"""))
        assertTrue(repository.friends().items.isEmpty())
    }

    @Test fun incomingAndOutgoingListsKeepRequestParticipantsDatesAndStatuses() = runTest {
        server.enqueue(response("""{"items":[${request()}],"total":1,"page":1,"size":20}"""))
        val incoming = repository.requests(RequestDirection.INCOMING).items.single()
        assertEquals("incoming", server.takeRequest().requestUrl?.queryParameter("direction"))
        assertEquals(FriendUser(self, "Я"), incoming.from)
        assertEquals(FriendUser(other, "Друг"), incoming.to)
        assertEquals(OffsetDateTime.parse("2026-12-08T01:00:00Z"), incoming.createdAt)
        server.enqueue(response("""{"items":[${request()},${request("accepted")},${request("declined")}],"total":3,"page":2,"size":20}"""))
        val outgoing = repository.requests(RequestDirection.OUTGOING, 2)
        val recorded = server.takeRequest()
        assertEquals("/v1/friend-requests", recorded.requestUrl?.encodedPath)
        assertEquals("outgoing", recorded.requestUrl?.queryParameter("direction"))
        assertEquals("2", recorded.requestUrl?.queryParameter("page"))
        assertEquals(listOf(FriendRequestStatus.PENDING, FriendRequestStatus.ACCEPTED, FriendRequestStatus.DECLINED), outgoing.items.map { it.status })
    }

    @Test fun sendAcceptAndDeclineUseGeneratedIdentityEndpoints() = runTest {
        server.enqueue(response(request(), 201))
        assertEquals(FriendRequestStatus.PENDING, repository.send(other).status)
        val sent = server.takeRequest()
        assertEquals("POST", sent.method)
        assertEquals("/v1/friend-requests", sent.path)
        assertEquals(other.toString(), json.parseToJsonElement(sent.body.readUtf8()).jsonObject.getValue("to_user_id").jsonPrimitive.content)
        server.enqueue(response(request("accepted")))
        assertEquals(FriendRequestStatus.ACCEPTED, repository.accept(requestId).status)
        val accepted = server.takeRequest()
        assertEquals("POST", accepted.method)
        assertEquals("/v1/friend-requests/$requestId/accept", accepted.path)
        assertEquals(0L, accepted.body.size)
        server.enqueue(response(request("declined")))
        assertEquals(FriendRequestStatus.DECLINED, repository.decline(requestId).status)
        val declined = server.takeRequest()
        assertEquals("POST", declined.method)
        assertEquals("/v1/friend-requests/$requestId/decline", declined.path)
    }

    @Test fun knownSendErrorsUseExactRequirementMessages() = runTest {
        val cases = listOf(
            Triple(409, "already_friends", "Пользователь уже у вас в друзьях."),
            Triple(409, "friend_request_already_exists", "Запрос в друзья уже отправлен."),
            Triple(404, "user_not_found", "Пользователь не найден."),
            Triple(422, "cannot_friend_self", "Нельзя добавить в друзья самого себя."),
        )
        for ((status, code, message) in cases) {
            server.enqueue(response("""{"error":{"code":"$code","message":"server text"}}""", status))
            try { repository.send(other); fail() } catch (error: FriendApiException) {
                assertEquals(status, error.status)
                assertEquals(code, error.code)
                assertEquals(message, error.message)
            }
        }
    }

    @Test fun processedOrUnavailableRequestsDoNotInventANewDecision() = runTest {
        for ((status, code, message) in listOf(
            Triple(409, "friend_request_not_pending", "Запрос уже обработан."),
            Triple(404, "friend_request_not_found", "Запрос в друзья не найден."),
        )) {
            server.enqueue(response("""{"error":{"code":"$code","message":"server text"}}""", status))
            try { repository.accept(requestId); fail() } catch (error: FriendApiException) {
                assertEquals(code, error.code)
                assertEquals(message, error.message)
            }
        }
    }

    @Test fun unauthorizedListDoesNotFallBackToGuestRequest() = runTest {
        server.enqueue(response("""{"error":{"code":"token_expired","message":"Expired"}}""", 401))
        try { repository.friends(); fail() } catch (error: FriendApiException) {
            assertEquals(401, error.status)
            assertEquals("Войдите, чтобы продолжить.", error.message)
        }
        assertEquals(1, server.requestCount)
    }

    @Test fun sendServerFailureAndTransportFailureUseExactRetryMessage() = runTest {
        server.enqueue(response("<html>upstream details</html>", 502))
        try { repository.send(other); fail() } catch (error: IOException) {
            assertEquals("Не удалось отправить запрос в друзья. Попробуйте позже.", error.message)
        }
        val api = mockk<DefaultApi>()
        coEvery { api.createFriendRequest(any()) } throws IOException("Socket unavailable")
        try { ApiFriendsRepository(api, json).send(other); fail() } catch (error: IOException) {
            assertEquals("Не удалось отправить запрос в друзья. Попробуйте позже.", error.message)
        }
    }

    @Test fun malformedResponsesAndWrongPageAreRetryableFailures() = runTest {
        val bodies = listOf(
            """{"items":[],"total":0,"page":0,"size":20}""",
            """{"items":[],"total":0,"page":2,"size":20}""",
            """{"items":[],"total":0,"page":1,"size":0}""",
            """{"items":[{"user":${user(other)},"since":"invalid-date"}],"total":1,"page":1,"size":20}""",
            """{"items":[{"user":{"id":"invalid-uuid","nickname":"Имя"},"since":"2026-12-08T00:00:00Z"}],"total":1,"page":1,"size":20}""",
        )
        for (body in bodies) {
            server.enqueue(response(body))
            try { repository.friends(); fail() } catch (error: IOException) {
                assertEquals("Не удалось загрузить список друзей. Попробуйте позже.", error.message)
            }
        }
    }
}
