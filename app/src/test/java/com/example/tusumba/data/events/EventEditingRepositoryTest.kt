package com.example.tusumba.data.events

import com.example.tusumba.data.events.api.EventsApi
import com.example.tusumba.data.events.api.PhotosApi
import com.example.tusumba.data.events.model.EventUpdate
import com.example.tusumba.data.local.TokenManager
import com.example.tusumba.data.network.AuthInterceptor
import com.example.tusumba.data.photos.CoverPhoto
import com.example.tusumba.data.registrations.ApiRegistrationsRepository
import com.example.tusumba.data.ticketing.api.RegistrationsApi
import com.example.tusumba.di.NetworkModule
import io.mockk.every
import io.mockk.mockk
import java.util.UUID
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class EventEditingRepositoryTest {
    private val server = MockWebServer()
    private val id = UUID.randomUUID()
    private val eventPath = "/v1/events/$id"
    private val photoPath = "$eventPath/photo"
    private lateinit var repository: EventEditingRepository
    private lateinit var details: ApiRegistrationsRepository

    @Before
    fun setUp() {
        server.start()
        val session = mockk<TokenManager>()
        every { session.getAccessToken() } returns "editor-token"
        val json = NetworkModule.provideJson()
        val retrofit = Retrofit.Builder().baseUrl(server.url("/"))
            .client(OkHttpClient.Builder().addInterceptor(AuthInterceptor(session)).build())
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
        val events = retrofit.create(EventsApi::class.java)
        repository = EventEditingRepository(events, retrofit.create(PhotosApi::class.java), json)
        details = ApiRegistrationsRepository(retrofit.create(RegistrationsApi::class.java), events)
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun editorSendsOnlyTheChangedDescriptionAndEventPageReadsUpdatedDescriptionAndPhoto() = runTest {
        val photoUrl = "$photoPath?v=replaced"
        server.enqueue(eventResponse("Старое описание", null))
        server.enqueue(eventResponse("Новое описание", null))
        server.enqueue(MockResponse().setBody("""{"photo_url":"$photoUrl"}"""))
        server.enqueue(eventResponse("Новое описание", photoUrl))
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(eventResponse("Новое описание", null))

        assertTrue(repository.getEvent(id).canEdit)
        repository.updateEvent(id, EventUpdate(description = "Новое описание"))
        repository.uploadPhoto(id, CoverPhoto("test_image".toByteArray(), "image/png"))
        val updated = details.getEvent(id)
        assertEquals("Новое описание", updated.description)
        assertEquals(photoUrl, updated.photoUrl)
        repository.deletePhoto(id)
        assertNull(details.getEvent(id).photoUrl)

        assertEquals("GET", server.takeRequest().method)
        val patch = server.takeRequest()
        assertEquals("PATCH", patch.method)
        assertEquals(eventPath, patch.path)
        assertEquals("Bearer editor-token", patch.getHeader("Authorization"))
        assertEquals(
            Json.parseToJsonElement("""{"description":"Новое описание"}"""),
            Json.parseToJsonElement(patch.body.readUtf8()),
        )
        val upload = server.takeRequest()
        assertEquals("PUT", upload.method)
        assertEquals(photoPath, upload.path)
        assertTrue(upload.getHeader("Content-Type").orEmpty().startsWith("multipart/form-data;"))
        val multipart = upload.body.readUtf8()
        assertTrue(multipart.contains("name=\"file\"; filename=\"cover.png\""))
        assertTrue(multipart.contains("Content-Type: image/png"))
        assertTrue(multipart.contains("test_image"))
        assertEquals(eventPath, server.takeRequest().path)
        val delete = server.takeRequest()
        assertEquals("DELETE", delete.method)
        assertEquals(photoPath, delete.path)
        assertEquals(eventPath, server.takeRequest().path)
    }

    @Test
    fun readsServerValidationMessage() = runTest {
        val message = "Дата мероприятия не может быть в прошлом."
        server.enqueue(MockResponse().setResponseCode(422)
            .setBody("""{"error":{"code":"validation_error","message":"$message"}}"""))
        try {
            repository.updateEvent(id, EventUpdate(description = "Новое описание"))
            throw AssertionError("Expected validation error")
        } catch (error: EventEditApiException) {
            assertEquals(422, error.statusCode)
            assertEquals(message, error.validationMessage)
        }
    }

    private fun eventResponse(description: String, photoUrl: String?) = MockResponse().setBody(
        """
        {
          "id":"$id", "title":"Лекция", "description":"$description",
          "date":"2026-12-20", "place_address":"НГУ", "is_free":true, "status":"confirmed",
          "organizer":{"type":"user"}, "current_version_id":"$id", "version_no":1,
          "my_role":"editor", "photo_url":${photoUrl?.let { "\"$it\"" } ?: "null"}
        }
        """.trimIndent()
    )
}
