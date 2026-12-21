package com.example.tusumba.ui.tickets

import com.example.tusumba.ui.components.NavigationButton

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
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
import com.example.tusumba.ui.catalog.CatalogTheme
import com.example.tusumba.ui.components.ContentEmpty
import com.example.tusumba.ui.components.ContentError
import com.example.tusumba.ui.components.ContentLoading
import com.example.tusumba.ui.components.ContentStateAction

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationTicketScreen(
    userId: String?,
    onBackClick: () -> Unit,
    onSignIn: () -> Unit,
    onEventClick: (String) -> Unit,
    viewModel: NotificationTicketViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel, userId) {
        viewModel.refresh(userId)
        onPauseOrDispose { }
    }
    val content = when {
        userId == null -> NotificationTicketContent.SignInRequired
        state.userId != userId -> NotificationTicketContent.Loading
        else -> state.content
    }

    CatalogTheme {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.my_registrations_ticket)) },
                    navigationIcon = { NavigationButton(onBackClick) },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            },
        ) { padding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(padding)
                    .verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (content) {
                    NotificationTicketContent.SignInRequired -> ContentEmpty(
                        R.string.notification_ticket_sign_in,
                        action = ContentStateAction(R.string.auth_sign_in, onSignIn),
                    )
                    NotificationTicketContent.Loading -> ContentLoading()
                    NotificationTicketContent.NotFound -> ContentEmpty(R.string.notification_ticket_not_found)
                    NotificationTicketContent.Error -> ContentError(
                        R.string.notification_ticket_load_error,
                        onRetry = { viewModel.refresh(userId) },
                    )
                    is NotificationTicketContent.Data -> {
                        Text(stringResource(R.string.notification_ticket_code), style = MaterialTheme.typography.titleMedium)
                        TicketQrCode(content.ticket.code)
                        SelectionContainer { Text(content.ticket.code) }
                        Button(onClick = { onEventClick(content.ticket.eventId.toString()) }) {
                            Text(stringResource(R.string.notification_ticket_open_event))
                        }
                    }
                }
            }
        }
    }
}
