package com.example.tusumba.data.events

import com.example.tusumba.data.events.model.Organizer
import com.example.tusumba.data.identity.api.DefaultApi as IdentityApi
import java.io.IOException
import java.util.UUID

interface EventPeopleRepository {
    suspend fun getOrganizerName(organizer: Organizer): String?
}

class ApiEventPeopleRepository(private val identityApi: IdentityApi) : EventPeopleRepository {
    override suspend fun getOrganizerName(organizer: Organizer): String? =
        when (organizer.type) {
            Organizer.Type.club -> organizer.clubName?.takeIf { it.isNotBlank() }
            Organizer.Type.user -> organizer.userId?.let { getNickname(it) }
        }

    private suspend fun getNickname(userId: UUID): String? =
        try {
            val response = identityApi.getUser(userId)
            response
                .body()
                ?.takeIf { response.isSuccessful && it.id == userId }
                ?.nickname
                ?.takeIf { it.isNotBlank() }
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
}
