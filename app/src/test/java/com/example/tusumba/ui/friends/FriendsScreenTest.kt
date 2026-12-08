package com.example.tusumba.ui.friends

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.example.tusumba.data.friends.FriendEntry
import com.example.tusumba.data.friends.FriendRequestEntry
import com.example.tusumba.data.friends.FriendRequestStatus
import com.example.tusumba.data.friends.FriendUser
import com.example.tusumba.data.friends.FriendshipStatus
import com.example.tusumba.data.friends.SearchUser
import java.time.OffsetDateTime
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FriendsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val owner = FriendUser(UUID.fromString("00000000-0000-0000-0000-000000000001"), "Владелец")
    private val peer = FriendUser(UUID.fromString("00000000-0000-0000-0000-000000000002"), "Мария")
    private val requestId = UUID.fromString("00000000-0000-0000-0000-000000000003")
    private val date = OffsetDateTime.parse("2026-12-01T22:30:00Z")
    private val base = FriendsUiState(userId = owner.id.toString())
    private val incoming = FriendRequestEntry(requestId, peer, owner, FriendRequestStatus.PENDING, date)

    @Test fun emptyFriendsOfferSearchAndTabsNavigateWithoutMutations() {
        var selected: FriendsTab? = null
        show(base.copy(friends = FriendsPageState(loaded = true)), onTab = { selected = it })
        compose.onNodeWithText("У вас пока нет друзей.").assertIsDisplayed()
        compose.onNodeWithText("Найти друзей").performClick()
        assertEquals(FriendsTab.SEARCH, selected)
        compose.onNodeWithTag("friends_tab_INCOMING").performClick()
        assertEquals(FriendsTab.INCOMING, selected)
    }

    @Test fun guestIsOfferedSignInAndNeverSeesPreviousAccountRows() {
        var signIns = 0
        show(base.copy(userId = null, friends = FriendsPageState(items = listOf(FriendEntry(peer, date)), loaded = true)),
            onSignIn = { signIns++ })
        compose.onNodeWithText("Мария").assertDoesNotExist()
        compose.onNodeWithText("Войти").performClick()
        assertEquals(1, signIns)
        compose.onNodeWithTag("friends_tab_SEARCH").assertDoesNotExist()
    }

    @Test fun expiredSessionAlsoHidesCachedFriends() {
        show(base.copy(signInRequired = true, friends = FriendsPageState(items = listOf(FriendEntry(peer, date)), loaded = true)))
        compose.onNodeWithText("Мария").assertDoesNotExist()
        compose.onNodeWithText("Войдите, чтобы искать пользователей и управлять друзьями.").assertIsDisplayed()
    }

    @Test fun searchForNewUserSendsIdAndInputChangesAreForwarded() {
        var sent: UUID? = null
        var query = ""
        show(base.copy(tab = FriendsTab.SEARCH, query = "Ма", search = FriendsPageState(
            items = listOf(SearchUser(peer, FriendshipStatus.NONE, null)), loaded = true)),
            onSend = { sent = it }, onQuery = { query = it })
        compose.onNodeWithTag("friends_search").performTextReplacement("Мария")
        assertEquals("Мария", query)
        compose.onNodeWithText("Добавить в друзья").performClick()
        assertEquals(peer.id, sent)
    }

    @Test fun pendingFriendAndSelfCannotSendDuplicateRequests() {
        val friend = FriendUser(UUID.randomUUID(), "Николай")
        show(base.copy(tab = FriendsTab.SEARCH, query = "ар", search = FriendsPageState(items = listOf(
            SearchUser(peer, FriendshipStatus.REQUEST_SENT, requestId),
            SearchUser(friend, FriendshipStatus.FRIENDS, null),
            SearchUser(owner, FriendshipStatus.NONE, null)), loaded = true)))
        compose.onNodeWithText("Запрос отправлен").assertIsDisplayed()
        compose.onNodeWithText("Уже в друзьях").assertIsDisplayed()
        compose.onNodeWithTag("friends_list").performScrollToNode(hasText("Это вы"))
        compose.onNodeWithText("Это вы").assertIsDisplayed()
        compose.onNodeWithText("Добавить в друзья").assertDoesNotExist()
    }

    @Test fun incomingDecisionUsesRequestIdAndShowsDateInNovosibirsk() {
        var accepted: UUID? = null
        var declined: UUID? = null
        show(base.copy(tab = FriendsTab.INCOMING, incoming = FriendsPageState(items = listOf(incoming), loaded = true)),
            onAccept = { accepted = it }, onDecline = { declined = it })
        compose.onNodeWithText("Мария").assertIsDisplayed()
        compose.onNodeWithText("Отправлен 02.12.2026").assertIsDisplayed()
        compose.onNodeWithText("Ожидает ответа").assertIsDisplayed()
        compose.onNodeWithTag("friends_accept_$requestId").performClick()
        compose.onNodeWithTag("friends_decline_$requestId").performClick()
        assertEquals(requestId, accepted)
        assertEquals(requestId, declined)
    }

    @Test fun receivedSearchRequestCanBeAnsweredAndBusyDisablesBothDecisions() {
        show(base.copy(tab = FriendsTab.SEARCH, query = "Ма", busyUserId = peer.id,
            search = FriendsPageState(items = listOf(SearchUser(peer, FriendshipStatus.REQUEST_RECEIVED, requestId)), loaded = true)))
        compose.onNodeWithText("Входящий запрос").assertIsDisplayed()
        compose.onNodeWithText("Сохранение…").assertIsDisplayed()
        compose.onNodeWithTag("friends_accept_$requestId").assertIsNotEnabled()
        compose.onNodeWithTag("friends_decline_$requestId").assertIsNotEnabled()
    }

    @Test fun outgoingRejectionShowsStatusAndHasNoDecisionActions() {
        show(base.copy(tab = FriendsTab.OUTGOING, outgoing = FriendsPageState(items = listOf(
            incoming.copy(from = owner, to = peer, status = FriendRequestStatus.DECLINED)), loaded = true)))
        compose.onNodeWithText("Мария").assertIsDisplayed()
        compose.onNodeWithText("Отклонён").assertIsDisplayed()
        compose.onNodeWithText("Принять").assertDoesNotExist()
        compose.onNodeWithText("Отклонить").assertDoesNotExist()
    }

    @Test fun foreignIncomingRequestNeverOffersActionsOrExposesItsSender() {
        show(base.copy(tab = FriendsTab.INCOMING, incoming = FriendsPageState(
            items = listOf(incoming.copy(to = FriendUser(UUID.randomUUID(), "Другой"))), loaded = true)))
        compose.onNodeWithText("Мария").assertDoesNotExist()
        compose.onNodeWithText("Принять").assertDoesNotExist()
        compose.onNodeWithText("Отклонить").assertDoesNotExist()
    }

    @Test fun friendDateAndExistingRowsRemainVisibleWhenNextPageFails() {
        var refreshes = 0
        var more = 0
        show(base.copy(friends = FriendsPageState(items = listOf(FriendEntry(peer, date)), loaded = true,
            nextPage = 2, error = "Offline")), onRefresh = { refreshes++ }, onLoadMore = { more++ })
        compose.onNodeWithText("Мария").assertIsDisplayed()
        compose.onNodeWithText("Друзья с 02.12.2026").assertIsDisplayed()
        compose.onNodeWithText("Повторить").performClick()
        assertEquals(1, refreshes)
        compose.onNodeWithTag("friends_list").performScrollToNode(hasText("Показать ещё"))
        compose.onNodeWithTag("friends_load_more").performClick()
        assertEquals(1, more)
    }

    private fun show(
        state: FriendsUiState,
        onSignIn: () -> Unit = {},
        onTab: (FriendsTab) -> Unit = {},
        onQuery: (String) -> Unit = {},
        onRefresh: () -> Unit = {},
        onLoadMore: () -> Unit = {},
        onSend: (UUID) -> Unit = {},
        onAccept: (UUID) -> Unit = {},
        onDecline: (UUID) -> Unit = {},
    ) {
        compose.setContent {
            FriendsScreenContent(state, {}, onSignIn, onTab, onQuery, onRefresh, onLoadMore,
                onSend, onAccept, onDecline, {})
        }
    }
}
