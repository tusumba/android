package com.example.tusumba.data.friends

import java.io.IOException
import java.time.OffsetDateTime
import java.util.UUID

enum class FriendshipStatus { NONE, REQUEST_SENT, REQUEST_RECEIVED, FRIENDS }
enum class FriendRequestStatus { PENDING, ACCEPTED, DECLINED }
enum class RequestDirection { INCOMING, OUTGOING }

data class FriendUser(val id: UUID, val nickname: String)

data class SearchUser(
    val user: FriendUser,
    val status: FriendshipStatus,
    val requestId: UUID?,
)

data class FriendEntry(val user: FriendUser, val since: OffsetDateTime)

data class FriendRequestEntry(
    val id: UUID,
    val from: FriendUser,
    val to: FriendUser,
    val status: FriendRequestStatus,
    val createdAt: OffsetDateTime,
)

data class FriendsPage<T>(val items: List<T>, val total: Int, val page: Int, val size: Int) {
    init {
        require(total >= 0 && page >= 1 && size in 1..100 && items.size <= size) { "Invalid friends pagination" }
    }

    val nextPage: Int?
        get() = if (items.isNotEmpty() && page.toLong() * size < total) page + 1 else null
}

interface FriendsRepository {
    suspend fun search(query: String, page: Int = 1): FriendsPage<SearchUser>
    suspend fun friends(page: Int = 1): FriendsPage<FriendEntry>
    suspend fun requests(direction: RequestDirection, page: Int = 1): FriendsPage<FriendRequestEntry>
    suspend fun send(userId: UUID): FriendRequestEntry
    suspend fun accept(requestId: UUID): FriendRequestEntry
    suspend fun decline(requestId: UUID): FriendRequestEntry
}

class FriendApiException(
    val status: Int,
    val code: String?,
    override val message: String,
) : IOException(message)
