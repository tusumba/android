package com.example.tusumba.data.purchases

import com.example.tusumba.data.ticketing.api.SalesApi
import com.example.tusumba.data.ticketing.model.Error
import com.example.tusumba.data.ticketing.model.PurchaseRequest
import java.io.IOException
import java.time.DateTimeException
import java.util.UUID
import javax.inject.Inject
import kotlinx.serialization.json.Json
import retrofit2.Response
import retrofit2.Retrofit

internal class PurchaseRequestException(val status: Int, val code: String?) :
    IOException("Purchase request failed with HTTP $status")

internal class PurchaseRepository @Inject constructor(retrofit: Retrofit, private val json: Json) {
    private val api = retrofit.create(SalesApi::class.java)

    suspend fun getSettings(eventId: UUID) =
        request { api.getTicketSettings(eventId) }
            .also {
                if (it.eventId != eventId || it.available < 0)
                    throw IOException("Invalid ticket settings")
            }

    suspend fun createPurchase(eventId: UUID, attempt: PurchaseAttempt) =
        request { api.createPurchase(eventId, attempt.key, PurchaseRequest(attempt.quantity)) }
            .also {
                if (it.eventId != eventId || it.quantity != attempt.quantity)
                    throw IOException("Unexpected purchase")
            }

    suspend fun getPurchase(eventId: UUID, purchaseId: UUID) =
        request { api.getPurchase(purchaseId) }
            .also {
                if (it.eventId != eventId || it.id != purchaseId)
                    throw IOException("Unexpected purchase")
            }

    private suspend fun <T> request(call: suspend () -> Response<T>): T {
        val response =
            try {
                call()
            } catch (error: IllegalArgumentException) {
                throw IOException("Invalid Ticketing response", error)
            } catch (error: DateTimeException) {
                throw IOException("Invalid Ticketing date", error)
            }
        if (response.isSuccessful)
            return response.body() ?: throw IOException("Empty Ticketing response")
        val code =
            try {
                response.errorBody()?.use { json.decodeFromString<Error>(it.string()).error.code }
            } catch (_: IOException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        throw PurchaseRequestException(response.code(), code)
    }
}
