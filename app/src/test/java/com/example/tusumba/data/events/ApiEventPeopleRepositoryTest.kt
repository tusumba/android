package com.example.tusumba.data.events

import com.example.tusumba.data.events.model.Organizer
import com.example.tusumba.di.EventPeopleModule
import com.example.tusumba.di.NetworkModule
import java.util.UUID
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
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

class ApiEventPeopleRepositoryTest {
    private val firstUser = UUID.randomUUID()
    private val secondUser = UUID.randomUUID()
    private val responses = mutableMapOf<String, MockResponse>()
    private lateinit var server: MockWebServer
    private lateinit var repository: EventPeopleRepository

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse =
                    responses[request.path] ?: MockResponse().setResponseCode(404)
            }
        server.start()
        val retrofit =
            Retrofit.Builder()
                .baseUrl(server.url("/"))
                .addConverterFactory(
                    NetworkModule.provideJson().asConverterFactory("application/json".toMediaType())
                )
                .build()
        repository = EventPeopleModule.providePeopleRepository(retrofit)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun clubOrganizerUsesTheEventsNameWithoutLookingUpAPersonalProfile() = runTest {
        assertEquals(
            "Научный клуб",
            repository.getOrganizerName(Organizer(Organizer.Type.club, clubName = "Научный клуб")),
        )
        assertEquals(0, server.requestCount)
    }

    @Test
    fun userOrganizerLoadsOnlyThePublicNickname() = runTest {
        responses["/v1/users/$firstUser"] = json("""{"id":"$firstUser","nickname":"Организатор"}""")
        assertEquals(
            "Организатор",
            repository.getOrganizerName(Organizer(Organizer.Type.user, userId = firstUser)),
        )
        assertEquals("/v1/users/$firstUser", server.takeRequest().path)
    }

    @Test
    fun unavailableOrMismatchedPublicProfileDoesNotInventAnOrganizerName() = runTest {
        assertNull(repository.getOrganizerName(Organizer(Organizer.Type.user, userId = firstUser)))
        responses["/v1/users/$firstUser"] = json("""{"id":"$secondUser","nickname":"Другой"}""")
        assertNull(repository.getOrganizerName(Organizer(Organizer.Type.user, userId = firstUser)))
    }

    private fun json(body: String) =
        MockResponse().setHeader("Content-Type", "application/json").setBody(body)
}
