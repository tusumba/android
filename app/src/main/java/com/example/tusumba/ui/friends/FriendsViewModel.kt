package com.example.tusumba.ui.friends

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.data.friends.FriendApiException
import com.example.tusumba.data.friends.FriendRequestEntry
import com.example.tusumba.data.friends.FriendRequestStatus
import com.example.tusumba.data.friends.FriendsPage
import com.example.tusumba.data.friends.FriendsRepository
import com.example.tusumba.data.friends.FriendshipStatus
import com.example.tusumba.data.friends.RequestDirection
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class FriendsViewModel @Inject constructor(private val repository: FriendsRepository) : ViewModel() {
    private val mutableState = MutableStateFlow(FriendsUiState())
    internal val state = mutableState.asStateFlow()
    private val reads = mutableMapOf<FriendsTab, Job>()
    private var debounce: Job? = null
    private var action: Job? = null

    fun setAccount(userId: String?) {
        if (state.value.userId == userId) return
        cancelReads()
        action?.cancel()
        mutableState.value = FriendsUiState(userId = userId)
    }

    fun onResume(userId: String?) {
        setAccount(userId)
        if (userId == null) return
        mutableState.value = state.value.copy(signInRequired = false)
        refresh()
    }

    internal fun selectTab(tab: FriendsTab) {
        if (state.value.tab == tab) return
        mutableState.value = state.value.copy(tab = tab, message = null)
        if (!state.value.busy && !loaded(tab)) loadTab(tab)
    }

    fun setQuery(value: String) {
        val sameQuery = value.trim() == state.value.query.trim()
        mutableState.value = state.value.copy(query = value)
        if (sameQuery) return
        debounce?.cancel()
        reads.remove(FriendsTab.SEARCH)?.cancel()
        mutableState.value = state.value.copy(search = FriendsPageState(loading = state.value.validQuery), message = null)
        if (!state.value.validQuery || state.value.userId == null || state.value.signInRequired) return
        debounce = viewModelScope.launch {
            delay(300)
            if (!state.value.busy) loadTab(FriendsTab.SEARCH)
        }
    }

    fun refresh() {
        if (state.value.busy) return
        debounce?.cancel()
        loadTab(state.value.tab)
    }

    fun loadMore() {
        if (state.value.busy) return
        loadTab(state.value.tab, more = true)
    }

    fun clearMessage() { mutableState.value = state.value.copy(message = null) }

    fun send(userId: UUID) {
        val me = accountId() ?: return
        if (state.value.busy || state.value.signInRequired) return
        if (userId == me) {
            message("Нельзя добавить в друзья самого себя.")
            return
        }
        val row = state.value.search.items.find { it.user.id == userId }
        when (row?.status) {
            null -> { message("Пользователь не найден."); return }
            FriendshipStatus.FRIENDS -> { message("Пользователь уже у вас в друзьях."); return }
            FriendshipStatus.REQUEST_SENT, FriendshipStatus.REQUEST_RECEIVED -> {
                message("Запрос в друзья уже отправлен."); return
            }
            FriendshipStatus.NONE -> Unit
        }
        mutate(userId, null, "Не удалось отправить запрос в друзья. Попробуйте позже.",
            "Запрос в друзья отправлен.") { repository.send(userId) }
    }

    fun accept(requestId: UUID) = decide(requestId, accept = true)
    fun decline(requestId: UUID) = decide(requestId, accept = false)

    private fun decide(requestId: UUID, accept: Boolean) {
        val me = accountId() ?: return
        if (state.value.busy || state.value.signInRequired) return
        val incoming = state.value.incoming.items.find {
            it.id == requestId && it.to.id == me && it.from.id != me && it.status == FriendRequestStatus.PENDING
        }
        val found = state.value.search.items.find {
            it.requestId == requestId && it.user.id != me && it.status == FriendshipStatus.REQUEST_RECEIVED
        }
        val peerId = incoming?.from?.id ?: found?.user?.id ?: run {
            message("Запрос в друзья не найден.")
            return
        }
        val expected = if (accept) FriendRequestStatus.ACCEPTED else FriendRequestStatus.DECLINED
        mutate(peerId, requestId, "Не удалось обработать запрос в друзья. Попробуйте позже.",
            if (accept) "Запрос принят." else "Запрос отклонён.") {
            val result = if (accept) repository.accept(requestId) else repository.decline(requestId)
            if (result.id != requestId || result.status != expected || result.to.id != me) {
                throw IOException("Invalid friend request decision response")
            }
            result
        }
    }

    private fun mutate(
        peerId: UUID,
        requestId: UUID?,
        fallback: String,
        success: String,
        call: suspend () -> FriendRequestEntry,
    ) {
        cancelReads()
        mutableState.value = withoutLoading(state.value).copy(busyUserId = peerId, message = null)
        action = viewModelScope.launch {
            try {
                val result = call()
                currentCoroutineContext().ensureActive()
                val me = accountId() ?: return@launch
                if (!((result.from.id == me && result.to.id == peerId) || (result.to.id == me && result.from.id == peerId))) {
                    throw IOException("Invalid friend request participants")
                }
                val relation = when (result.status) {
                    FriendRequestStatus.ACCEPTED -> FriendshipStatus.FRIENDS
                    FriendRequestStatus.DECLINED -> FriendshipStatus.NONE
                    FriendRequestStatus.PENDING -> if (result.from.id == me) FriendshipStatus.REQUEST_SENT else FriendshipStatus.REQUEST_RECEIVED
                }
                val current = state.value
                mutableState.value = current.copy(
                    busyUserId = null, message = success,
                    search = current.search.copy(items = current.search.items.map {
                        if (it.user.id == peerId) it.copy(status = relation,
                            requestId = result.id.takeIf { result.status == FriendRequestStatus.PENDING }) else it
                    }),
                    incoming = current.incoming.copy(items = current.incoming.items.filterNot { it.id == result.id }),
                    outgoing = current.outgoing.copy(items = current.outgoing.items.map { if (it.id == result.id) result else it }),
                )
                reloadAfterMutation(result.status == FriendRequestStatus.ACCEPTED)
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                val failure = error as? FriendApiException
                if (failure?.status == 401) {
                    requireSignIn()
                    return@launch
                }
                var current = state.value.copy(busyUserId = null, message = failure?.message ?: fallback)
                if (failure?.code == "already_friends") {
                    current = current.copy(search = current.search.copy(items = current.search.items.map {
                        if (it.user.id == peerId) it.copy(status = FriendshipStatus.FRIENDS, requestId = null) else it
                    }))
                }
                val processed = failure?.code == "friend_request_not_pending"
                val unavailable = failure?.code == "friend_request_not_found" || (requestId != null && failure?.status == 404)
                if (processed || unavailable) {
                    // Incoming API omits processed requests. Do not retain obsolete decision buttons.
                    current = current.copy(incoming = current.incoming.copy(items = current.incoming.items.filterNot { it.id == requestId }))
                }
                if (failure?.code == "friend_request_already_exists" || processed || unavailable) {
                    // Re-fetch the direction/status; a conflict does not tell us who sent the pending request.
                    current = current.copy(search = current.search.copy(items = current.search.items.filterNot { it.user.id == peerId }))
                }
                mutableState.value = current
                if (processed || unavailable || failure?.code in setOf("already_friends", "friend_request_already_exists")) {
                    reloadAfterMutation(refreshFriends = true)
                } else if (!loaded(state.value.tab)) loadTab(state.value.tab)
            }
        }
    }

    private fun reloadAfterMutation(refreshFriends: Boolean) {
        // A mutation shifts page offsets. Restart the affected lists at page 1.
        val tabs = linkedSetOf<FriendsTab>()
        if (refreshFriends) tabs += FriendsTab.FRIENDS
        if (state.value.incoming.loaded || state.value.tab == FriendsTab.INCOMING) tabs += FriendsTab.INCOMING
        if (state.value.outgoing.loaded || state.value.tab == FriendsTab.OUTGOING) tabs += FriendsTab.OUTGOING
        if (state.value.validQuery) tabs += FriendsTab.SEARCH
        if (!loaded(state.value.tab)) tabs += state.value.tab
        tabs.forEach { loadTab(it) }
    }

    private fun loadTab(tab: FriendsTab, more: Boolean = false) {
        if (state.value.userId == null || state.value.signInRequired || state.value.busy) return
        when (tab) {
            FriendsTab.FRIENDS -> load(tab, more, { it.friends }, { s, p -> s.copy(friends = p) },
                { repository.friends(it) }, { it.user.id }, "Не удалось загрузить список друзей. Попробуйте позже.")
            FriendsTab.INCOMING -> load(tab, more, { it.incoming }, { s, p -> s.copy(incoming = p) },
                { repository.requests(RequestDirection.INCOMING, it) }, { it.id }, "Не удалось загрузить запросы в друзья. Попробуйте позже.")
            FriendsTab.OUTGOING -> load(tab, more, { it.outgoing }, { s, p -> s.copy(outgoing = p) },
                { repository.requests(RequestDirection.OUTGOING, it) }, { it.id }, "Не удалось загрузить запросы в друзья. Попробуйте позже.")
            FriendsTab.SEARCH -> {
                if (!state.value.validQuery) return
                val query = state.value.query.trim()
                load(tab, more, { it.search }, { s, p -> s.copy(search = p) },
                    { repository.search(query, it) }, { it.user.id }, "Не удалось найти пользователей. Попробуйте позже.")
            }
        }
    }

    private fun <T> load(
        tab: FriendsTab,
        more: Boolean,
        content: (FriendsUiState) -> FriendsPageState<T>,
        update: (FriendsUiState, FriendsPageState<T>) -> FriendsUiState,
        fetch: suspend (Int) -> FriendsPage<T>,
        key: (T) -> Any,
        fallback: String,
    ) {
        val old = content(state.value)
        val page = if (more) old.nextPage ?: return else 1
        if (more && (old.loading || old.loadingMore)) return
        reads.remove(tab)?.cancel()
        mutableState.value = update(state.value, old.copy(loading = !more, loadingMore = more,
            nextPage = if (more) old.nextPage else null, error = null))
        reads[tab] = viewModelScope.launch {
            try {
                val result = fetch(page)
                currentCoroutineContext().ensureActive()
                if (result.page != page) throw IOException("Invalid friends page")
                val rows = ((if (more) content(state.value).items else emptyList()) + result.items).distinctBy(key)
                mutableState.value = update(state.value, FriendsPageState(rows, loaded = true, nextPage = result.nextPage))
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                if ((error as? FriendApiException)?.status == 401) requireSignIn()
                else mutableState.value = update(state.value, content(state.value).copy(
                    loading = false, loadingMore = false, error = (error as? FriendApiException)?.message ?: fallback))
            }
        }
    }

    private fun loaded(tab: FriendsTab) = when (tab) {
        FriendsTab.FRIENDS -> state.value.friends.loaded
        FriendsTab.SEARCH -> state.value.search.loaded
        FriendsTab.INCOMING -> state.value.incoming.loaded
        FriendsTab.OUTGOING -> state.value.outgoing.loaded
    }

    private fun accountId(): UUID? = state.value.userId?.let { runCatching { UUID.fromString(it) }.getOrNull() }
    private fun message(text: String) { mutableState.value = state.value.copy(message = text) }
    private fun requireSignIn() {
        cancelReads()
        mutableState.value = FriendsUiState(userId = state.value.userId, tab = state.value.tab, signInRequired = true)
    }
    private fun cancelReads() {
        debounce?.cancel()
        reads.values.forEach { it.cancel() }
        reads.clear()
    }
    private fun withoutLoading(state: FriendsUiState) = state.copy(
        friends = state.friends.copy(loading = false, loadingMore = false),
        search = state.search.copy(loading = false, loadingMore = false),
        incoming = state.incoming.copy(loading = false, loadingMore = false),
        outgoing = state.outgoing.copy(loading = false, loadingMore = false),
    )
}
