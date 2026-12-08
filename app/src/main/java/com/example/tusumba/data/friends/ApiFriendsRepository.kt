package com.example.tusumba.data.friends

import com.example.tusumba.data.identity.api.DefaultApi
import com.example.tusumba.data.identity.model.FriendRequest
import com.example.tusumba.data.identity.model.RecipientRequest
import com.example.tusumba.data.identity.model.UserPublic
import com.example.tusumba.data.identity.model.UserSearchItem
import java.io.IOException
import java.time.DateTimeException
import java.util.UUID
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import retrofit2.Response

private const val PageSize = 20
private const val SearchFailure = "Не удалось выполнить поиск пользователей. Попробуйте позже."
private const val FriendsFailure = "Не удалось загрузить список друзей. Попробуйте позже."
private const val RequestsFailure = "Не удалось загрузить запросы в друзья. Попробуйте позже."
private const val SendFailure = "Не удалось отправить запрос в друзья. Попробуйте позже."
private const val DecisionFailure = "Не удалось обработать запрос в друзья. Попробуйте позже."

class ApiFriendsRepository(private val api: DefaultApi, private val json: Json) : FriendsRepository {
    override suspend fun search(query: String, page: Int): FriendsPage<SearchUser> =
        request(SearchFailure, { api.searchUsers(query = query.trim(), page = page, size = PageSize) }) { result ->
            checkedPage(result.items.map { item ->
                SearchUser(FriendUser(item.id, item.nickname), when (item.friendshipStatus) {
                    UserSearchItem.FriendshipStatus.none -> FriendshipStatus.NONE
                    UserSearchItem.FriendshipStatus.request_sent -> FriendshipStatus.REQUEST_SENT
                    UserSearchItem.FriendshipStatus.request_received -> FriendshipStatus.REQUEST_RECEIVED
                    UserSearchItem.FriendshipStatus.friends -> FriendshipStatus.FRIENDS
                }, item.friendRequestId)
            }, result.total, result.page, result.propertySize, page)
        }

    override suspend fun friends(page: Int): FriendsPage<FriendEntry> =
        request(FriendsFailure, { api.listMyFriends(page = page, size = PageSize) }) { result ->
            checkedPage(result.items.map { FriendEntry(it.user.toFriendUser(), it.since) },
                result.total, result.page, result.propertySize, page)
        }

    override suspend fun requests(direction: RequestDirection, page: Int): FriendsPage<FriendRequestEntry> =
        request(RequestsFailure, {
            api.listFriendRequests(direction = when (direction) {
                RequestDirection.INCOMING -> DefaultApi.DirectionListFriendRequests.incoming
                RequestDirection.OUTGOING -> DefaultApi.DirectionListFriendRequests.outgoing
            }, page = page, size = PageSize)
        }) { result ->
            checkedPage(result.items.map { it.toEntry() }, result.total, result.page, result.propertySize, page)
        }

    override suspend fun send(userId: UUID): FriendRequestEntry =
        request(SendFailure, { api.createFriendRequest(RecipientRequest(userId)) }) { it.toEntry() }

    override suspend fun accept(requestId: UUID): FriendRequestEntry =
        request(DecisionFailure, { api.acceptFriendRequest(requestId) }) { it.toEntry() }

    override suspend fun decline(requestId: UUID): FriendRequestEntry =
        request(DecisionFailure, { api.declineFriendRequest(requestId) }) { it.toEntry() }

    private suspend fun <T, R> request(fallback: String, call: suspend () -> Response<T>, map: (T) -> R): R = try {
        val response = call()
        if (!response.isSuccessful) throw response.failure(fallback)
        map(response.body() ?: throw IOException("Empty Identity response"))
    } catch (error: FriendApiException) {
        throw error
    } catch (error: IOException) {
        throw IOException(fallback, error)
    } catch (error: IllegalArgumentException) {
        throw IOException(fallback, error)
    } catch (error: DateTimeException) {
        throw IOException(fallback, error)
    }

    private fun <T> Response<T>.failure(fallback: String): FriendApiException {
        val body = errorBody()?.use { it.string() }
        val error = try {
            (body?.let { json.parseToJsonElement(it) } as? JsonObject)?.get("error") as? JsonObject
        } catch (_: IllegalArgumentException) { null }
        val machineCode = (error?.get("code") as? JsonPrimitive)?.contentOrNull
        val message = when {
            code() >= 500 -> fallback
            code() == 401 -> "Войдите, чтобы продолжить."
            else -> when (machineCode) {
                "already_friends" -> "Пользователь уже у вас в друзьях."
                "friend_request_already_exists" -> "Запрос в друзья уже отправлен."
                "user_not_found" -> "Пользователь не найден."
                "cannot_friend_self" -> "Нельзя добавить в друзья самого себя."
                "friend_request_not_found" -> "Запрос в друзья не найден."
                "friend_request_not_pending" -> "Запрос уже обработан."
                else -> (error?.get("message") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: fallback
            }
        }
        return FriendApiException(code(), machineCode, message)
    }

    private fun <T> checkedPage(items: List<T>, total: Int, page: Int, size: Int, requestedPage: Int): FriendsPage<T> {
        require(page == requestedPage) { "Unexpected Identity page" }
        return FriendsPage(items, total, page, size)
    }

    private fun UserPublic.toFriendUser() = FriendUser(id, nickname)

    private fun FriendRequest.toEntry() = FriendRequestEntry(id, fromUser.toFriendUser(), toUser.toFriendUser(),
        when (status) {
            FriendRequest.Status.pending -> FriendRequestStatus.PENDING
            FriendRequest.Status.accepted -> FriendRequestStatus.ACCEPTED
            FriendRequest.Status.declined -> FriendRequestStatus.DECLINED
        }, createdAt)
}
