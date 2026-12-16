package com.example.tusumba.ui.clubs

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import com.example.tusumba.data.events.model.ClubEventStats
import com.example.tusumba.data.events.model.ClubStats
import com.example.tusumba.data.events.model.Money
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClubStatsScreenTest {
    @get:Rule val compose = createComposeRule()

    private val free = ClubEventStats(
        eventId = UUID.fromString("00000000-0000-0000-0000-000000000001"),
        title = "Тренировка",
        date = LocalDate.parse("2026-12-10"),
        isFree = true,
        participants = 11,
    )
    private val revenue = Money(amount = 123450, currency = Money.Currency.RUB)
    private val paid = ClubEventStats(
        eventId = UUID.fromString("00000000-0000-0000-0000-000000000002"),
        title = "Турнир",
        date = LocalDate.parse("2026-12-11"),
        isFree = false,
        participants = 6,
        ticketsSold = 6,
        revenue = revenue,
    )

    @Test
    fun rendersServerTotalsAndRowsForBothEventTypes() {
        show(stats(listOf(paid, free)).copy(participantsTotal = 17, ticketsSoldTotal = 6, revenueTotal = revenue))

        assertVisible("Сводка по секции")
        assertVisible("Мероприятий: 2")
        assertVisible("Участников: 17")
        assertVisible("Турнир")
        assertVisible("Участников: 6")
        for (tag in listOf("club_stats_summary", "club_stats_event_${paid.eventId}")) {
            for (text in listOf("Продано билетов: 6", "Выручка: 1234,50 ₽")) {
                val metric = hasText(text) and hasAnyAncestor(hasTestTag(tag))
                compose.onNodeWithTag("club_stats").performScrollToNode(metric)
                compose.onNode(metric).assertIsDisplayed()
            }
        }
        assertVisible("Тренировка")
        assertVisible("Участников: 11")
    }

    @Test
    fun freeOnlyStatsShowParticipantsWithoutSales() {
        show(stats(listOf(free)).copy(participantsTotal = 11))

        assertVisible("Тренировка")
        compose.onNodeWithText("Продано билетов:", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Выручка:", substring = true).assertDoesNotExist()
    }

    @Test
    fun emptyStatsShowEmptyState() {
        show(stats(emptyList()).copy(participantsTotal = 0))

        assertVisible("У секции пока нет событий.")
        compose.onNodeWithText("Сводка по секции").assertDoesNotExist()
    }

    @Test
    fun partialStatsKeepKnownZeroAndOmitUnknownValues() {
        show(stats(listOf(paid.copy(participants = null, ticketsSold = 0, revenue = null))).copy(partial = true))

        assertVisible("Часть статистики секции временно недоступна.")
        assertVisible("Турнир")
        assertVisible("Продано билетов: 0")
        compose.onNodeWithText("Участников:", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Выручка:", substring = true).assertDoesNotExist()
    }

    private fun stats(events: List<ClubEventStats>) = ClubStats(
        clubId = UUID.fromString("e7108803-5f73-4fd6-9262-a2dbb7ce3223"),
        eventsTotal = events.size,
        events = events,
        partial = false,
        updatedAt = OffsetDateTime.parse("2026-12-12T10:00:00+07:00"),
    )

    private fun show(stats: ClubStats) {
        compose.setContent {
            ClubStatsScreenContent(ClubStatsContent.Loaded(stats), onBackClick = {}, onRetry = {})
        }
    }

    private fun assertVisible(text: String) {
        compose.onNodeWithTag("club_stats").performScrollToNode(hasText(text))
        compose.onNodeWithText(text).assertIsDisplayed()
    }
}
