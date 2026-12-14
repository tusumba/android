package com.example.tusumba.data.purchases

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class PurchaseAttempt(val key: UUID, val quantity: Int, val purchaseId: UUID? = null)

internal class PurchaseAttempts @Inject constructor(@ApplicationContext context: Context) {
    private val preferences =
        context.getSharedPreferences("ticket_purchase_attempts", Context.MODE_PRIVATE)

    // Retry an ambiguous reservation with its original quantity and key.
    suspend fun read(account: String, event: UUID): PurchaseAttempt? =
        withContext(Dispatchers.IO) {
            val raw = preferences.getString("$account/$event", null) ?: return@withContext null
            val parts = raw.split('|')
            try {
                require(parts.size == 3)
                val quantity = parts[1].toInt()
                require(quantity in 1..10)
                PurchaseAttempt(
                    UUID.fromString(parts[0]),
                    quantity,
                    parts[2].takeIf(String::isNotBlank)?.let(UUID::fromString),
                )
            } catch (error: IllegalArgumentException) {
                throw IOException("Invalid saved purchase attempt", error)
            }
        }

    suspend fun write(account: String, event: UUID, attempt: PurchaseAttempt?) =
        withContext(Dispatchers.IO) {
            val key = "$account/$event"
            val editor = preferences.edit()
            if (attempt == null) editor.remove(key)
            else
                editor.putString(
                    key,
                    "${attempt.key}|${attempt.quantity}|${attempt.purchaseId ?: ""}",
                )
            if (!editor.commit()) throw IOException("Cannot save purchase attempt")
        }
}
