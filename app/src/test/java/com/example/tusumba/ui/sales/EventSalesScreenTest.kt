package com.example.tusumba.ui.sales

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import com.example.tusumba.di.NetworkModule
import java.util.UUID
import java.util.concurrent.TimeUnit
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru-rRU")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EventSalesScreenTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val server = MockWebServer()
    private val eventId = UUID.randomUUID()

    @Test
    fun displaysTwoSoldTicketsAndOneThousandRublesFromTheApi() {
        server.enqueue(statistics(2, 100000))
        openScreen()

        awaitText("Продано билетов: 2")
        compose.onNodeWithText("Сумма продаж: 1000 ₽").assertIsDisplayed()
        val request = checkNotNull(server.takeRequest(5, TimeUnit.SECONDS))
        assertEquals("GET", request.method)
        assertEquals("/v1/events/$eventId/stats/sales", request.path)
    }

    @Test
    fun displaysZeroTotalsWhenThereAreNoSales() {
        server.enqueue(statistics(0, 0))
        openScreen()

        awaitText("Продаж пока нет.")
        compose.onNodeWithText("Продано билетов: 0").assertIsDisplayed()
        compose.onNodeWithText("Сумма продаж: 0 ₽").assertIsDisplayed()
    }

    @Test
    fun displaysBothErrorMessagesAndReloadsOnRetry() {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(500))
        server.enqueue(statistics(2, 95050))
        openScreen()

        awaitText("Статистика временно недоступна.")
        compose.onNodeWithText("Продаж пока нет.").assertDoesNotExist()
        compose.onNodeWithText("Повторить").performClick()
        awaitText("Не удалось загрузить данные. Попробуйте позже.")
        compose.onNodeWithText("Повторить").performClick()
        awaitText("Сумма продаж: 950,50 ₽")
        compose.onNodeWithText("Продано билетов: 2").assertIsDisplayed()
    }

    private fun openScreen() {
        val retrofit = Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(NetworkModule.provideJson().asConverterFactory("application/json".toMediaType()))
            .build()
        val viewModel = EventSalesViewModel(
            SavedStateHandle(mapOf("eventId" to eventId.toString())),
            NetworkModule.provideSalesApi(retrofit),
        )
        compose.setContent { EventSalesScreen("organizer", {}, {}, viewModel) }
    }

    private fun awaitText(text: String) {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(text).assertIsDisplayed()
    }

    private fun statistics(ticketsSold: Int, revenue: Int) = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody("""{"event_id":"$eventId","tickets_sold":$ticketsSold,"revenue":{"amount":$revenue,"currency":"RUB"}}""")
}
