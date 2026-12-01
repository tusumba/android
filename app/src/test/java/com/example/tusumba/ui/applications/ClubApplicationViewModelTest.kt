package com.example.tusumba.ui.applications

import com.example.tusumba.data.applications.*
import com.example.tusumba.data.moderation.model.*
import java.io.IOException
import java.time.OffsetDateTime
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.*
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ClubApplicationViewModelTest {
    private val id = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val foreignId = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val owned = OrganizerClub(id, "Музыкальный клуб")
    private val form = ApplicationForm(title = "Концерт", description = "Описание", place = "НГУ", date = applicationToday().toString())
    private val posted = mutableListOf<ApplicationCreate>()
    private var submitFailure: IOException? = null
    private val repository = object : ApplicationsRepository {
        override suspend fun submit(value: ApplicationCreate): Application {
            posted += value
            submitFailure?.let { throw it }
            return Application(id, ApplicationType.event, id, ApplicationStatus.on_review,
                OffsetDateTime.parse("2026-12-01T00:00:00Z"), clubId = value.clubId)
        }
        override suspend fun list(page: Int) = ApplicationPage(emptyList(), 0, page, 20)
        override suspend fun get(id: UUID): Application = error("Not used")
    }
    @Before fun setup() { Dispatchers.setMain(StandardTestDispatcher()) }
    @After fun cleanup() { Dispatchers.resetMain() }

    @Test fun clubIsSentOnlyAfterPermissionCheckAndCannotBeReplacedByForeignId() = runTest {
        val vm = ApplicationsViewModel(repository, OrganizerClubsRepository { listOf(owned) })
        vm.account("owner"); vm.loadOrganizerClubs(); advanceUntilIdle()
        vm.edit(form.copy(clubId = foreignId))
        assertNull(vm.state.value.form.clubId)
        assertEquals("У вас нет прав на выбранную секцию.", vm.state.value.fields["club_id"])
        vm.edit(form.copy(clubId = id)); vm.submit(); advanceUntilIdle()
        assertEquals(id, posted.single().clubId)
        assertEquals("Концерт", posted.single().event?.title)
    }

    @Test fun revokedPermissionPreservesDraftAndNeverFallsBackToPersonalSubmission() = runTest {
        var available = listOf(owned)
        val vm = ApplicationsViewModel(repository, OrganizerClubsRepository { available })
        vm.account("owner"); vm.loadOrganizerClubs(); advanceUntilIdle()
        vm.edit(form.copy(clubId = id))
        available = emptyList()
        vm.loadOrganizerClubs(); advanceUntilIdle(); vm.submit(); advanceUntilIdle()
        assertTrue(posted.isEmpty())
        assertEquals(id, vm.state.value.form.clubId)
        assertEquals("Концерт", vm.state.value.form.title)
        assertEquals("У вас нет прав на выбранную секцию.", vm.state.value.fields["club_id"])
        // Only an explicit organizer change allows a personal application.
        vm.edit(vm.state.value.form.copy(clubId = null)); vm.submit(); advanceUntilIdle()
        assertNull(posted.single().clubId)
    }

    @Test fun serverDenialRequiresRefreshingPermissionsBeforeRetry() = runTest {
        val vm = ApplicationsViewModel(repository, OrganizerClubsRepository { listOf(owned) })
        vm.account("owner"); vm.loadOrganizerClubs(); advanceUntilIdle()
        vm.edit(form.copy(clubId = id))
        submitFailure = ApplicationFailure(403, "club_forbidden", "Forbidden")
        vm.submit(); advanceUntilIdle()
        assertEquals("У вас нет прав на выбранную секцию.", vm.state.value.error)
        assertEquals(id, vm.state.value.form.clubId)
        vm.submit(); advanceUntilIdle()
        assertEquals(1, posted.size)
        submitFailure = null
        vm.loadOrganizerClubs(); advanceUntilIdle(); vm.submit(); advanceUntilIdle()
        assertEquals(2, posted.size)
        assertEquals(id.toString(), vm.state.value.submittedId)
    }

    @Test fun loadingFailureCanBeRetriedWithoutLosingEventFields() = runTest {
        var fail = true
        val vm = ApplicationsViewModel(repository, OrganizerClubsRepository {
            if (fail) throw IOException("Offline") else listOf(owned)
        })
        vm.account("owner"); vm.edit(form); vm.loadOrganizerClubs(); advanceUntilIdle()
        assertNotNull(vm.state.value.clubsError)
        assertFalse(vm.state.value.clubsLoaded)
        fail = false; vm.loadOrganizerClubs(); advanceUntilIdle()
        assertEquals(listOf(owned), vm.state.value.clubs)
        assertNull(vm.state.value.clubsError)
        assertEquals(form, vm.state.value.form)
    }

    @Test fun accountChangeDiscardsLateClubPermissionsAndSelection() = runTest {
        val pending = CompletableDeferred<List<OrganizerClub>>()
        val vm = ApplicationsViewModel(repository, OrganizerClubsRepository {
            withContext(NonCancellable) { pending.await() }
        })
        vm.account("owner"); vm.loadOrganizerClubs(); runCurrent()
        vm.account("another"); pending.complete(listOf(owned)); advanceUntilIdle()
        assertEquals("another", vm.state.value.userId)
        assertTrue(vm.state.value.clubs.isEmpty())
        assertFalse(vm.state.value.clubsLoaded)
        assertNull(vm.state.value.form.clubId)
    }

    @Test fun unauthorizedClubRequestRequiresSignInAndDoesNotOfferClubs() = runTest {
        val vm = ApplicationsViewModel(repository, OrganizerClubsRepository { throw ApplicationFailure(401, null, "Expired") })
        vm.account("owner"); vm.loadOrganizerClubs(); advanceUntilIdle()
        assertTrue(vm.state.value.signInRequired)
        assertFalse(vm.state.value.clubsLoaded)
    }
}
