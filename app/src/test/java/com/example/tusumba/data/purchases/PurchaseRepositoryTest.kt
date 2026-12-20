package com.example.tusumba.data.purchases

import com.example.tusumba.data.ticketing.model.PurchaseStatus
import com.example.tusumba.di.NetworkModule
import java.net.URI
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

class PurchaseRepositoryTest {
    @Test
    fun sendsIdempotencyKeyAndQuantityAndReadsPaymentLinkAndStatus() = runTest {
        MockWebServer().use { server ->
            val eventId = UUID.randomUUID()
            val purchaseId = UUID.randomUUID()
            val key = UUID.randomUUID()
            val paymentUrl = "https://payment.example.org/confirm"
            val json = NetworkModule.provideJson()
            val repository =
                PurchaseRepository(
                    Retrofit.Builder()
                        .baseUrl(server.url("/"))
                        .addConverterFactory(
                            json.asConverterFactory("application/json".toMediaType())
                        )
                        .build(),
                    json,
                )
            val purchase =
                """
                {
                  "id":"$purchaseId","event_id":"$eventId","status":"pending","quantity":2,
                  "total":{"amount":3000000000,"currency":"RUB"},
                  "confirmation_url":"$paymentUrl",
                  "expires_at":"2026-12-14T05:30:00Z","created_at":"2026-12-14T05:15:00Z"
                }
            """
                    .trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody(purchase))
            server.enqueue(MockResponse().setBody(purchase.replace("pending", "paid")))
            val reserved = repository.createPurchase(eventId, PurchaseAttempt(key, 2))
            assertEquals(URI.create(paymentUrl), reserved.confirmationUrl)
            assertEquals(3_000_000_000L, reserved.total.amount)
            assertEquals(PurchaseStatus.pending, reserved.status)
            assertEquals(PurchaseStatus.paid, repository.getPurchase(eventId, purchaseId).status)

            val reserve = checkNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertEquals("POST", reserve.method)
            assertEquals("/v1/events/$eventId/purchases", reserve.path)
            assertEquals(key.toString(), reserve.getHeader("Idempotency-Key"))
            assertEquals("""{"quantity":2}""", reserve.body.readUtf8())
            val status = checkNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            assertEquals("GET", status.method)
            assertEquals("/v1/purchases/$purchaseId", status.path)
        }
    }
}
