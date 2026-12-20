package com.example.tusumba.ui.tickets

import androidx.compose.material3.OutlinedButton

import com.example.tusumba.ui.components.NavigationButton

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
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
import com.example.tusumba.data.catalog.Money
import com.example.tusumba.data.catalog.formatRubles
import com.example.tusumba.ui.catalog.CatalogTheme
import com.example.tusumba.ui.components.ContentEmpty
import com.example.tusumba.ui.components.ContentError
import com.example.tusumba.ui.components.ContentLoading
import com.example.tusumba.ui.components.ContentStateAction
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val TicketDateFormat =
    DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale.forLanguageTag("ru"))

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun MyTicketsScreen(
    userId: String?,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onTicket: (String) -> Unit,
    viewModel: MyTicketsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel, userId) {
        viewModel.refresh(userId)
        onPauseOrDispose {}
    }

    CatalogTheme {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.my_tickets_title)) },
                    navigationIcon = { NavigationButton(onBack) },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            },
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    userId == null || state.signInRequired && state.userId == userId ->
                        item {
                            ContentEmpty(
                                R.string.my_tickets_sign_in,
                                action = ContentStateAction(R.string.auth_sign_in, onSignIn),
                            )
                        }
                    state.userId != userId -> item { ContentLoading() }
                    else -> {
                        items(state.tickets, key = { it.id.toString() }) { ticket ->
                            OutlinedCard(
                                onClick = { onTicket(ticket.id.toString()) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    val date =
                                        ticket.purchasedAt
                                            .atZoneSameInstant(ZoneId.systemDefault())
                                            .format(TicketDateFormat)
                                    Text(
                                        stringResource(R.string.my_ticket_number, ticket.code),
                                        style = MaterialTheme.typography.titleLarge,
                                    )
                                    Text(stringResource(R.string.my_ticket_purchase_date, date), style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        Money(
                                                ticket.price.amount.toLong(),
                                                ticket.price.currency.value,
                                            )
                                            .formatRubles()
                                    )
                                    Text(
                                        stringResource(R.string.my_ticket_open_qr),
                                        color = MaterialTheme.colorScheme.primary,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                        when {
                            state.loading -> item { ContentLoading() }
                            state.error ->
                                item {
                                    ContentError(
                                        R.string.my_tickets_error,
                                        onRetry = viewModel::loadMore,
                                    )
                                }
                            state.tickets.isEmpty() ->
                                item { ContentEmpty(R.string.my_tickets_empty) }
                            state.nextPage != null ->
                                item {
                                    OutlinedButton(onClick = viewModel::loadMore) {
                                        Text(stringResource(R.string.my_tickets_more))
                                    }
                                }
                        }
                    }
                }
            }
        }
    }
}
