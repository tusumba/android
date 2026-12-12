package com.example.tusumba.ui.notifications

import androidx.lifecycle.ViewModelStore
import com.example.tusumba.data.notifications.api.DefaultApi
import com.example.tusumba.data.notifications.model.NotificationSettings
import com.example.tusumba.di.NetworkModule
import io.mockk.coEvery
import io.mockk.mockk
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationPreferencesViewModelTest {
    private val store = ViewModelStore()

    @Before fun setup() { Dispatchers.setMain(StandardTestDispatcher()) }

    @After fun cleanup() {
        store.clear()
        Dispatchers.resetMain()
    }

    @Test
    fun failedSaveKeepsDraftAndSuccessfulRetryPersistsBothFlagsAfterScreenReentry() = runTest(timeout = 30.seconds) {
        val json = NetworkModule.provideJson()
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                private var settings = NotificationSettings(pushEnabled = true, emailEnabled = true)
                private var firstSave = true

                @Synchronized override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.path != "/v1/me/notification-settings") return MockResponse().setResponseCode(404)
                    when (request.method) {
                        "GET" -> Unit
                        "PUT" -> {
                            if (firstSave) {
                                firstSave = false
                                return MockResponse().setResponseCode(503)
                            }
                            settings = json.decodeFromString(request.body.clone().readUtf8())
                        }
                        else -> return MockResponse().setResponseCode(405)
                    }
                    return MockResponse().setBody(json.encodeToString(settings))
                }
            }
            val api = Retrofit.Builder().baseUrl(server.url("/"))
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build().create(DefaultApi::class.java)
            val vm = viewModel("first-screen", api)
            vm.onResume("alice")
            assertEquals(NotificationSettings(true, true), vm.awaitEditing().saved)
            vm.setPush(false)
            vm.setEmail(false)
            vm.save()
            vm.save()
            val failed = vm.awaitEditing { it.saveFailed }
            assertEquals(NotificationSettings(true, true), failed.saved)
            assertEquals(NotificationSettings(false, false), failed.draft)
            assertTrue(failed.dirty)
            assertEquals(2, server.requestCount)
            vm.save()
            assertEquals(NotificationSettings(false, false), vm.awaitEditing { it.saveConfirmed }.saved)

            val reopened = viewModel("reopened-screen", api)
            reopened.onResume("alice")
            val restored = reopened.awaitEditing()
            assertEquals(NotificationSettings(false, false), restored.draft)
            assertFalse(restored.dirty)
            val requests = List(4) { requireNotNull(server.takeRequest(1, TimeUnit.SECONDS)).method }
            assertEquals(listOf("GET", "PUT", "PUT", "GET"), requests)
        }
    }

    @Test
    fun accountChangeClearsUnsavedSettingsAndDiscardsOldResponse() = runTest {
        val oldResponse = CompletableDeferred<Response<NotificationSettings>>()
        val api = mockk<DefaultApi>()
        var loads = 0
        coEvery { api.getNotificationSettings() } coAnswers {
            when (++loads) {
                1 -> Response.success(NotificationSettings(true, true))
                2 -> withContext(NonCancellable) { oldResponse.await() }
                else -> Response.success(NotificationSettings(false, true))
            }
        }
        val vm = viewModel("settings", api)
        vm.onResume("alice")
        advanceUntilIdle()
        vm.setEmail(false)
        vm.onResume("alice")
        advanceUntilIdle()
        assertTrue((vm.state.value.content as NotificationPreferencesContent.Editing).dirty)
        assertEquals(1, loads)

        vm.setEmail(true)
        vm.onResume("alice")
        runCurrent()
        vm.onResume("bob")
        advanceUntilIdle()
        oldResponse.complete(Response.success(NotificationSettings(true, false)))
        advanceUntilIdle()
        assertEquals("bob", vm.state.value.userId)
        assertEquals(NotificationSettings(false, true), (vm.state.value.content as NotificationPreferencesContent.Editing).draft)
    }

    private fun viewModel(key: String, api: DefaultApi) = NotificationPreferencesViewModel(api).also { store.put(key, it) }

    private suspend fun NotificationPreferencesViewModel.awaitEditing(
        predicate: (NotificationPreferencesContent.Editing) -> Boolean = { true },
    ): NotificationPreferencesContent.Editing = withContext(Dispatchers.Default) {
        withTimeout(10.seconds) {
            state.first { (it.content as? NotificationPreferencesContent.Editing)?.let(predicate) == true }
                .content as NotificationPreferencesContent.Editing
        }
    }
}
