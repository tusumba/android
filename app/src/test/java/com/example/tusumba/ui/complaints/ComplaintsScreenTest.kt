package com.example.tusumba.ui.complaints

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.example.tusumba.data.moderation.model.Complaint
import com.example.tusumba.data.moderation.model.ComplaintReason
import com.example.tusumba.data.moderation.model.ComplaintStatus
import com.example.tusumba.data.moderation.model.ComplaintTargetType
import java.time.OffsetDateTime
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ComplaintsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val id = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val targetId = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val date = OffsetDateTime.parse("2026-12-01T22:30:00Z")
    private val complaint = Complaint(id, ComplaintTargetType.event, targetId, ComplaintReason.fraud, ComplaintStatus.new, date)

    @Test fun formSelectsAllSixReasonsAndShowsSubject() {
        var selected: ComplaintReason? = null
        var content by mutableStateOf<ComplaintsContent>(ComplaintsContent.Form(ComplaintTargetType.club, targetTitle = "Шахматы"))
        compose.setContent {
            TestScreen(ComplaintsState("owner", content), onReason = { reason ->
                selected = reason
                content = (content as ComplaintsContent.Form).copy(reason = reason)
            })
        }
        compose.onNodeWithText("Жалоба на секцию").assertIsDisplayed()
        compose.onNodeWithText("Шахматы").assertIsDisplayed()
        for (reason in ComplaintReason.entries) {
            scrollToTag("complaint_reason_${reason.value}")
            compose.onNodeWithTag("complaint_reason_${reason.value}").performClick().assertIsSelected()
            assertEquals(reason, selected)
        }
    }

    @Test fun commentAllowsEditingBeyondLimitAndUsesUnicodeCounter() {
        var comment = ""
        var content by mutableStateOf<ComplaintsContent>(ComplaintsContent.Form(ComplaintTargetType.event))
        compose.setContent {
            TestScreen(ComplaintsState("owner", content), onComment = { value ->
                comment = value
                content = (content as ComplaintsContent.Form).copy(comment = value)
            })
        }
        scrollToTag("complaint_comment")
        val value = "🙂".repeat(1001)
        compose.onNodeWithTag("complaint_comment").performTextReplacement(value)
        assertEquals(value, comment)
        compose.onNodeWithText("1001 / 1000").assertIsDisplayed()
    }

    @Test fun sendingDisablesReasonCommentSubmissionCancellationAndBack() {
        show(ComplaintsContent.Form(ComplaintTargetType.event, sending = true))
        compose.onNodeWithContentDescription("Назад").assertIsNotEnabled()
        scrollToTag("complaint_reason_fraud")
        compose.onNodeWithTag("complaint_reason_fraud").assertIsNotEnabled()
        scrollToTag("complaint_comment")
        compose.onNodeWithTag("complaint_comment").assertIsNotEnabled()
        scrollToTag("complaint_submit")
        compose.onNodeWithTag("complaint_submit").assertIsNotEnabled()
        scrollToText("Отмена")
        compose.onNodeWithText("Отмена").assertIsNotEnabled()
    }

    @Test fun cancellationDoesNotCallSubmission() {
        var cancelled = 0
        var submitted = 0
        show(ComplaintsContent.Form(ComplaintTargetType.event), onBack = { cancelled++ }, onSubmit = { submitted++ })
        scrollToText("Отмена")
        compose.onNodeWithText("Отмена").performClick()
        assertEquals(1, cancelled)
        assertEquals(0, submitted)
    }

    @Test fun duplicateShowsExactErrorAndOffersExistingComplaints() {
        var opened = 0
        show(ComplaintsContent.Form(ComplaintTargetType.event, error = "Жалоба уже отправлена."), onMyComplaints = { opened++ })
        scrollToText("Жалоба уже отправлена.")
        compose.onNodeWithText("Жалоба уже отправлена.").assertIsDisplayed()
        scrollToText("Мои жалобы")
        compose.onNodeWithText("Мои жалобы").performClick()
        assertEquals(1, opened)
    }

    @Test fun guestNeverSeesCachedComplaint() {
        var signIns = 0
        compose.setContent { TestScreen(ComplaintsState(null, ComplaintsContent.Detail(complaint.copy(comment = "Личный комментарий"))),
            onSignIn = { signIns++ }) }
        compose.onNodeWithText("Личный комментарий").assertDoesNotExist()
        compose.onNodeWithText("Войти").performClick()
        assertEquals(1, signIns)
    }

    @Test fun listShowsTypeReasonDateStatusAndOpensComplaintId() {
        var opened: UUID? = null
        show(ComplaintsContent.ListPage(listOf(complaint), nextPage = null), onComplaint = { opened = it })
        compose.onNodeWithText("Жалоба на мероприятие").assertIsDisplayed()
        compose.onNodeWithText("Мошенничество").assertIsDisplayed()
        compose.onNodeWithText("Новая").assertIsDisplayed()
        compose.onNodeWithText("Отправлена: 02.12.2026, 05:30").assertIsDisplayed()
        compose.onNodeWithTag("complaint_$id").performClick()
        assertEquals(id, opened)
    }

    @Test fun pageFailureKeepsRowsAndUsesOnlyOneRetryAction() {
        var retries = 0
        show(ComplaintsContent.ListPage(listOf(complaint), nextPage = 2, pageError = "Не удалось загрузить жалобы. Попробуйте позже."),
            onLoadMore = { retries++ })
        compose.onNodeWithText("Мошенничество").assertIsDisplayed()
        scrollToText("Повторить")
        compose.onNodeWithText("Повторить").performClick()
        assertEquals(1, retries)
        compose.onNodeWithText("Показать ещё").assertDoesNotExist()
    }

    @Test fun emptyListAndStatusLoadFailureHaveUsefulFeedback() {
        var state by mutableStateOf<ComplaintsContent>(ComplaintsContent.ListPage(emptyList(), null))
        var retries = 0
        compose.setContent { TestScreen(ComplaintsState("owner", state), onRefresh = { retries++ }) }
        compose.onNodeWithText("У вас пока нет жалоб.").assertIsDisplayed()
        compose.runOnIdle { state = ComplaintsContent.Failure("Не удалось загрузить статус жалобы. Попробуйте позже.") }
        compose.onNodeWithText("Не удалось загрузить статус жалобы. Попробуйте позже.").assertIsDisplayed()
        compose.onNodeWithText("Повторить").performClick()
        assertEquals(1, retries)
    }

    @Test fun processedResultIsReadableWithoutModeratorCommentAndCanOpenTarget() {
        var opened: Pair<ComplaintTargetType, UUID>? = null
        show(ComplaintsContent.Detail(complaint.copy(status = ComplaintStatus.`true`)),
            onOpenTarget = { type, id -> opened = type to id })
        compose.onNodeWithText("Жалоба подтверждена").assertIsDisplayed()
        scrollToText("Нарушение подтверждено.")
        compose.onNodeWithText("Нарушение подтверждено.").assertIsDisplayed()
        compose.onNodeWithText("Комментарий модератора").assertDoesNotExist()
        scrollToText("Открыть мероприятие")
        compose.onNodeWithText("Открыть мероприятие").performClick()
        assertEquals(ComplaintTargetType.event to targetId, opened)
    }

    @Test fun additionalCheckShowsAuthoritativeCommentWithoutFinalResult() {
        var state by mutableStateOf<ComplaintsContent>(ComplaintsContent.Detail(complaint))
        var refreshed = 0
        compose.setContent { TestScreen(ComplaintsState("owner", state), onRefresh = { refreshed++ }) }
        compose.onNodeWithText("Новая").assertIsDisplayed()
        compose.onNodeWithText("Результат рассмотрения").assertDoesNotExist()
        compose.runOnIdle { state = ComplaintsContent.Detail(complaint.copy(status = ComplaintStatus.extra_check, moderatorComment = "Проверяем сведения")) }
        compose.onNodeWithText("На дополнительной проверке").assertIsDisplayed()
        scrollToText("Проверяем сведения")
        compose.onNodeWithText("Проверяем сведения").assertIsDisplayed()
        compose.onNodeWithText("Нарушение подтверждено.").assertDoesNotExist()
        compose.onNodeWithText("Нарушение не подтвердилось.").assertDoesNotExist()
        scrollToText("Обновить статус")
        compose.onNodeWithText("Обновить статус").performClick()
        assertEquals(1, refreshed)
    }

    private fun scrollToTag(tag: String) = compose.onNodeWithTag("complaints_content").performScrollToNode(hasTestTag(tag))
    private fun scrollToText(text: String) = compose.onNodeWithTag("complaints_content").performScrollToNode(hasText(text))

    private fun show(content: ComplaintsContent,
        onBack: () -> Unit = {}, onComplaint: (UUID) -> Unit = {}, onMyComplaints: () -> Unit = {},
        onSubmit: () -> Unit = {}, onRefresh: () -> Unit = {}, onLoadMore: () -> Unit = {},
        onOpenTarget: (ComplaintTargetType, UUID) -> Unit = { _, _ -> },
    ) {
        compose.setContent { TestScreen(ComplaintsState("owner", content), onBack = onBack, onComplaint = onComplaint,
            onMyComplaints = onMyComplaints, onSubmit = onSubmit, onRefresh = onRefresh, onLoadMore = onLoadMore,
            onOpenTarget = onOpenTarget) }
    }

    @androidx.compose.runtime.Composable
    private fun TestScreen(state: ComplaintsState,
        onBack: () -> Unit = {}, onSignIn: () -> Unit = {}, onComplaint: (UUID) -> Unit = {},
        onMyComplaints: () -> Unit = {}, onReason: (ComplaintReason) -> Unit = {}, onComment: (String) -> Unit = {},
        onSubmit: () -> Unit = {}, onRefresh: () -> Unit = {}, onLoadMore: () -> Unit = {},
        onOpenTarget: (ComplaintTargetType, UUID) -> Unit = { _, _ -> },
    ) {
        ComplaintsScreenContent(state, onBack, onSignIn, onComplaint, onMyComplaints, onReason, onComment,
            onSubmit, onRefresh, onLoadMore, onOpenTarget)
    }
}
