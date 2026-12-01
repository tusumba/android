package com.example.tusumba.data.events

import com.example.tusumba.data.events.api.EventsApi
import com.example.tusumba.data.events.api.PhotosApi
import com.example.tusumba.data.events.model.Error as ApiError
import com.example.tusumba.data.events.model.EventDetail
import com.example.tusumba.data.events.model.EventUpdate
import com.example.tusumba.data.events.model.TeamRole
import com.example.tusumba.data.photos.CoverPhoto
import java.io.IOException
import java.time.DateTimeException
import java.util.UUID
import javax.inject.Inject
import kotlinx.serialization.json.Json
import retrofit2.Response

internal val EventDetail.canEdit: Boolean
    get() = myRole == TeamRole.owner || myRole == TeamRole.admin || myRole == TeamRole.editor

internal class EventEditApiException(val statusCode: Int, val validationMessage: String? = null) :
    IOException("Event editing request failed ($statusCode)")

class EventEditingRepository @Inject constructor(
    private val eventsApi: EventsApi,
    private val photosApi: PhotosApi,
    private val json: Json,
) {
    suspend fun getEvent(id: UUID): EventDetail =
        request { eventsApi.getEvent(id) }.requiredBody()

    suspend fun updateEvent(id: UUID, changes: EventUpdate): EventDetail =
        request { eventsApi.updateEvent(id, changes) }.requiredBody()

    suspend fun uploadPhoto(id: UUID, photo: CoverPhoto) {
        request { photosApi.uploadEventPhoto(id, photo.multipartFile()) }.requiredBody()
    }

    suspend fun deletePhoto(id: UUID) {
        request { photosApi.deleteEventPhoto(id) }
    }

    private suspend fun <T> request(call: suspend () -> Response<T>): Response<T> {
        val response = try {
            call()
        } catch (error: IllegalArgumentException) {
            throw IOException("Invalid event editing response", error)
        } catch (error: DateTimeException) {
            throw IOException("Invalid event editing response", error)
        }
        if (response.isSuccessful) return response
        val message = response.errorBody()?.use { body ->
            if (response.code() == 422) {
                try {
                    val error = json.decodeFromString<ApiError>(body.string()).error
                    error.details.orEmpty().map { it.message }.distinct().joinToString("\n")
                        .ifBlank { error.message }.takeIf { it.isNotBlank() }
                } catch (_: IllegalArgumentException) {
                    null
                } catch (_: IOException) {
                    null
                }
            } else null
        }
        throw EventEditApiException(response.code(), message)
    }

    private fun <T> Response<T>.requiredBody(): T =
        body() ?: throw IOException("Empty event editing response")
}
