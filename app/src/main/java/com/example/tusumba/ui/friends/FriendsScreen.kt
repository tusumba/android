package com.example.tusumba.ui.friends

import com.example.tusumba.ui.components.StatusBadge
import com.example.tusumba.ui.components.StatusTone

import com.example.tusumba.ui.components.NavigationButton

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.R
import com.example.tusumba.data.friends.FriendEntry
import com.example.tusumba.data.friends.FriendRequestEntry
import com.example.tusumba.data.friends.FriendRequestStatus
import com.example.tusumba.data.friends.FriendshipStatus
import com.example.tusumba.data.friends.SearchUser
import com.example.tusumba.ui.catalog.CatalogTheme
import com.example.tusumba.ui.components.ContentEmpty
import com.example.tusumba.ui.components.ContentError
import com.example.tusumba.ui.components.ContentLoading
import com.example.tusumba.ui.components.ContentStateAction
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

@Composable
fun FriendsScreen(
    userId: String?,
    onBackClick: () -> Unit,
    onSignIn: () -> Unit,
    viewModel: FriendsViewModel = hiltViewModel(),
    bottomBar: @Composable () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel, userId) {
        viewModel.onResume(userId)
        onPauseOrDispose { }
    }
    val visible = when {
        userId == null -> FriendsUiState()
        state.userId != userId -> FriendsUiState(userId = userId, friends = FriendsPageState(loading = true))
        else -> state
    }
    key(userId) {
        FriendsScreenContent(visible, onBackClick, onSignIn, viewModel::selectTab, viewModel::setQuery,
            viewModel::refresh, viewModel::loadMore, viewModel::send, viewModel::accept, viewModel::decline,
            viewModel::clearMessage, bottomBar)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FriendsScreenContent(
    state: FriendsUiState,
    onBackClick: () -> Unit,
    onSignIn: () -> Unit,
    onTab: (FriendsTab) -> Unit,
    onQuery: (String) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSend: (UUID) -> Unit,
    onAccept: (UUID) -> Unit,
    onDecline: (UUID) -> Unit,
    onClearMessage: () -> Unit,
    bottomBar: @Composable () -> Unit = {},
) {
    val signedIn = state.userId != null && !state.signInRequired
    CatalogTheme {
        Scaffold(
            bottomBar = bottomBar,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.friends_title)) },
                    navigationIcon = { NavigationButton(onBackClick) },
                    actions = {
                        if (signedIn) TextButton(onClick = onRefresh,
                            enabled = !state.busy && (state.tab != FriendsTab.SEARCH || state.validQuery)) {
                            Text(stringResource(R.string.friends_refresh))
                        }
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).imePadding()) {
                if (signedIn) {
                    ScrollableTabRow(selectedTabIndex = state.tab.ordinal, edgePadding = 12.dp) {
                        FriendsTab.entries.forEach { tab ->
                            Tab(selected = state.tab == tab, onClick = { onTab(tab) },
                                modifier = Modifier.testTag("friends_tab_${tab.name}"),
                                text = { Text(stringResource(tab.label())) })
                        }
                    }
                    if (state.tab == FriendsTab.SEARCH) {
                        OutlinedTextField(
                            value = state.query, onValueChange = onQuery,
                            label = { Text(stringResource(R.string.friends_search_label)) },
                            supportingText = { Text(stringResource(R.string.friends_search_hint)) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp)
                                .testTag("friends_search"),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { if (state.validQuery) onRefresh() }),
                            trailingIcon = if (state.query.isEmpty()) null else {
                                { TextButton(onClick = { onQuery("") }) { Text(stringResource(R.string.friends_search_clear)) } }
                            },
                        )
                    }
                }
                val listState = key(state.tab, state.query.trim()) { rememberLazyListState() }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().testTag("friends_list"),
                    contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (!signedIn) {
                        item { ContentEmpty(R.string.friends_sign_in, action = ContentStateAction(R.string.auth_sign_in, onSignIn)) }
                    } else {
                        state.message?.let { message ->
                            item {
                                Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                                    Text(message, color = MaterialTheme.colorScheme.onSurface)
                                    TextButton(onClick = onClearMessage) { Text(stringResource(R.string.friends_dismiss)) }
                                }
                            }
                        }
                        when (state.tab) {
                            FriendsTab.FRIENDS -> friendPage(state.friends, R.string.friends_list_error,
                                R.string.friends_empty, onRefresh, onLoadMore, { it.user.id.toString() },
                                ContentStateAction(R.string.friends_find) { onTab(FriendsTab.SEARCH) }) { FriendCard(it) }
                            FriendsTab.SEARCH -> if (state.validQuery) {
                                friendPage(state.search, R.string.friends_search_error, R.string.friends_search_empty,
                                    onRefresh, onLoadMore, { it.user.id.toString() }) {
                                    SearchCard(it, state, onSend, onAccept, onDecline)
                                }
                            }
                            FriendsTab.INCOMING -> friendPage(state.incoming, R.string.friends_requests_error,
                                R.string.friends_incoming_empty, onRefresh, onLoadMore, { it.id.toString() }) {
                                if (it.to.id.toString() == state.userId) {
                                    RequestCard(it, true, state, onAccept, onDecline)
                                }
                            }
                            FriendsTab.OUTGOING -> friendPage(state.outgoing, R.string.friends_requests_error,
                                R.string.friends_outgoing_empty, onRefresh, onLoadMore, { it.id.toString() }) {
                                if (it.from.id.toString() == state.userId) {
                                    RequestCard(it, false, state, onAccept, onDecline)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun <T> LazyListScope.friendPage(
    page: FriendsPageState<T>,
    @StringRes error: Int,
    @StringRes empty: Int,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    rowKey: (T) -> String,
    emptyAction: ContentStateAction? = null,
    row: @Composable (T) -> Unit,
) {
    if (page.loading) item { ContentLoading() }
    items(page.items, key = rowKey) { row(it) }
    if (page.loaded && !page.loading && page.items.isEmpty() && page.error == null) {
        item { ContentEmpty(empty, action = emptyAction) }
    }
    if (page.error != null) item { ContentError(error, onRetry) }
    if (page.loadingMore) item { ContentLoading() }
    else if (page.nextPage != null) item {
        OutlinedButton(onClick = onLoadMore, enabled = !page.loading,
            modifier = Modifier.fillMaxWidth().testTag("friends_load_more")) { Text(stringResource(R.string.friends_more)) }
    }
}

@Composable
private fun FriendCard(friend: FriendEntry) {
    FriendCardFrame(friend.user.nickname, "friend_${friend.user.id}") {
        Text(stringResource(R.string.friends_since, friend.since.displayDate()))
    }
}

@Composable
private fun SearchCard(user: SearchUser, state: FriendsUiState,
    onSend: (UUID) -> Unit, onAccept: (UUID) -> Unit, onDecline: (UUID) -> Unit) {
    FriendCardFrame(user.user.nickname, "friends_search_${user.user.id}") {
        if (user.user.id.toString() == state.userId) {
            Text(stringResource(R.string.friends_self))
        } else {
            StatusBadge(stringResource(when (user.status) {
                FriendshipStatus.NONE -> R.string.friends_not_friends
                FriendshipStatus.REQUEST_SENT -> R.string.friends_request_sent
                FriendshipStatus.REQUEST_RECEIVED -> R.string.friends_request_received
                FriendshipStatus.FRIENDS -> R.string.friends_already_friends
            }), if (user.status == FriendshipStatus.FRIENDS) StatusTone.Positive else StatusTone.Neutral)
            when (user.status) {
                FriendshipStatus.NONE -> Button(onClick = { onSend(user.user.id) }, enabled = !state.busy,
                    modifier = Modifier.testTag("friends_send_${user.user.id}")) {
                    Text(stringResource(if (state.busyUserId == user.user.id) R.string.friends_sending else R.string.friends_add))
                }
                FriendshipStatus.REQUEST_RECEIVED -> user.requestId?.let {
                    DecisionButtons(it, !state.busy, state.busyUserId == user.user.id, onAccept, onDecline)
                }
                else -> Unit
            }
        }
    }
}

@Composable
private fun RequestCard(request: FriendRequestEntry, incoming: Boolean, state: FriendsUiState,
    onAccept: (UUID) -> Unit, onDecline: (UUID) -> Unit) {
    val peer = if (incoming) request.from else request.to
    FriendCardFrame(peer.nickname, "friend_request_${request.id}") {
        Text(stringResource(R.string.friends_requested_at, request.createdAt.displayDate()))
        StatusBadge(stringResource(when (request.status) {
            FriendRequestStatus.PENDING -> R.string.friends_pending
            FriendRequestStatus.ACCEPTED -> R.string.friends_accepted
            FriendRequestStatus.DECLINED -> R.string.friends_declined
        }), when (request.status) {
            FriendRequestStatus.PENDING -> StatusTone.Attention
            FriendRequestStatus.ACCEPTED -> StatusTone.Positive
            FriendRequestStatus.DECLINED -> StatusTone.Negative
        })
        if (incoming && request.status == FriendRequestStatus.PENDING && peer.id.toString() != state.userId) {
            DecisionButtons(request.id, !state.busy, state.busyUserId == peer.id, onAccept, onDecline)
        }
    }
}

@Composable
private fun DecisionButtons(requestId: UUID, enabled: Boolean, busy: Boolean,
    onAccept: (UUID) -> Unit, onDecline: (UUID) -> Unit) {
    if (busy) Text(stringResource(R.string.friends_processing), Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { onAccept(requestId) }, enabled = enabled,
            modifier = Modifier.testTag("friends_accept_$requestId")) { Text(stringResource(R.string.friends_accept)) }
        OutlinedButton(onClick = { onDecline(requestId) }, enabled = enabled,
            modifier = Modifier.testTag("friends_decline_$requestId")) { Text(stringResource(R.string.friends_decline)) }
    }
}

@Composable
private fun FriendCardFrame(name: String, tag: String, content: @Composable () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth().testTag(tag)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@StringRes
private fun FriendsTab.label(): Int = when (this) {
    FriendsTab.FRIENDS -> R.string.friends_title
    FriendsTab.SEARCH -> R.string.friends_search_tab
    FriendsTab.INCOMING -> R.string.friends_incoming_tab
    FriendsTab.OUTGOING -> R.string.friends_outgoing_tab
}

private val FriendsDateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale("ru"))
private val FriendsTimeZone = ZoneId.of("Asia/Novosibirsk")
private fun OffsetDateTime.displayDate(): String = atZoneSameInstant(FriendsTimeZone).format(FriendsDateFormat)
