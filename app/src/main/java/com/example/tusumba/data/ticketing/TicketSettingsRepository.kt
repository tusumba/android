package com.example.tusumba.data.ticketing

import com.example.tusumba.data.events.model.EventDetail
import com.example.tusumba.data.events.model.TeamRole
import com.example.tusumba.data.ticketing.api.SalesApi
import com.example.tusumba.data.ticketing.model.Error
import com.example.tusumba.data.ticketing.model.TicketSettings
import com.example.tusumba.data.ticketing.model.TicketSettingsRequest
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.serialization.json.Json
import retrofit2.Response
import retrofit2.Retrofit

internal val EventDetail.canManageTicketSales: Boolean
    get() = myRole == TeamRole.owner || myRole == TeamRole.admin

internal class TicketSettingsException(
    val status: Int,
    val error: Error?,
) : IOException("Ticket settings request failed with HTTP $status")

internal class TicketSettingsRepository @Inject constructor(
    retrofit: Retrofit,
    private val json: Json,
) {
    private val api = retrofit.create(SalesApi::class.java)

    suspend fun load(id: UUID): TicketSettings? {
        val response = api.getTicketSettings(id)
        if (response.isSuccessful) return response.requiredBody()
        val failure = response.failure()
        if (failure.status == 404 && failure.error?.error?.code == "ticket_settings_not_found") return null
        throw failure
    }

    suspend fun save(id: UUID, request: TicketSettingsRequest) =
        api.updateTicketSettings(id, request).requiredBody()

    private fun Response<TicketSettings>.requiredBody(): TicketSettings {
        if (!isSuccessful) throw failure()
        return body() ?: throw IOException("Empty ticket settings response")
    }

    private fun Response<*>.failure(): TicketSettingsException {
        val error = try {
            errorBody()?.use { json.decodeFromString<Error>(it.string()) }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        return TicketSettingsException(code(), error)
    }
}
