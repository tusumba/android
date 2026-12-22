package com.example.tusumba.ui.applications

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.tusumba.data.moderation.model.*
import com.example.tusumba.data.applications.OrganizerClub
import java.time.OffsetDateTime
import java.util.UUID
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ApplicationScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun formSwitchesTypeAndShowsFieldError() {
        compose.setContent {
            var form by remember { mutableStateOf(ApplicationForm()) }
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ApplicationFormContent(form, mapOf("event.date" to "Дата в прошлом"), false, { form = it }, {})
                }
            }
        }
        compose.onNodeWithText("Дата в прошлом").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Страница секции").performScrollTo().performClick()
        compose.onNodeWithText("Расписание").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Выбрать дату *").assertDoesNotExist()
    }

    @Config(qualifiers = "en-rUS-w411dp-h891dp")
    @Test fun calendarUpdatesApplicationDate() {
        compose.setContent {
            var form by remember { mutableStateOf(ApplicationForm(date = "2027-01-10")) }
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ApplicationFormContent(form, emptyMap(), false, { form = it }, {})
                }
            }
        }
        compose.onNodeWithText("Дата: 2027-01-10").performScrollTo().performClick()
        compose.onNodeWithText("Friday, January 15, 2027").performClick()
        compose.onNodeWithText("Выбрать").performClick()
        compose.onNodeWithText("Дата: 2027-01-15").assertExists()
    }

    @Test fun rejectionDisplaysCommentAndCannotOpenObject() {
        val id = UUID.randomUUID()
        compose.setContent {
            MaterialTheme {
                ApplicationDetails(Application(id, ApplicationType.club_page, id, ApplicationStatus.rejected,
                    OffsetDateTime.parse("2026-11-25T00:00:00Z"), moderatorComment = "Добавьте контакты", resultObjectId = id), { _, _ -> fail() })
            }
        }
        compose.onNodeWithText("Отклонена").assertIsDisplayed()
        compose.onNodeWithText("Добавьте контакты").assertIsDisplayed()
        compose.onNodeWithText("Открыть секцию").assertDoesNotExist()
    }

    @Test fun submissionIsDisabledWhileSending() {
        compose.setContent { MaterialTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ApplicationFormContent(ApplicationForm(), emptyMap(), true, {}, {})
            }
        } }
        compose.onNodeWithText("Отправка…").performScrollTo().assertIsNotEnabled()
    }

    @Test fun organizerMenuOffersVerifiedClubsAndCanReturnToPersonalApplication() {
        val id = UUID.randomUUID()
        var selected: UUID? = null
        compose.setContent {
            var form by remember { mutableStateOf(ApplicationForm()) }
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ApplicationFormContent(form, emptyMap(), false, { form = it; selected = it.clubId }, {},
                        clubs = listOf(OrganizerClub(id, "Музыкальный клуб")), clubsLoaded = true)
                }
            }
        }
        compose.onNodeWithText("Вы (личная заявка)").performScrollTo().performClick()
        compose.onNodeWithText("Музыкальный клуб").performClick()
        compose.runOnIdle { assertEquals(id, selected) }
        compose.onNodeWithText("Музыкальный клуб").performClick()
        compose.onNodeWithText("Вы (личная заявка)").performClick()
        compose.runOnIdle { assertNull(selected) }
        compose.onNodeWithText("Страница секции").performScrollTo().performClick()
        compose.onNodeWithText("Организатор").assertDoesNotExist()
    }

    @Test fun unavailableSelectedClubBlocksSubmissionAndAllowsRetry() {
        var retries = 0
        compose.setContent { MaterialTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ApplicationFormContent(ApplicationForm(clubId = UUID.randomUUID()), emptyMap(), false, {}, {},
                    clubsError = "Не удалось загрузить доступные секции. Попробуйте позже.", onReloadClubs = { retries++ })
            }
        } }
        compose.onNodeWithText("Отправить на проверку").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Повторить загрузку секций").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test fun approvedClubEventLinksToItsOrganizerAndPublishedEvent() {
        val id = UUID.randomUUID()
        val clubId = UUID.randomUUID()
        val opened = mutableListOf<Pair<String, Boolean>>()
        compose.setContent { MaterialTheme {
            ApplicationDetails(Application(id, ApplicationType.event, id, ApplicationStatus.approved,
                OffsetDateTime.parse("2026-12-01T00:00:00Z"), clubId = clubId, resultObjectId = id),
                { target, event -> opened += target to event })
        } }
        compose.onNodeWithText("Одобрена").assertIsDisplayed()
        compose.onNodeWithText("Организатор: секция").assertIsDisplayed()
        compose.onNodeWithText("Секция-организатор").performClick()
        compose.onNodeWithText("Открыть мероприятие").performClick()
        compose.runOnIdle { assertEquals(listOf(clubId.toString() to false, id.toString() to true), opened) }
    }

    @Test fun rejectedClubEventShowsModeratorCommentWithoutPublishedEventAction() {
        val id = UUID.randomUUID()
        compose.setContent { MaterialTheme {
            ApplicationDetails(Application(id, ApplicationType.event, id, ApplicationStatus.rejected,
                OffsetDateTime.parse("2026-12-01T00:00:00Z"), clubId = id, moderatorComment = "Уточните место проведения"),
                { _, _ -> fail() })
        } }
        compose.onNodeWithText("Отклонена").assertIsDisplayed()
        compose.onNodeWithText("Уточните место проведения").assertIsDisplayed()
        compose.onNodeWithText("Открыть мероприятие").assertDoesNotExist()
    }
}
