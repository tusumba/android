package com.example.tusumba.data.applications

import com.example.tusumba.data.events.api.ClubsApi
import com.example.tusumba.di.NetworkModule
import java.util.UUID
import kotlinx.coroutines.test.runTest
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

class OrganizerClubsRepositoryTest {
    private val server = MockWebServer()
    private lateinit var repository: OrganizerClubsRepository
    private val first = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val other = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val last = UUID.fromString("00000000-0000-0000-0000-000000000003")

    @Before fun setup() {
        server.start()
        val api = Retrofit.Builder().baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("Authorization", "Bearer owner").build())
            }.build())
            .addConverterFactory(NetworkModule.provideJson().asConverterFactory("application/json".toMediaType()))
            .build().create(ClubsApi::class.java)
        repository = ApiOrganizerClubsRepository(api)
    }
    @After fun cleanup() { server.shutdown() }

    private fun response(body: String, status: Int = 200) = MockResponse().setResponseCode(status)
        .setHeader("Content-Type", "application/json").setBody(body)
    private fun card(id: UUID, name: String = "Секция") = """{"id":"$id","name":"$name","description":"Описание"}"""
    private fun detail(id: UUID, admin: Boolean) = """{"id":"$id","name":"Секция $id","description":"Описание","current_version_id":"$id","version_no":1,"is_admin":$admin}"""

    @Test fun scansAllPagesAndReturnsOnlyAdministeredClubsWithAuthenticatedRequests() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                assertEquals("Bearer owner", request.getHeader("Authorization"))
                return when (request.path) {
                    "/v1/clubs?page=1&size=100" -> response("""{"items":[${card(first)},${card(other)}],"total":3,"page":1,"size":2}""")
                    "/v1/clubs?page=2&size=100" -> response("""{"items":[${card(last)}],"total":3,"page":2,"size":2}""")
                    "/v1/clubs/$first" -> response(detail(first, true))
                    "/v1/clubs/$other" -> response(detail(other, false))
                    "/v1/clubs/$last" -> response(detail(last, true))
                    else -> response("{}", 404)
                }
            }
        }
        assertEquals(setOf(first, last), repository.load().map { it.id }.toSet())
        assertEquals(5, server.requestCount)
    }

    @Test fun disappearingClubIsSkippedRatherThanOfferedToTheUser() = runTest {
        server.enqueue(response("""{"items":[${card(first)}],"total":1,"page":1,"size":100}"""))
        server.enqueue(response("{}", 404))
        assertTrue(repository.load().isEmpty())
    }

    @Test fun permissionFailureDoesNotReturnAPartialOrGuestList() = runTest {
        for (status in listOf(401, 503)) {
            server.enqueue(response("""{"items":[${card(first)}],"total":1,"page":1,"size":100}"""))
            server.enqueue(response("{}", status))
            try { repository.load(); fail("Must not offer unverified clubs") }
            catch (error: ApplicationFailure) { assertEquals(status, error.status) }
        }
    }

    @Test fun repeatedPageCannotLoopForever() = runTest {
        val page = """{"items":[${card(first)}],"total":101,"page":1,"size":100}"""
        server.enqueue(response(page))
        server.enqueue(response(detail(first, true)))
        server.enqueue(response(page))
        try { repository.load(); fail() } catch (_: java.io.IOException) { }
        assertEquals(3, server.requestCount)
    }
}
