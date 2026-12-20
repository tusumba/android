package com.example.tusumba.ui.clubs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.R
import com.example.tusumba.data.catalog.formatRubles
import com.example.tusumba.data.events.model.Money
import com.example.tusumba.ui.catalog.CatalogTheme
import com.example.tusumba.ui.components.ContentEmpty
import com.example.tusumba.ui.components.ContentError
import com.example.tusumba.ui.components.ContentLoading
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.example.tusumba.data.catalog.Money as CatalogMoney

private val StatsDateFormat = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru"))

@Composable
fun ClubStatsScreen(
    userId: String?,
    onBackClick: () -> Unit,
    viewModel: ClubStatsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(userId) {
        viewModel.refresh(userId)
        onPauseOrDispose { }
    }
    val content = when {
        userId == null -> ClubStatsContent.Forbidden
        state.userId != userId -> ClubStatsContent.Loading
        else -> state.content
    }
    ClubStatsScreenContent(content, onBackClick, onRetry = { viewModel.refresh(userId) })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ClubStatsScreenContent(
    content: ClubStatsContent,
    onBackClick: () -> Unit,
    onRetry: () -> Unit,
) {
    CatalogTheme {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(R.string.club_stats_title)) },
                    navigationIcon = {
                        TextButton(onClick = onBackClick) { Text(stringResource(R.string.clubs_back)) }
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            },
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).testTag("club_stats"),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (content) {
                    ClubStatsContent.Loading -> item { ContentLoading() }
                    ClubStatsContent.Forbidden -> item { ContentEmpty(R.string.club_stats_forbidden) }
                    ClubStatsContent.Unavailable -> item { ContentError(R.string.club_stats_unavailable, onRetry) }
                    ClubStatsContent.Error -> item { ContentError(R.string.club_stats_error, onRetry) }
                    is ClubStatsContent.Loaded -> {
                        val stats = content.stats
                        if (stats.partial) {
                            item(key = "partial") {
                                Text(
                                    text = stringResource(R.string.club_stats_partial),
                                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        if (stats.eventsTotal == 0 && stats.events.isEmpty()) {
                            item(key = "empty") { ContentEmpty(R.string.club_stats_empty) }
                        } else {
                            item(key = "summary") {
                                StatsCard(stringResource(R.string.club_stats_summary), Modifier.testTag("club_stats_summary")) {
                                    Text(stringResource(R.string.club_stats_events_count, stats.eventsTotal))
                                    StatsMetrics(stats.participantsTotal, stats.ticketsSoldTotal, stats.revenueTotal)
                                }
                            }
                            items(stats.events, key = { it.eventId.toString() }) { event ->
                                StatsCard(event.title, Modifier.testTag("club_stats_event_${event.eventId}")) {
                                    Text(event.date.format(StatsDateFormat))
                                    StatsMetrics(
                                        participants = event.participants,
                                        ticketsSold = event.ticketsSold.takeUnless { event.isFree },
                                        revenue = event.revenue.takeUnless { event.isFree },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatsCard(title: String, modifier: Modifier = Modifier, metrics: @Composable () -> Unit) {
    Card(modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                modifier = Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
            )
            metrics()
        }
    }
}

@Composable
private fun StatsMetrics(participants: Int?, ticketsSold: Int?, revenue: Money?) {
    if (participants != null) {
        Text(stringResource(R.string.club_stats_participants, participants))
    }
    if (ticketsSold != null) {
        Text(stringResource(R.string.club_stats_tickets_sold, ticketsSold))
    }
    if (revenue != null) {
        val amount = CatalogMoney(revenue.amount.toLong(), revenue.currency.value).formatRubles()
        Text(stringResource(R.string.club_stats_revenue, amount))
    }
}
