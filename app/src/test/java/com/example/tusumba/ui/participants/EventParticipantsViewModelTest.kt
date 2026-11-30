package com.example.tusumba.ui.participants

import androidx.lifecycle.SavedStateHandle
import com.example.tusumba.data.events.EventParticipant
import com.example.tusumba.data.events.EventPeopleRepository
import com.example.tusumba.data.events.ParticipantsApiException
import com.example.tusumba.data.ticketing.model.RegistrationSource
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.IOException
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
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EventParticipantsViewModelTest {
    private val eventId = UUID.randomUUID()
    private val people = mockk<EventPeopleRepository>()

    @Before
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun guestDoesNotRequestParticipantsAndExpiredSessionPromptsForSignIn() = runTest {
        val viewModel = createViewModel()
        viewModel.refresh(null)
        runCurrent()
        assertEquals(EventParticipantsContent.SignInRequired, viewModel.state.value.content)
        coVerify(exactly = 0) { people.getParticipants(eventId) }

        coEvery { people.getParticipants(eventId) } throws ParticipantsApiException(401)
        viewModel.refresh("expired-session")
        runCurrent()
        assertEquals(EventParticipantsContent.SignInRequired, viewModel.state.value.content)
    }

    @Test
    fun temporaryFailureCanBeRetriedAndEmptyListIsAValidResult() = runTest {
        val viewModel = createViewModel()
        coEvery { people.getParticipants(eventId) } throws IOException("offline")
        viewModel.refresh("owner")
        assertEquals(EventParticipantsContent.Loading, viewModel.state.value.content)
        runCurrent()
        assertEquals(EventParticipantsContent.Error, viewModel.state.value.content)

        coEvery { people.getParticipants(eventId) } returns emptyList()
        viewModel.refresh("owner")
        runCurrent()
        assertEquals(EventParticipantsContent.Empty, viewModel.state.value.content)
    }

    @Test
    fun delayedOrganizerResponseCannotReplaceTheOutsidersForbiddenState() = runTest {
        val response = CompletableDeferred<List<EventParticipant>>()
        coEvery { people.getParticipants(eventId) } coAnswers {
            withContext(NonCancellable) { response.await() }
        }
        val viewModel = createViewModel()
        viewModel.refresh("owner")
        runCurrent()

        coEvery { people.getParticipants(eventId) } throws ParticipantsApiException(403)
        viewModel.refresh("outsider")
        runCurrent()
        response.complete(listOf(EventParticipant(UUID.randomUUID(), RegistrationSource.ticket, false, "Participant")))
        runCurrent()

        assertEquals(EventParticipantsState("outsider", EventParticipantsContent.Forbidden), viewModel.state.value)
    }

    private fun createViewModel() = EventParticipantsViewModel(
        SavedStateHandle(mapOf("eventId" to eventId.toString())),
        people,
    )
}
