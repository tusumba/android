package com.example.tusumba.ui.catalog

import com.example.tusumba.ui.components.ContentCover
import com.example.tusumba.ui.components.StatusBadge
import com.example.tusumba.ui.components.StatusTone

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.tusumba.R
import com.example.tusumba.data.catalog.CatalogEvent
import com.example.tusumba.data.catalog.CatalogFilters
import com.example.tusumba.data.catalog.EventStatus
import com.example.tusumba.data.catalog.formatRubles
import com.example.tusumba.ui.components.ContentEmpty
import com.example.tusumba.ui.components.ContentError
import com.example.tusumba.ui.components.ContentLoading
import com.example.tusumba.ui.components.ContentStateAction
import com.example.tusumba.ui.components.ContentStateIllustration
import com.example.tusumba.ui.screens.CatalogScreenContent
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun CatalogHeader(onProfileClick: () -> Unit, isAuthenticated: Boolean) {
    Surface {
        Column {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.catalog_brand),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                if (!isAuthenticated) {
                    OutlinedButton(onProfileClick, shape = RoundedCornerShape(12.dp)) {
                        Text(stringResource(R.string.catalog_sign_in), fontSize = 16.sp)
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

internal enum class CatalogTab { Events, Clubs, Friends, Profile }

@Composable
internal fun CatalogNavigation(
    onProfileClick: () -> Unit,
    onClubsClick: (() -> Unit)? = null,
    onEventsClick: () -> Unit = {},
    clubsSelected: Boolean = false,
    onFriendsClick: (() -> Unit)? = null,
    selectedTab: CatalogTab = if (clubsSelected) CatalogTab.Clubs else CatalogTab.Events,
) {
    Column {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        NavigationBar(
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets(0, 0, 0, 0),
        ) {
            NavigationBarItem(
                selected = selectedTab == CatalogTab.Events,
                onClick = onEventsClick,
                icon = { Icon(Icons.Outlined.DateRange, null) },
                label = { Text(stringResource(R.string.catalog_nav_events)) },
            )
            NavigationBarItem(
                selected = selectedTab == CatalogTab.Clubs,
                onClick = { onClubsClick?.invoke() },
                enabled = onClubsClick != null,
                icon = { Icon(Icons.Outlined.Menu, null) },
                label = { Text(stringResource(R.string.catalog_nav_clubs)) },
            )
            NavigationBarItem(
                selected = selectedTab == CatalogTab.Friends,
                onClick = { onFriendsClick?.invoke() },
                enabled = onFriendsClick != null,
                icon = { Icon(Icons.Outlined.FavoriteBorder, null) },
                label = { Text(stringResource(R.string.catalog_nav_friends)) },
            )
            NavigationBarItem(
                selected = selectedTab == CatalogTab.Profile,
                onClick = onProfileClick,
                icon = { Icon(Icons.Outlined.Person, null) },
                label = { Text(stringResource(R.string.catalog_nav_profile)) },
            )
        }
    }
}

@Composable
internal fun CatalogBody(
    state: CatalogUiState,
    onFiltersChange: (CatalogFilters) -> Unit,
    onResetFilters: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    onEventClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val content = state.content
    val searching = state.filters.query.isNotBlank()
    LazyColumn(
        modifier.fillMaxSize().testTag("catalog_list"),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "filters") {
            CatalogFiltersPanel(state.filters, onFiltersChange, onResetFilters)
        }
        if (content is CatalogContent.Events || content == CatalogContent.Empty) {
            item(key = "count") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(
                            if (searching) R.string.catalog_search_results
                            else R.string.catalog_upcoming
                        ),
                        Modifier.weight(1f).semantics { heading() },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        stringResource(
                            R.string.catalog_count,
                            (content as? CatalogContent.Events)?.total ?: 0,
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 16.sp,
                    )
                }
            }
        }
        when (content) {
            CatalogContent.Loading -> item(key = "loading") { CatalogLoading() }
            CatalogContent.Error ->
                item(key = "error") {
                    ContentError(
                        message = R.string.catalog_error_description,
                        onRetry = onRetry,
                        modifier = Modifier.testTag("catalog_error"),
                        illustration =
                            ContentStateIllustration(
                                when {
                                    searching -> R.string.catalog_search_error
                                    state.filters.isActive -> R.string.catalog_filter_error
                                    else -> R.string.catalog_error_title
                                },
                                Icons.Outlined.Info,
                            ),
                    )
                }
            CatalogContent.Empty ->
                item(key = "empty") {
                    ContentEmpty(
                        message =
                            if (searching) R.string.catalog_search_empty_hint
                            else R.string.catalog_empty_description,
                        modifier = Modifier.testTag("catalog_empty"),
                        action =
                            if (searching)
                                ContentStateAction(R.string.catalog_clear_search) {
                                    onFiltersChange(state.filters.copy(query = ""))
                                }
                            else ContentStateAction(R.string.catalog_reset, onResetFilters),
                        illustration =
                            ContentStateIllustration(
                                when {
                                    searching -> R.string.catalog_search_empty
                                    state.filters.isActive -> R.string.catalog_filtered_empty
                                    else -> R.string.catalog_empty_title
                                },
                                Icons.Outlined.Search,
                            ),
                    )
                }
            is CatalogContent.InvalidFilters ->
                item(key = "validation") {
                    val message =
                        when (content.error) {
                            com.example.tusumba.data.catalog.CatalogFilterError.DATE_RANGE ->
                                R.string.catalog_invalid_dates
                            com.example.tusumba.data.catalog.CatalogFilterError.QUERY_LENGTH ->
                                R.string.catalog_query_length
                            com.example.tusumba.data.catalog.CatalogFilterError.PLACE_LENGTH ->
                                R.string.catalog_place_length
                        }
                    Text(
                        stringResource(message),
                        Modifier.testTag("catalog_validation_error").semantics {
                            liveRegion = LiveRegionMode.Polite
                        },
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            is CatalogContent.Events -> {
                items(content.events, key = { it.id }) { event ->
                    CatalogEventCard(event, onEventClick)
                }
                if (content.hasMore) {
                    item(key = "pagination") {
                        Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (content.loadMoreError) {
                                Text(
                                    stringResource(R.string.catalog_page_error),
                                    color = MaterialTheme.colorScheme.error,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            OutlinedButton(
                                onClick = onLoadMore,
                                enabled = !content.isLoadingMore,
                                modifier = Modifier.testTag("catalog_load_more"),
                            ) {
                                if (content.isLoadingMore) {
                                    CircularProgressIndicator(
                                        Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(
                                    stringResource(
                                        if (content.isLoadingMore) R.string.catalog_loading
                                        else if (content.loadMoreError) R.string.content_retry
                                        else R.string.catalog_load_more
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CatalogEventCard(event: CatalogEvent, onEventClick: (String) -> Unit) {
    val formatter = remember { DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru")) }
    OutlinedCard(
        onClick = { onEventClick(event.id) },
        modifier = Modifier.fillMaxWidth().testTag("event_${event.id}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        ContentCover(
            photoUrl = event.photoUrl,
            version = event.id,
            preview = null,
            icon = Icons.Outlined.DateRange,
            defaultDescription = R.string.catalog_cover,
            photoDescription = R.string.catalog_cover,
            tagPrefix = "catalog_event_${event.id}",
        )
        Column(Modifier.padding(start = 15.dp, end = 15.dp, top = 16.dp, bottom = 17.dp)) {
            StatusBadge(
                stringResource(event.status.labelResource()),
                when (event.status) {
                    EventStatus.CONFIRMED, EventStatus.HELD -> StatusTone.Positive
                    EventStatus.NOT_HELD -> StatusTone.Negative
                    EventStatus.NOT_CONFIRMED -> StatusTone.Attention
                },
            )
            Spacer(Modifier.height(7.dp))
            Text(
                event.title,
                Modifier.heightIn(min = 40.dp),
                style = MaterialTheme.typography.titleLarge,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            EventMetadata(Icons.Outlined.DateRange, event.date.format(formatter))
            EventMetadata(Icons.Outlined.Place, event.placeAddress)
            Spacer(Modifier.height(13.dp))
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (event.isFree || event.price == null) stringResource(R.string.catalog_free)
                    else stringResource(R.string.catalog_price, event.price.formatRubles()),
                    Modifier.weight(1f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                )
                OutlinedButton({ onEventClick(event.id) }, shape = RoundedCornerShape(11.dp)) {
                    Text(stringResource(R.string.catalog_details), fontSize = 16.sp)
                }
            }
        }
    }
}

@Composable
private fun EventCover() {
    val colors = MaterialTheme.colorScheme
    val label = stringResource(R.string.catalog_cover)
    Box(
        Modifier.fillMaxWidth()
            .height(145.dp)
            .background(
                Brush.linearGradient(
                    listOf(
                        colors.surfaceVariant.copy(alpha = 0.35f),
                        colors.surfaceVariant.copy(alpha = 0.65f),
                    )
                )
            )
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(32.dp)) {
            drawRect(
                colors.outline,
                Offset(2f, 2f),
                Size(size.width - 4f, size.height - 4f),
                style = Stroke(2f),
            )
            drawPath(
                Path().apply {
                    moveTo(3f, size.height * 0.75f)
                    lineTo(size.width * 0.4f, size.height * 0.4f)
                    lineTo(size.width * 0.65f, size.height * 0.65f)
                    lineTo(size.width * 0.8f, size.height * 0.5f)
                    lineTo(size.width - 3f, size.height * 0.75f)
                },
                colors.outline,
                style = Stroke(2f),
            )
        }
        Surface(
            Modifier.align(Alignment.TopStart).padding(12.dp),
            shape = RoundedCornerShape(8.dp),
        ) {
            Text(
                stringResource(R.string.catalog_event_tag),
                Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun EventMetadata(icon: ImageVector, text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 14.sp,
            lineHeight = 21.sp,
        )
    }
}

@Composable
private fun CatalogLoading(modifier: Modifier = Modifier) {
    ContentLoading(
        modifier = modifier.testTag("catalog_loading"),
        label = R.string.catalog_loading,
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(3) {
                OutlinedCard(shape = RoundedCornerShape(16.dp)) {
                    Column(
                        Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Skeleton(Modifier.fillMaxWidth().height(126.dp))
                        Skeleton(Modifier.fillMaxWidth(0.8f).height(15.dp))
                        Skeleton(Modifier.fillMaxWidth(0.55f).height(13.dp))
                        Skeleton(Modifier.fillMaxWidth(0.95f).height(32.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun Skeleton(modifier: Modifier) =
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
    )

internal fun EventStatus.labelResource() =
    when (this) {
        EventStatus.NOT_CONFIRMED -> R.string.catalog_status_not_confirmed
        EventStatus.CONFIRMED -> R.string.catalog_status_confirmed
        EventStatus.HELD -> R.string.catalog_status_held
        EventStatus.NOT_HELD -> R.string.catalog_status_not_held
    }

@Preview(name = "Загрузка", widthDp = 390, heightDp = 844, showBackground = true)
@Composable
private fun LoadingPreview() = StatePreview(CatalogContent.Loading)

@Preview(name = "Пустой список", widthDp = 390, heightDp = 844, showBackground = true)
@Composable
private fun EmptyPreview() = StatePreview(CatalogContent.Empty)

@Preview(name = "Ошибка", widthDp = 390, heightDp = 844, showBackground = true)
@Composable
private fun ErrorPreview() = StatePreview(CatalogContent.Error)

@Composable
private fun StatePreview(content: CatalogContent) {
    CatalogScreenContent(CatalogUiState(content = content), {}, {}, {}, {}, {}, {})
}
