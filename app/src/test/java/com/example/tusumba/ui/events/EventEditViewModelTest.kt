package com.example.tusumba.ui.events

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.example.tusumba.R
import com.example.tusumba.data.auth.AuthUser
import com.example.tusumba.data.events.EventEditApiException
import com.example.tusumba.data.events.EventEditingRepository
import com.example.tusumba.data.events.model.EventDetail
import com.example.tusumba.data.events.model.EventStatus
import com.example.tusumba.data.events.model.EventUpdate
import com.example.tusumba.data.events.model.Money
import com.example.tusumba.data.events.model.Organizer
import com.example.tusumba.data.events.model.TeamRole
import com.example.tusumba.data.local.TokenManager
import com.example.tusumba.data.photos.CoverPhoto
import com.example.tusumba.data.photos.CoverPhotoReader
import com.example.tusumba.data.photos.InvalidCoverPhotoException
import com.example.tusumba.ui.registrations.todayForRegistrations
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EventEditViewModelTest {
    private val repository = mockk<EventEditingRepository>()
    private val reader = mockk<CoverPhotoReader>()
    private val session = mockk<TokenManager>()
    private val uri = mockk<Uri>()
    private val photo = CoverPhoto(byteArrayOf(1, 2), "image/png")
    private val event = EventDetail(
        id = UUID.randomUUID(),
        title = "Лекция",
        description = "Исходное описание",
        placeAddress = "НГУ",
        date = todayForRegistrations().plusDays(1),
        isFree = true,
        status = EventStatus.confirmed,
        organizer = Organizer(Organizer.Type.user),
        currentVersionId = UUID.randomUUID(),
        versionNo = 1,
        myRole = TeamRole.editor,
        photoUrl = "/v1/events/photo?v=original",
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        every { session.getUser() } returns AuthUser("editor", "editor@example.org", "editor")
        every { session.getAccessToken() } returns "token"
        coEvery { repository.getEvent(event.id) } returns event
        coEvery { reader.read(uri) } returns photo
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun openingChangingAndDiscardingDraftDoesNotWriteToApi() = runTest {
        val model = viewModel()
        runCurrent()
        assertEquals(event.description, model.editing().draft.description)
        model.edit(EventEditField.Description) { it.copy(description = "Новое описание") }
        model.selectPhoto(uri)
        runCurrent()
        assertTrue(model.editing().photo is EventPhotoChange.Replace)
        model.deletePhoto()
        assertEquals(EventPhotoChange.Delete, model.editing().photo)
        assertFalse(model.hasSavedChanges)
        verifyNoWrites()
    }

    @Test
    fun validationAndInvalidFileAreReportedWithoutWriting() = runTest {
        coEvery { reader.read(uri) } throws InvalidCoverPhotoException()
        val model = viewModel()
        runCurrent()
        model.selectPhoto(uri)
        runCurrent()
        assertEquals(R.string.event_edit_file_invalid, model.editing().error)
        assertEquals(EventPhotoChange.Keep, model.editing().photo)
        model.edit {
            it.copy(title = " ", date = todayForRegistrations().minusDays(1), place = "", isFree = false, price = "10,001")
        }
        model.save()
        runCurrent()
        assertEquals(
            mapOf(
                EventEditField.Title to R.string.event_edit_required,
                EventEditField.Place to R.string.event_edit_place_required,
                EventEditField.Date to R.string.event_edit_date_past,
                EventEditField.Price to R.string.event_edit_price_invalid,
            ),
            model.editing().fieldErrors,
        )
        verifyNoWrites()
    }

    @Test
    fun partialSaveKeepsPhotoForRetryAndDoesNotPatchTheDescriptionTwice() = runTest {
        val changes = EventUpdate(description = "Новое описание", isFree = false, price = Money(12550, Money.Currency.RUB))
        val updated = event.copy(description = "Новое описание", isFree = false, price = changes.price, versionNo = 2)
        coEvery { repository.updateEvent(event.id, changes) } returns updated
        coEvery { repository.uploadPhoto(event.id, photo) } throws IOException("offline")
        val model = viewModel()
        runCurrent()
        model.edit { it.copy(description = " Новое описание ", isFree = false, price = "125,50") }
        model.selectPhoto(uri)
        runCurrent()
        model.save()
        runCurrent()
        assertTrue(model.hasSavedChanges)
        assertEquals(updated, model.editing().event)
        assertEquals(R.string.event_edit_save_error, model.editing().error)
        assertTrue(model.editing().photo is EventPhotoChange.Replace)
        coEvery { repository.uploadPhoto(event.id, photo) } just Runs
        val saved = async { model.saved.first() }
        model.save()
        runCurrent()
        saved.await()
        coVerify(exactly = 1) { repository.updateEvent(event.id, changes) }
        coVerify(exactly = 2) { repository.uploadPhoto(event.id, photo) }
    }

    @Test
    fun photoOnlyDeletionUsesDeleteAndSignalsSuccess() = runTest {
        coEvery { repository.deletePhoto(event.id) } just Runs
        val model = viewModel()
        runCurrent()
        model.deletePhoto()
        val saved = async { model.saved.first() }
        model.save()
        runCurrent()
        saved.await()
        assertTrue(model.hasSavedChanges)
        coVerify(exactly = 1) { repository.deletePhoto(event.id) }
        coVerify(exactly = 0) { repository.updateEvent(any(), any()) }
    }

    @Test
    fun scannerCannotOpenEditorAndRevokedEditRightsAreReported() = runTest {
        coEvery { repository.getEvent(event.id) } returns event.copy(myRole = TeamRole.scanner)
        val forbidden = viewModel()
        runCurrent()
        assertEquals(EventEditContent.Forbidden, forbidden.state.value)
        verifyNoWrites()

        coEvery { repository.getEvent(event.id) } returns event
        coEvery { repository.updateEvent(event.id, any()) } throws EventEditApiException(403)
        val revoked = viewModel()
        runCurrent()
        revoked.edit(EventEditField.Description) { it.copy(description = "Новое описание") }
        revoked.save()
        runCurrent()
        assertEquals(EventEditContent.Forbidden, revoked.state.value)
        assertFalse(revoked.hasSavedChanges)
    }

    private fun viewModel() = EventEditViewModel(
        SavedStateHandle(mapOf("eventId" to event.id.toString())), repository, reader, session,
    )

    private fun EventEditViewModel.editing() = state.value as EventEditContent.Editing

    private fun verifyNoWrites() {
        coVerify(exactly = 0) { repository.updateEvent(any(), any()) }
        coVerify(exactly = 0) { repository.uploadPhoto(any(), any()) }
        coVerify(exactly = 0) { repository.deletePhoto(any()) }
    }
}
