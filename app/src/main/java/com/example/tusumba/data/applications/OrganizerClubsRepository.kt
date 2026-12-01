package com.example.tusumba.data.applications

import com.example.tusumba.data.events.api.ClubsApi
import java.io.IOException
import java.time.DateTimeException
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import retrofit2.Response

data class OrganizerClub(val id: UUID, val name: String)

fun interface OrganizerClubsRepository {
    suspend fun load(): List<OrganizerClub>
}

/** The public contract exposes permissions on club details, without a "my clubs" endpoint. */
class ApiOrganizerClubsRepository(private val api: ClubsApi) : OrganizerClubsRepository {
    override suspend fun load(): List<OrganizerClub> = coroutineScope {
        val allowed = linkedMapOf<UUID, OrganizerClub>()
        val seen = mutableSetOf<UUID>()
        var page = 1
        while (true) {
            val result = request { api.listClubs(page = page, size = 100) }.requireBody()
            if (result.page != page || result.propertySize !in 1..100 || result.total < 0) {
                throw IOException("Invalid clubs pagination")
            }
            val newItems = result.items.filter { seen.add(it.id) }
            // Bound detail requests, including when a catalogue page contains 100 clubs.
            for (batch in newItems.chunked(4)) {
                batch.map { card ->
                    async {
                        val response = request { api.getClub(card.id) }
                        if (response.code() == 404) {
                            response.errorBody()?.close()
                            null // A club can disappear between the catalogue and permission checks.
                        } else {
                            response.requireBody().takeIf { it.isAdmin }?.let { OrganizerClub(it.id, it.name) }
                        }
                    }
                }.awaitAll().filterNotNull().forEach { allowed[it.id] = it }
            }
            if (result.items.isEmpty() || result.page.toLong() * result.propertySize >= result.total) break
            if (newItems.isEmpty()) {
                throw IOException("Invalid clubs pagination")
            }
            page++
        }
        allowed.values.sortedBy { it.name.lowercase(java.util.Locale.ROOT) }
    }

    private suspend fun <T> request(call: suspend () -> Response<T>): Response<T> = try {
        call()
    } catch (error: IllegalArgumentException) {
        throw IOException("Invalid club response", error)
    } catch (error: DateTimeException) {
        throw IOException("Invalid club date", error)
    }

    private fun <T> Response<T>.requireBody(): T {
        if (!isSuccessful) {
            errorBody()?.close()
            throw ApplicationFailure(code(), null, "Не удалось загрузить доступные секции. Попробуйте позже.")
        }
        return body() ?: throw IOException("Empty club response")
    }
}
