package com.example.tusumba.ui.friends

import com.example.tusumba.data.friends.FriendEntry
import com.example.tusumba.data.friends.FriendRequestEntry
import com.example.tusumba.data.friends.SearchUser
import java.util.UUID

internal enum class FriendsTab { FRIENDS, SEARCH, INCOMING, OUTGOING }

internal data class FriendsPageState<T>(
    val items: List<T> = emptyList(),
    val loaded: Boolean = false,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val nextPage: Int? = null,
    val error: String? = null,
)

internal data class FriendsUiState(
    val userId: String? = null,
    val tab: FriendsTab = FriendsTab.FRIENDS,
    val query: String = "",
    val friends: FriendsPageState<FriendEntry> = FriendsPageState(),
    val search: FriendsPageState<SearchUser> = FriendsPageState(),
    val incoming: FriendsPageState<FriendRequestEntry> = FriendsPageState(),
    val outgoing: FriendsPageState<FriendRequestEntry> = FriendsPageState(),
    val busyUserId: UUID? = null,
    val message: String? = null,
    val signInRequired: Boolean = false,
) {
    val busy: Boolean get() = busyUserId != null
    val validQuery: Boolean get() = query.trim().let { it.codePointCount(0, it.length) in 2..32 }
}
