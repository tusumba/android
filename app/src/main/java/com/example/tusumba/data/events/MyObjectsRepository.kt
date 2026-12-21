package com.example.tusumba.data.events

import com.example.tusumba.data.events.api.ClubsApi
import com.example.tusumba.data.events.api.EventsApi
import com.example.tusumba.data.events.model.ClubCard
import com.example.tusumba.data.events.model.EventCard
import com.example.tusumba.data.events.model.TeamRole
import java.io.IOException
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import retrofit2.Response

class MyObjectsFailure(val status: Int) : IOException("Request failed ($status)")

class MyObjectsRepository @Inject constructor(
    private val eventsApi: EventsApi,
    private val clubsApi: ClubsApi,
) {
    suspend fun events(): List<EventCard> = coroutineScope {
        val result = mutableListOf<EventCard>()
        val seen = mutableSetOf<UUID>()
        var page = 1
        do {
            val response = eventsApi.listEvents(dateFrom = LocalDate.of(1, 1, 1), page = page, size = 100).bodyOrThrow()
            checkPage(response.page, response.propertySize, response.total, response.items.size, page)
            for (batch in response.items.filter { seen.add(it.id) }.chunked(4)) {
                result.addAll(batch.map { card ->
                    async {
                        val detail = eventsApi.getEvent(card.id)
                        if (detail.code() == 404) {
                            detail.errorBody()?.close()
                            null
                        } else card.takeIf { detail.bodyOrThrow().myRole == TeamRole.owner }
                    }
                }.awaitAll().filterNotNull())
            }
            if (page.toLong() * response.propertySize >= response.total || response.items.isEmpty()) break
            if (seen.size < (page - 1L) * response.propertySize + response.items.size)
                throw IOException("Invalid events pagination")
            page++
        } while (true)
        result
    }

    suspend fun clubs(): List<ClubCard> = coroutineScope {
        val result = mutableListOf<ClubCard>()
        val seen = mutableSetOf<UUID>()
        var page = 1
        do {
            val response = clubsApi.listClubs(page = page, size = 100).bodyOrThrow()
            checkPage(response.page, response.propertySize, response.total, response.items.size, page)
            for (batch in response.items.filter { seen.add(it.id) }.chunked(4)) {
                result.addAll(batch.map { card ->
                    async {
                        val detail = clubsApi.getClub(card.id)
                        if (detail.code() == 404) {
                            detail.errorBody()?.close()
                            null
                        } else card.takeIf { detail.bodyOrThrow().isAdmin }
                    }
                }.awaitAll().filterNotNull())
            }
            if (page.toLong() * response.propertySize >= response.total || response.items.isEmpty()) break
            if (seen.size < (page - 1L) * response.propertySize + response.items.size)
                throw IOException("Invalid clubs pagination")
            page++
        } while (true)
        result
    }

    private fun checkPage(actual: Int, size: Int, total: Int, count: Int, expected: Int) {
        if (actual != expected || size !in 1..100 || total < 0 || count > size)
            throw IOException("Invalid pagination")
    }

    private fun <T> Response<T>.bodyOrThrow(): T {
        if (!isSuccessful) {
            errorBody()?.close()
            throw MyObjectsFailure(code())
        }
        return body() ?: throw IOException("Empty response")
    }
}
