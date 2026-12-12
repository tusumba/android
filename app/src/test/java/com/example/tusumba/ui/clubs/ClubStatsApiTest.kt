package com.example.tusumba.ui.clubs

import androidx.lifecycle.SavedStateHandle
import com.example.tusumba.data.events.api.StatsApi
import com.example.tusumba.di.ClubsModule
import com.example.tusumba.di.NetworkModule
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ClubStatsApiTest {
    private val clubId = "e7108803-5f73-4fd6-9262-a2dbb7ce3223"
    private val server = MockWebServer()
    private lateinit var api: StatsApi

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        server.start()
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(NetworkModule.provideJson().asConverterFactory("application/json".toMediaType()))
            .build()
        api = ClubsModule.provideStatsApi(retrofit)
    }

    @After
    fun tearDown() {
        server.shutdown()
        Dispatchers.resetMain()
    }

    @Test
    fun readsTotalsAndPaidAndFreeRowsFromStatsEndpoint() = runTest(timeout = 15.seconds) {
        enqueue("""
            {
                "club_id":"$clubId","events_total":2,"participants_total":17,
                "tickets_sold_total":6,"revenue_total":{"amount":123450,"currency":"RUB"},
                "partial":false,"updated_at":"2026-12-12T10:00:00+07:00",
                "events":[
                    {"event_id":"00000000-0000-0000-0000-000000000001","title":"Турнир",
                     "date":"2026-12-11","is_free":false,"participants":6,"tickets_sold":6,
                     "revenue":{"amount":123450,"currency":"RUB"}},
                    {"event_id":"00000000-0000-0000-0000-000000000002","title":"Тренировка",
                     "date":"2026-12-10","is_free":true,"participants":11}
                ]
            }
        """.trimIndent())

        val stats = (viewModel().refreshAndAwait() as ClubStatsContent.Loaded).stats
        val request = requireNotNull(server.takeRequest(1, TimeUnit.SECONDS))
        assertEquals("GET", request.method)
        assertEquals("/v1/clubs/$clubId/stats", request.path)
        assertEquals(2, stats.eventsTotal)
        assertEquals(17, stats.participantsTotal)
        assertEquals(6, stats.ticketsSoldTotal)
        assertEquals(123450, stats.revenueTotal?.amount)
        val (paid, free) = stats.events
        assertEquals(6, paid.participants)
        assertEquals(6, paid.ticketsSold)
        assertEquals(123450, paid.revenue?.amount)
        assertEquals(11, free.participants)
        assertNull(free.ticketsSold)
        assertNull(free.revenue)
    }

    @Test
    fun keepsPartialValuesAndAcceptsEmptyResponse() = runTest(timeout = 15.seconds) {
        enqueue("""
            {"club_id":"$clubId","events_total":1,"participants_total":null,"partial":true,
             "updated_at":"2026-12-12T10:00:00+07:00","events":[
                 {"event_id":"00000000-0000-0000-0000-000000000001","title":"Турнир",
                  "date":"2026-12-11","is_free":false,"participants":null,"tickets_sold":0}
             ]}
        """.trimIndent())
        enqueue("""
            {"club_id":"$clubId","events_total":0,"participants_total":0,"partial":false,
             "updated_at":"2026-12-12T10:00:00+07:00","events":[]}
        """.trimIndent())
        val viewModel = viewModel()

        val partial = (viewModel.refreshAndAwait() as ClubStatsContent.Loaded).stats
        assertTrue(partial.partial)
        assertNull(partial.participantsTotal)
        assertNull(partial.events.single().participants)
        assertEquals(0, partial.events.single().ticketsSold)
        val empty = (viewModel.refreshAndAwait() as ClubStatsContent.Loaded).stats
        assertEquals(0, empty.eventsTotal)
        assertTrue(empty.events.isEmpty())
    }

    @Test
    fun handlesForbiddenUnavailableAndInvalidResponses() = runTest(timeout = 15.seconds) {
        val viewModel = viewModel()
        viewModel.refresh(null)
        assertEquals(ClubStatsContent.Forbidden, viewModel.state.value.content)
        assertEquals(0, server.requestCount)

        server.enqueue(MockResponse().setResponseCode(401))
        server.enqueue(MockResponse().setResponseCode(403))
        server.enqueue(MockResponse().setResponseCode(503))
        enqueue("{}")
        assertEquals(ClubStatsContent.Forbidden, viewModel.refreshAndAwait())
        assertEquals(ClubStatsContent.Forbidden, viewModel.refreshAndAwait())
        assertEquals(ClubStatsContent.Unavailable, viewModel.refreshAndAwait())
        assertEquals(ClubStatsContent.Error, viewModel.refreshAndAwait())
    }

    private fun viewModel() = ClubStatsViewModel(SavedStateHandle(mapOf("clubId" to clubId)), api)

    private suspend fun ClubStatsViewModel.refreshAndAwait(): ClubStatsContent {
        refresh("admin")
        return state.first { it.content != ClubStatsContent.Loading }.content
    }

    private fun enqueue(body: String) {
        server.enqueue(MockResponse().setHeader("Content-Type", "application/json").setBody(body))
    }
}
