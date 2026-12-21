package com.example.tusumba.data.events

import com.example.tusumba.data.identity.api.DefaultApi
import com.example.tusumba.data.local.TokenManager
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Names available from the signed-in account's social lists and user search. */
@Singleton
class AvailableUserNames @Inject constructor(
    private val identity: DefaultApi,
    private val session: TokenManager,
) {
    private val names = ConcurrentHashMap<UUID, String>()
    private var accountId: String? = null

    @Synchronized
    private fun refreshAccount(): String? {
        val current = session.getUser()?.id
        if (current != accountId) {
            names.clear()
            accountId = current
        }
        return current
    }

    fun remember(id: UUID, nickname: String) {
        if (refreshAccount() != null && nickname.isNotBlank()) names[id] = nickname
    }

    suspend fun find(ids: Set<UUID>): Map<UUID, String> {
        val account = refreshAccount() ?: return emptyMap()
        session.getUser()?.let { user ->
            runCatching { UUID.fromString(user.id) }.getOrNull()?.let { remember(it, user.nickname) }
        }
        if (ids.any { !names.containsKey(it) }) {
            var page = 1
            while (true) {
                val result = try {
                    val response = identity.listMyFriends(page = page, size = 100)
                    if (!response.isSuccessful) {
                        response.errorBody()?.close()
                        break
                    }
                    response.body() ?: break
                } catch (_: IOException) {
                    break
                } catch (_: IllegalArgumentException) {
                    break
                }
                if (refreshAccount() != account) return emptyMap()
                if (result.page != page || result.propertySize !in 1..100 || result.total < 0) break
                result.items.forEach { remember(it.user.id, it.user.nickname) }
                if (ids.all(names::containsKey) || result.items.isEmpty() ||
                    page.toLong() * result.propertySize >= result.total) break
                page++
            }
        }
        if (refreshAccount() != account) return emptyMap()
        return names.filterKeys { it in ids }
    }
}
