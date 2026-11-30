package com.example.tusumba.ui.participants

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.R
import com.example.tusumba.data.ticketing.model.RegistrationSource
import com.example.tusumba.ui.catalog.CatalogTheme
import com.example.tusumba.ui.components.ContentEmpty
import com.example.tusumba.ui.components.ContentError
import com.example.tusumba.ui.components.ContentLoading
import com.example.tusumba.ui.components.ContentStateAction

@Composable
fun EventParticipantsScreen(
    userId: String?,
    onBackClick: () -> Unit,
    onSignIn: () -> Unit,
    viewModel: EventParticipantsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel, userId) {
        viewModel.refresh(userId)
        onPauseOrDispose { viewModel.refresh(null) }
    }
    val content = when {
        userId == null -> EventParticipantsContent.SignInRequired
        state.accountId != userId -> EventParticipantsContent.Loading
        else -> state.content
    }
    EventParticipantsScreenContent(content, onBackClick, onSignIn, onRetry = { viewModel.refresh(userId) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EventParticipantsScreenContent(
    content: EventParticipantsContent,
    onBackClick: () -> Unit,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
) {
    CatalogTheme {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.event_participants_title)) },
                    navigationIcon = {
                        TextButton(onClick = onBackClick) { Text(stringResource(R.string.auth_back)) }
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            },
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
            ) {
                when (content) {
                    EventParticipantsContent.Loading -> item {
                        ContentLoading(label = R.string.event_participants_loading)
                    }
                    EventParticipantsContent.Empty -> item { ContentEmpty(R.string.event_participants_empty) }
                    EventParticipantsContent.SignInRequired -> item {
                        ContentEmpty(
                            R.string.event_participants_sign_in,
                            action = ContentStateAction(R.string.auth_sign_in, onSignIn),
                        )
                    }
                    EventParticipantsContent.Forbidden -> item {
                        ContentEmpty(R.string.event_participants_forbidden)
                    }
                    EventParticipantsContent.Error -> item {
                        ContentError(R.string.event_participants_error, onRetry)
                    }
                    is EventParticipantsContent.Loaded -> items(content.rows, key = { it.registrationId }) { row ->
                        val sourceLabel = when (row.source) {
                            RegistrationSource.ticket -> R.string.event_participant_ticket
                            RegistrationSource.free_signup -> R.string.event_participant_free_signup
                        }
                        ListItem(
                            headlineContent = {
                                Text(
                                    if (row.isAnonymous) stringResource(R.string.event_participant_anonymous)
                                    else row.nickname ?: stringResource(R.string.event_participant_name_unavailable),
                                )
                            },
                            supportingContent = { Text(stringResource(sourceLabel)) },
                        )
                    }
                }
            }
        }
    }
}
