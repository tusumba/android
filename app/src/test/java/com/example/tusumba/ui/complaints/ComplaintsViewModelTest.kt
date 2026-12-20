package com.example.tusumba.ui.complaints

import androidx.lifecycle.SavedStateHandle
import com.example.tusumba.data.complaints.ComplaintApiException
import com.example.tusumba.data.complaints.ComplaintsRepository
import com.example.tusumba.data.moderation.model.Complaint
import com.example.tusumba.data.moderation.model.ComplaintCreate
import com.example.tusumba.data.moderation.model.ComplaintPage
import com.example.tusumba.data.moderation.model.ComplaintReason
import com.example.tusumba.data.moderation.model.ComplaintStatus
import com.example.tusumba.data.moderation.model.ComplaintTargetType
import java.io.IOException
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ComplaintsViewModelTest {
    private val id = UUID.fromString("550e8400-e29b-41d4-a716-446655440000")
    private val target = UUID.fromString("550e8400-e29b-41d4-a716-446655440001")
    private val complaint = Complaint(
        id, ComplaintTargetType.club, target, ComplaintReason.spam,
        ComplaintStatus.`new`, OffsetDateTime.parse("2026-12-09T01:00:00Z"),
    )

    @Before fun setUp() = Dispatchers.setMain(StandardTestDispatcher())
    @After fun tearDown() = Dispatchers.resetMain()

    @Test
    fun formRequiresReasonAndDoesNotPostTwiceWhileSending() = runTest {
        val requests = mutableListOf<ComplaintCreate>()
        val response = CompletableDeferred<Complaint>()
        val vm = form(object : Repository() {
            override suspend fun submit(request: ComplaintCreate): Complaint {
                requests += request
                return response.await()
            }
        })

        vm.onResume(null)
        assertEquals(ComplaintsContent.SignInRequired, vm.state.value.content)
        vm.onResume("first")
        vm.submit()
        assertEquals("Выберите причину жалобы.", vm.draft().error)
        vm.selectReason(ComplaintReason.spam)
        vm.editComment("🙂".repeat(1001))
        vm.submit()
        runCurrent()
        assertTrue(requests.isEmpty())

        vm.editComment("🙂".repeat(1000))
        vm.submit()
        vm.submit()
        runCurrent()
        assertEquals(ComplaintCreate(ComplaintTargetType.club, target, ComplaintReason.spam, "🙂".repeat(1000)),
            requests.single())
        response.complete(complaint)
        runCurrent()
        assertEquals(id, vm.draft().submittedId)
        vm.submit()
        assertEquals(1, requests.size)
    }

    @Test
    fun duplicateAndTemporaryFailureKeepDraftAvailable() = runTest {
        var error: IOException = ComplaintApiException(409, "complaint_duplicate", "Жалоба уже отправлена.")
        val vm = form(object : Repository() {
            override suspend fun submit(request: ComplaintCreate): Complaint = throw error
        })
        vm.onResume("first")
        vm.selectReason(ComplaintReason.spam)
        vm.editComment("Комментарий")
        vm.submit()
        runCurrent()
        assertEquals("Жалоба уже отправлена.", vm.draft().error)
        assertEquals("Комментарий", vm.draft().comment)
        error = IOException()
        vm.submit()
        runCurrent()
        assertEquals("Не удалось отправить жалобу. Попробуйте позже.", vm.draft().error)
        assertEquals(ComplaintReason.spam, vm.draft().reason)
        assertNull(vm.draft().submittedId)
    }

    @Test
    fun laterResponseFromPreviousAccountCannotReplaceNewAccountsList() = runTest {
        val pending = CompletableDeferred<ComplaintPage>()
        var reads = 0
        val vm = ComplaintsViewModel(SavedStateHandle(), object : Repository() {
            override suspend fun list(page: Int): ComplaintPage =
                if (reads++ == 0) withContext(NonCancellable) { pending.await() }
                else ComplaintPage(emptyList(), 0, page, 20)
        })
        vm.onResume("first")
        runCurrent()
        vm.onResume("second")
        runCurrent()
        pending.complete(ComplaintPage(listOf(complaint), 1, 1, 20))
        runCurrent()
        assertEquals(ComplaintsState("second", ComplaintsContent.ListPage(emptyList(), null)), vm.state.value)
    }

    @Test
    fun listRetainsExistingRowsAndRetriesTheFailedPage() = runTest {
        val second = complaint.copy(id = target)
        var fail = true
        val pages = mutableListOf<Int>()
        val vm = ComplaintsViewModel(SavedStateHandle(), object : Repository() {
            override suspend fun list(page: Int): ComplaintPage {
                pages += page
                if (page == 2 && fail) throw IOException()
                return ComplaintPage(listOf(if (page == 1) complaint else second), 2, page, 1)
            }
        })
        vm.onResume("first")
        runCurrent()
        vm.loadMore()
        runCurrent()
        assertEquals(listOf(complaint), (vm.state.value.content as ComplaintsContent.ListPage).items)
        fail = false
        vm.loadMore()
        runCurrent()
        assertEquals(listOf(1, 2, 2), pages)
        assertEquals(ComplaintsContent.ListPage(listOf(complaint, second), null), vm.state.value.content)
    }

    private fun form(repository: ComplaintsRepository) = ComplaintsViewModel(
        SavedStateHandle(mapOf("targetId" to target.toString(), "targetType" to "club")), repository,
    )

    private fun ComplaintsViewModel.draft() = state.value.content as ComplaintsContent.Form

    private abstract class Repository : ComplaintsRepository {
        override suspend fun submit(request: ComplaintCreate): Complaint = error("Unexpected submit")
        override suspend fun list(page: Int): ComplaintPage = error("Unexpected list")
        override suspend fun get(id: UUID): Complaint = error("Unexpected detail")
    }
}
