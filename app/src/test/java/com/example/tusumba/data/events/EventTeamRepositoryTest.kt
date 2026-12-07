package com.example.tusumba.data.events

import com.example.tusumba.data.events.api.TeamApi
import com.example.tusumba.data.events.model.TeamMember
import com.example.tusumba.data.events.model.TeamRole
import com.example.tusumba.data.identity.api.DefaultApi as IdentityApi
import com.example.tusumba.data.identity.model.UserSearchItem
import com.example.tusumba.data.local.TokenManager
import com.example.tusumba.data.network.AuthInterceptor
import com.example.tusumba.di.NetworkModule
import io.mockk.every
import io.mockk.mockk
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class EventTeamRepositoryTest {
    private val server = MockWebServer()
    private val event = UUID.randomUUID()
    private val host = UUID.randomUUID()
    private val guest = UUID.randomUUID()
    private val invite = UUID.randomUUID()
    private val teamPath = "/v1/events/$event/team"
    private val incomingPath = "/v1/team-invitations"
    private val session = mockk<TokenManager>()
    private lateinit var teams: EventTeamRepository

    @Before
    fun setUp() {
        server.start()
        every { session.getAccessToken() } returns "owner-test-token"
        val json = NetworkModule.provideJson()
        val retrofit =
            Retrofit.Builder()
                .baseUrl(server.url("/"))
                .client(OkHttpClient.Builder().addInterceptor(AuthInterceptor(session)).build())
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
        teams =
            EventTeamRepository(
                retrofit.create(TeamApi::class.java),
                retrofit.create(IdentityApi::class.java),
                json,
            )
    }

    @After fun tearDown() = server.shutdown()

    @Test
    fun invitingByNicknameAndAcceptingUsesSeparateAccountsAndTeamMatchesServer() = runTest {
        respond(
            """{"items":[{"id":"$guest","nickname":"anna","friendship_status":"none","friend_request_id":null}],"total":1,"page":1,"size":20}"""
        )
        respond(invitation(), 201)
        respond("""{"items":[${invitation()}],"total":1,"page":1,"size":100}""")
        respond(member(guest, "editor"))
        respond(
            """{"event_id":"$event","members":[${member(host, "owner")},${member(guest, "editor")}],"invitations":[]}"""
        )
        val user = teams.searchUsers("ann", 1).items.single()
        teams.inviteUser(event, user, TeamRole.editor)
        every { session.getAccessToken() } returns "guest-test-token"
        val found = teams.getInvitations().single()
        assertEquals("Лекция", found.eventTitle)
        teams.reply(found.id, accept = true)
        every { session.getAccessToken() } returns "owner-test-token"
        val current = teams.getTeam(event, mapOf(host to "alex", guest to user.nickname))
        assertEquals(TeamRole.editor, current.team.members.single { it.userId == guest }.role)

        request("GET", "/v1/users?query=ann&page=1&size=20", token = "owner")
        request(
            "POST",
            "$teamPath/invitations",
            """{"user_id":"$guest","role":"editor"}""",
            "owner",
        )
        request("GET", "$incomingPath?page=1&size=100", token = "guest")
        request("POST", "$incomingPath/$invite/accept", token = "guest")
        request("GET", teamPath, token = "owner")
    }

    @Test
    fun emailInvitationSendsOnlyEmailAndDeclineAcceptsEmptyResponse() = runTest {
        respond(invitation(email = "anna@example.org"), 201)
        val sent = teams.inviteEmail(event, "anna@example.org", TeamRole.editor)
        assertEquals("anna@example.org", sent.inviteeEmail)
        assertNull(sent.inviteeUserId)
        request("POST", "$teamPath/invitations", """{"email":"anna@example.org","role":"editor"}""")

        respond("", 204)
        teams.reply(invite, accept = false)
        request("POST", "$incomingPath/$invite/decline")
    }

    @Test
    fun propagatesDuplicateRoleForbiddenAndLastOwnerErrors() = runTest {
        respond(
            """{"error":{"code":"already_in_team","message":"Пользователь уже состоит в команде.","details":[{"field":"role","message":"admin"}]}}""",
            409,
        )
        respond(
            """{"error":{"code":"invitation_already_sent","message":"Приглашение уже ожидает ответа."}}""",
            409,
        )
        respond(
            """{"error":{"code":"forbidden","message":"У вас нет прав на управление командой мероприятия."}}""",
            403,
        )
        repeat(2) {
            respond(
                """{"error":{"code":"last_owner","message":"Нельзя удалить или понизить последнего владельца."}}""",
                409,
            )
        }

        val user =
            UserSearchItem(
                id = guest,
                nickname = "anna",
                friendshipStatus = UserSearchItem.FriendshipStatus.none,
                friendRequestId = null,
            )
        val duplicate =
            assertFailsWith<EventTeamRequestException> {
                teams.inviteUser(event, user, TeamRole.owner)
            }
        assertEquals("already_in_team", duplicate.code)
        assertEquals(TeamRole.admin, duplicate.existingRole)
        val pending =
            assertFailsWith<EventTeamRequestException> {
                teams.inviteUser(event, user, TeamRole.owner)
            }
        assertEquals("invitation_already_sent", pending.code)
        val forbidden =
            assertFailsWith<EventTeamRequestException> { teams.getTeam(event, emptyMap()) }
        assertEquals(403, forbidden.status)
        val owner = NetworkModule.provideJson().decodeFromString<TeamMember>(member(host, "owner"))
        assertEquals(
            "last_owner",
            assertFailsWith<EventTeamRequestException> {
                    teams.updateMember(event, owner, TeamRole.editor)
                }
                .code,
        )
        assertEquals(
            "last_owner",
            assertFailsWith<EventTeamRequestException> { teams.removeMember(event, owner) }.code,
        )

        repeat(2) {
            request("POST", "$teamPath/invitations", """{"user_id":"$guest","role":"owner"}""")
        }
        request("GET", teamPath)
        request("PATCH", "$teamPath/$host", """{"role":"editor"}""")
        request("DELETE", "$teamPath/$host")
    }

    @Test
    fun incomingListIncludesLaterPages() = runTest {
        val otherInvite = UUID.randomUUID()
        respond("""{"items":[${invitation()}],"total":2,"page":1,"size":1}""")
        respond("""{"items":[${invitation(id = otherInvite)}],"total":2,"page":2,"size":1}""")
        assertEquals(listOf(invite, otherInvite), teams.getInvitations().map { it.id })
        request("GET", "$incomingPath?page=1&size=100")
        request("GET", "$incomingPath?page=2&size=100")
    }

    @Test
    fun teamStillLoadsWhenPublicNicknameLookupIsUnavailable() = runTest {
        respond(
            """{"event_id":"$event","members":[${member(host, "owner")},${member(guest, "editor")}],"invitations":[]}"""
        )
        respond("""{"error":{"code":"not_found","message":"Not Found"}}""", 404)
        val current = teams.getTeam(event, mapOf(host to "alex"))
        assertEquals(2, current.team.members.size)
        assertEquals(mapOf(host to "alex"), current.nicknames)
        request("GET", teamPath)
        request("GET", "/v1/users/$guest")
    }

    private fun respond(body: String, status: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(status).setBody(body))
    }

    private fun request(
        method: String,
        path: String,
        body: String? = null,
        token: String = "owner",
    ) {
        val request = checkNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        assertEquals(method, request.method)
        assertEquals(path, request.path)
        assertEquals("Bearer $token-test-token", request.getHeader("Authorization"))
        if (body != null) {
            assertEquals(
                Json.parseToJsonElement(body),
                Json.parseToJsonElement(request.body.readUtf8()),
            )
        }
    }

    private fun invitation(id: UUID = invite, email: String? = null): String {
        val recipient =
            if (email == null) """"invitee_user_id":"$guest","invitee_email":null"""
            else """"invitee_user_id":null,"invitee_email":"$email""""
        return """{"id":"$id","event_id":"$event","event_title":"Лекция",$recipient,"role":"editor","status":"pending","invited_by":"$host"}"""
    }

    private fun member(id: UUID, role: String) =
        """{"event_id":"$event","user_id":"$id","role":"$role","added_at":"2026-12-07T04:00:00Z"}"""
}
