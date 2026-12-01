package com.example.tusumba.ui.participants

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.example.tusumba.data.events.EventParticipant
import com.example.tusumba.data.ticketing.model.RegistrationSource
import java.util.UUID
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ru-rRU")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EventParticipantsScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun showsThreeParticipationRowsWithoutTheAnonymousName() {
        val rows = listOf(
            EventParticipant(UUID.randomUUID(), RegistrationSource.ticket, false, "Покупатель"),
            EventParticipant(UUID.randomUUID(), RegistrationSource.free_signup, false, "Участник"),
            EventParticipant(UUID.randomUUID(), RegistrationSource.free_signup, true, "Скрытое имя"),
        )
        compose.setContent {
            EventParticipantsScreenContent(EventParticipantsContent.Loaded(rows), {}, {}, {})
        }

        compose.onNodeWithText("Покупатель").assertIsDisplayed()
        compose.onNodeWithText("Куплен билет").assertIsDisplayed()
        compose.onNodeWithText("Участник").assertIsDisplayed()
        compose.onNodeWithText("Анонимная запись").assertIsDisplayed()
        compose.onAllNodesWithText("Запись на бесплатное событие").assertCountEquals(2)
        compose.onNodeWithText("Скрытое имя").assertDoesNotExist()
    }
}
