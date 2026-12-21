package com.example.tusumba.ui.moderation

import com.example.tusumba.ui.components.StatusBadge
import com.example.tusumba.ui.components.StatusTone

import com.example.tusumba.ui.components.NavigationButton

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.data.moderation.model.*
import com.example.tusumba.ui.applications.ApplicationDetails
import com.example.tusumba.ui.applications.title
import com.example.tusumba.ui.applications.label
import com.example.tusumba.ui.complaints.label
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModerationScreen(
    onBack: () -> Unit,
    onObject: (String, Boolean) -> Unit,
    viewModel: ModerationViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var complaints by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    LaunchedEffect(state.decisionMessage) {
        if (state.decisionMessage != null) listState.animateScrollToItem(0)
    }
    fun back() {
        if (selected != null) {
            selected = null
            viewModel.queue(complaints)
        } else onBack()
    }
    BackHandler(enabled = selected != null) { back() }
    LaunchedEffect(Unit) {
        val id = selected?.let { runCatching { UUID.fromString(it) }.getOrNull() }
        if (id == null) viewModel.queue(complaints) else viewModel.detail(id, complaints)
    }
    Scaffold(contentWindowInsets = WindowInsets(0, 0, 0, 0), topBar = {
        TopAppBar(title = { Text(if (selected == null) "Модерация" else if (complaints) "Жалоба" else "Заявка") },
            navigationIcon = { NavigationButton({ back() }) },
            windowInsets = WindowInsets(0, 0, 0, 0))
    }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).imePadding(), state = listState,
            contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (selected == null) item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !complaints, onClick = {
                        if (complaints) { complaints = false; viewModel.queue(false) }
                    }, label = { Text("Заявки") })
                    FilterChip(selected = complaints, onClick = {
                        if (!complaints) { complaints = true; viewModel.queue(true) }
                    }, label = { Text("Жалобы") })
                }
            }
            if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.error?.let { error -> item {
                Text(error, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = {
                    val id = selected?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    if (id == null) viewModel.queue(complaints) else viewModel.detail(id, complaints)
                }) { Text("Обновить") }
            } }
            if (selected == null) {
                if (!state.loading && state.error == null &&
                    (if (complaints) state.reports.isEmpty() else state.applications.isEmpty())) {
                    item { Text("Очередь пуста.") }
                }
                if (complaints) items(state.reports, key = { it.id }) { report ->
                    QueueCard(if (report.targetType == ComplaintTargetType.event) "Жалоба на мероприятие" else "Жалоба на секцию",
                        "${stringResource(report.reason.label())} · ${report.createdAt.toLocalDate()}") {
                        selected = report.id.toString()
                        viewModel.detail(report.id, true)
                    }
                } else items(state.applications, key = { it.id }) { app ->
                    QueueCard(app.title(), "${if (app.type == ApplicationType.event) "Мероприятие" else "Страница секции"} · ${app.createdAt.toLocalDate()}") {
                        selected = app.id.toString()
                        viewModel.detail(app.id, false)
                    }
                }
                if (state.nextPage != null) item {
                    OutlinedButton(onClick = { viewModel.queue(complaints, true) }, enabled = !state.loading) { Text("Показать ещё") }
                }
                item { TextButton(onClick = { viewModel.queue(complaints) }, enabled = !state.loading) { Text("Обновить очередь") } }
            } else if (complaints) {
                state.decisionMessage?.let { message -> item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                            color = MaterialTheme.colorScheme.primary)
                        Button(onClick = { back() }) { Text("К очереди жалоб") }
                    }
                } }
                state.report?.let { report ->
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(report.targetSnapshot?.title ?: "Объект ${report.targetId}", style = MaterialTheme.typography.headlineSmall)
                            StatusBadge(stringResource(report.status.label()), when (report.status) {
                                ComplaintStatus.`true` -> StatusTone.Positive
                                ComplaintStatus.`false` -> StatusTone.Negative
                                else -> StatusTone.Attention
                            })
                            Text("Причина: ${stringResource(report.reason.label())}")
                            Text("Подана: ${report.createdAt.toLocalDate()}")
                            Text("Автор: ${report.authorUserId}")
                            report.comment?.let { Text("Комментарий автора: $it") }
                            report.targetSnapshot?.let { snapshot ->
                                snapshot.description?.let { Text(it) }
                                snapshot.meetingPlace?.let { Text("Место встреч: $it") }
                                snapshot.schedule?.let { Text("Расписание: $it") }
                                snapshot.contacts?.forEach { (key, value) -> Text("$key: $value") }
                            } ?: Text("Текст объекта на момент подачи недоступен.")
                            OutlinedButton(onClick = { onObject(report.targetId.toString(), report.targetType == ComplaintTargetType.event) }) {
                                Text("Открыть объект")
                            }
                            report.moderatorComment?.let { Text("Комментарий модератора: $it") }
                        }
                    }
                    if (report.status == ComplaintStatus.new || report.status == ComplaintStatus.extra_check) item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CommentField(state.comment, state.loading, viewModel::comment)
                            Button(onClick = { viewModel.decide("confirm") }, enabled = !state.loading) { Text("Подтвердить жалобу") }
                            OutlinedButton(onClick = { viewModel.decide("reject") }, enabled = !state.loading) { Text("Жалоба не подтвердилась") }
                            if (report.status == ComplaintStatus.new) OutlinedButton(
                                onClick = { viewModel.decide("extra_check") }, enabled = !state.loading
                            ) { Text("На дополнительную проверку") }
                        }
                    }
                }
            } else {
                state.application?.let { app ->
                    item { ApplicationDetails(app, onObject, moderator = true) }
                    if (app.status == ApplicationStatus.on_review) item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            CommentField(state.comment, state.loading, viewModel::comment)
                            Button(onClick = { viewModel.decide("approve") }, enabled = !state.loading) { Text("Одобрить") }
                            OutlinedButton(onClick = { viewModel.decide("reject") }, enabled = !state.loading) { Text("Отклонить") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueCard(title: String, subtitle: String, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(subtitle)
        }
    }
}

@Composable
private fun CommentField(value: String, busy: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, enabled = !busy,
        modifier = Modifier.fillMaxWidth(), label = { Text("Комментарий модератора") }, minLines = 3)
}
