package com.example.tusumba.ui.sales

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.example.tusumba.data.catalog.Money
import com.example.tusumba.data.catalog.formatRubles
import com.example.tusumba.ui.catalog.CatalogTheme
import com.example.tusumba.ui.components.ContentEmpty
import com.example.tusumba.ui.components.ContentError
import com.example.tusumba.ui.components.ContentLoading
import com.example.tusumba.ui.components.ContentStateAction

@Composable
internal fun EventSalesScreen(
    userId: String?,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    viewModel: EventSalesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel, userId) {
        viewModel.refresh(userId)
        onPauseOrDispose { viewModel.refresh(null) }
    }
    val content = when {
        userId == null -> EventSalesContent.SignInRequired
        state.userId != userId -> EventSalesContent.Loading
        else -> state.content
    }
    EventSalesScreenContent(content, onBack, onSignIn, onRetry = { viewModel.refresh(userId) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EventSalesScreenContent(
    content: EventSalesContent,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onRetry: () -> Unit,
) {
    CatalogTheme {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.event_sales_title)) },
                    navigationIcon = {
                        TextButton(onClick = onBack) { Text(stringResource(R.string.auth_back)) }
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            },
        ) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (content) {
                    EventSalesContent.Loading -> ContentLoading()
                    EventSalesContent.SignInRequired -> ContentEmpty(
                        R.string.event_sales_sign_in,
                        action = ContentStateAction(R.string.auth_sign_in, onSignIn),
                    )
                    EventSalesContent.Forbidden -> ContentEmpty(R.string.event_sales_forbidden)
                    EventSalesContent.TemporarilyUnavailable -> ContentError(R.string.event_sales_unavailable, onRetry)
                    EventSalesContent.Error -> ContentError(R.string.event_sales_error, onRetry)
                    is EventSalesContent.Loaded -> {
                        val statistics = content.statistics
                        val amount = Money(statistics.revenue.amount.toLong()).formatRubles()
                        Text(
                            stringResource(R.string.event_sales_tickets_sold, statistics.ticketsSold),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text(
                            stringResource(R.string.event_sales_revenue, amount),
                            style = MaterialTheme.typography.titleLarge,
                        )
                        if (statistics.ticketsSold == 0) {
                            Text(stringResource(R.string.event_sales_empty))
                        }
                    }
                }
            }
        }
    }
}
