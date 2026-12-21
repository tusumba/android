package com.example.tusumba.ui.applications

import com.example.tusumba.ui.components.StatusBadge
import com.example.tusumba.ui.components.StatusTone

import com.example.tusumba.ui.components.NavigationButton

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.data.moderation.model.*
import com.example.tusumba.data.applications.OrganizerClub
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApplicationsScreen(
    userId: String?,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onCreate: () -> Unit = {},
    onApplication: (String) -> Unit = {},
    onObject: (String, Boolean) -> Unit = { _, _ -> },
    mode: String = "list",
    applicationId: String? = null,
    viewModel: ApplicationsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(userId, mode, applicationId) {
        viewModel.account(userId)
        if (mode == "list") viewModel.list()
        if (mode == "detail" && applicationId != null) viewModel.detail(applicationId)
        if (mode == "form") viewModel.loadOrganizerClubs()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.submittedId) {
        state.submittedId?.let(onApplication)
    }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = { TopAppBar(
            title = { Text(when (mode) { "form" -> "Новая заявка"; "detail" -> "Моя заявка"; else -> "Мои заявки" }) },
            navigationIcon = { NavigationButton(onBack) },
            windowInsets = WindowInsets(0, 0, 0, 0),
        ) },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).imePadding(),
            contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (userId == null || state.signInRequired) {
                item { Text("Войдите, чтобы подавать заявки и следить за их рассмотрением.") }
                item { Button(onClick = onSignIn) { Text("Войти") } }
            } else if (state.userId == userId) {
                if (state.loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                state.error?.let { error ->
                    item {
                        Text(error, color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        if (mode != "form") TextButton(onClick = {
                            if (mode == "list") viewModel.list()
                            else applicationId?.let(viewModel::detail)
                        }, enabled = !state.loading) { Text("Повторить") }
                    }
                }
                when (mode) {
                    "form" -> item {
                        ApplicationFormContent(state.form, state.fields, state.loading || state.submittedId != null,
                            viewModel::edit, viewModel::submit,
                            state.clubs, state.clubsLoading, state.clubsLoaded, state.clubsError, viewModel::loadOrganizerClubs)
                    }
                    "detail" -> state.detail?.let { application ->
                        item { ApplicationDetails(application, onObject) }
                        item { OutlinedButton(onClick = { applicationId?.let(viewModel::detail) }, enabled = !state.loading) { Text("Обновить статус") } }
                    }
                    else -> {
                        item {
                            Button(onClick = onCreate) { Text("Подать заявку") }
                            OutlinedButton(onClick = { viewModel.list() }, enabled = !state.loading) { Text("Обновить") }
                        }
                        if (!state.loading && state.error == null && state.items.isEmpty()) item { Text("У вас пока нет заявок.") }
                        items(state.items, key = { it.id.toString() }) { application ->
                            OutlinedCard(onClick = { onApplication(application.id.toString()) }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(application.title(), style = MaterialTheme.typography.titleMedium)
                                    Text(if (application.type == ApplicationType.event) "Мероприятие" else "Страница секции")
                                    if (application.clubId != null) Text("От имени секции")
                                    StatusBadge(application.status.label(), when (application.status) { ApplicationStatus.approved -> StatusTone.Positive; ApplicationStatus.rejected -> StatusTone.Negative; else -> StatusTone.Attention })
                                    Text("Подана: ${application.createdAt.toLocalDate()}")
                                }
                            }
                        }
                        if (state.nextPage != null) item {
                            OutlinedButton(onClick = { viewModel.list(true) }, enabled = !state.loading) { Text("Показать ещё") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ApplicationFormContent(
    form: ApplicationForm,
    errors: Map<String, String>,
    busy: Boolean,
    onChange: (ApplicationForm) -> Unit,
    onSubmit: () -> Unit,
    clubs: List<OrganizerClub> = emptyList(),
    clubsLoading: Boolean = false,
    clubsLoaded: Boolean = false,
    clubsError: String? = null,
    onReloadClubs: () -> Unit = {},
) {
    val event = form.type == ApplicationType.event
    val prefix = if (event) "event" else "club_page"
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ApplicationSection("Тип заявки") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = event, onClick = { onChange(form.copy(type = ApplicationType.event)) },
                enabled = !busy, label = { Text("Мероприятие") })
            FilterChip(selected = !event, onClick = { onChange(form.copy(type = ApplicationType.club_page)) },
                enabled = !busy, label = { Text("Страница секции") })
        }
        Text("Поля со звёздочкой обязательны. После отправки заявка поступит модератору.")
        }
        ApplicationSection("Основная информация") {
        ApplicationField("Название *", form.title, errors["$prefix.${if (event) "title" else "name"}"], busy) { onChange(form.copy(title = it)) }
        ApplicationField("Описание *", form.description, errors["$prefix.description"], busy, multiline = true) { onChange(form.copy(description = it)) }
        }
        ApplicationSection(if (event) "Детали мероприятия" else "Контакты и расписание") {
        if (event) {
            OrganizerClubSelector(form.clubId, clubs, clubsLoading, clubsLoaded, clubsError, errors["club_id"], busy,
                onReloadClubs, { onChange(form.copy(clubId = it)) })
            ApplicationDateField(form.date, errors["event.date"], busy) { onChange(form.copy(date = it)) }
            ApplicationField("Место проведения *", form.place, errors["event.place_address"], busy) { onChange(form.copy(place = it)) }
            Row {
                Checkbox(checked = form.free, onCheckedChange = { onChange(form.copy(free = it)) }, enabled = !busy)
                Text("Бесплатное мероприятие", Modifier.padding(top = 12.dp))
            }
            if (!form.free) ApplicationField("Цена, ₽ *", form.price, errors["event.price"] ?: errors["event.price.amount"], busy,
                keyboard = KeyboardType.Decimal) { onChange(form.copy(price = it)) }
        } else {
            ApplicationField("Место встреч", form.place, errors["club_page.meeting_place"], busy) { onChange(form.copy(place = it)) }
            ApplicationField("Расписание", form.schedule, errors["club_page.schedule"], busy) { onChange(form.copy(schedule = it)) }
            ApplicationField("Telegram", form.telegram, errors["club_page.contacts.telegram"], busy) { onChange(form.copy(telegram = it)) }
            ApplicationField("Email", form.email, errors["club_page.contacts.email"], busy, keyboard = KeyboardType.Email) { onChange(form.copy(email = it)) }
        }
        }
        val visibleFields = setOf("club_id", "$prefix.${if (event) "title" else "name"}", "$prefix.description",
            "event.date", "event.place_address", "event.price", "event.price.amount", "club_page.meeting_place",
            "club_page.schedule", "club_page.contacts.telegram", "club_page.contacts.email")
        errors.filterKeys { it !in visibleFields }.values.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        val canSubmit = !event || form.clubId == null || (clubsLoaded && !clubsLoading && clubs.any { it.id == form.clubId })
        Button(onClick = onSubmit, enabled = !busy && canSubmit, modifier = Modifier.fillMaxWidth()) {
            Text(if (busy) "Отправка…" else "Отправить на проверку")
        }
    }
}

@Composable
private fun ApplicationSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApplicationDateField(value: String, error: String?, busy: Boolean, onChange: (String) -> Unit) {
    var showCalendar by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { showCalendar = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Text(if (value.isBlank()) "Выбрать дату *" else "Дата: $value")
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (showCalendar) {
        val initial = remember(value) { runCatching { LocalDate.parse(value) }.getOrNull()?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli() }
        val picker = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { showCalendar = false },
            confirmButton = {
                TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                    picker.selectedDateMillis?.let {
                        onChange(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString())
                    }
                    showCalendar = false
                }) { Text("Выбрать") }
            },
            dismissButton = { TextButton(onClick = { showCalendar = false }) { Text("Отмена") } },
        ) { DatePicker(state = picker) }
    }
}

@Composable
internal fun OrganizerClubSelector(
    selectedId: java.util.UUID?,
    clubs: List<OrganizerClub>,
    loading: Boolean,
    loaded: Boolean,
    loadError: String?,
    fieldError: String?,
    busy: Boolean,
    onReload: () -> Unit,
    onSelect: (java.util.UUID?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    LaunchedEffect(busy, loading) { if (busy || loading) expanded = false }
    Text("Организатор", style = MaterialTheme.typography.titleMedium)
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = !busy && !loading, modifier = Modifier.fillMaxWidth()) {
            Text(if (selectedId == null) "Вы (личная заявка)" else clubs.find { it.id == selectedId }?.name ?: "Выбранная секция недоступна")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(text = { Text("Вы (личная заявка)") },
                onClick = { expanded = false; onSelect(null) })
            if (loaded) clubs.forEach { club ->
                DropdownMenuItem(text = { Text(club.name) },
                    onClick = { expanded = false; onSelect(club.id) })
            }
        }
    }
    if (loading) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text("Загрузка доступных секций…")
    } else {
        if (loadError != null) Text(loadError, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        else if (loaded && clubs.isEmpty()) Text("У вас пока нет секций, от имени которых можно подать заявку.")
        else Text("Можно выбрать только секцию, которой вы управляете.")
        TextButton(onClick = onReload, enabled = !busy) {
            Text(if (loadError != null) "Повторить загрузку секций" else "Обновить секции")
        }
    }
    fieldError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun ApplicationField(label: String, value: String, error: String?, busy: Boolean,
    multiline: Boolean = false, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(value = value, onValueChange = onChange, label = { Text(label) },
        modifier = Modifier.fillMaxWidth(), enabled = !busy, singleLine = !multiline,
        minLines = if (multiline) 4 else 1, isError = error != null,
        supportingText = error?.let { { Text(it) } }, keyboardOptions = KeyboardOptions(keyboardType = keyboard))
}

internal fun Application.title(): String = event?.title ?: clubPage?.name ?: "Заявка"
internal fun ApplicationStatus.label(): String = when (this) {
    ApplicationStatus.on_review -> "На проверке"
    ApplicationStatus.approved -> "Одобрена"
    ApplicationStatus.rejected -> "Отклонена"
}

@Composable
internal fun ApplicationDetails(application: Application, onObject: (String, Boolean) -> Unit, moderator: Boolean = false) {
    ApplicationSection(application.title()) {
        if (moderator) Text("Автор: ${application.authorUserId}")
        StatusBadge(application.status.label(), when (application.status) { ApplicationStatus.approved -> StatusTone.Positive; ApplicationStatus.rejected -> StatusTone.Negative; else -> StatusTone.Attention })
        Text("Подана: ${application.createdAt.toLocalDate()}")
        if (application.type == ApplicationType.event) {
            application.clubId?.let { clubId ->
                Text("Организатор: секция")
                OutlinedButton(onClick = { onObject(clubId.toString(), false) }) { Text("Секция-организатор") }
            } ?: Text(if (moderator) "Организатор: автор заявки" else "Организатор: вы")
        }
        application.processedAt?.let { Text("Рассмотрена: ${it.toLocalDate()}") }
        if (application.status == ApplicationStatus.rejected) Text("Заявка отклонена. Ознакомьтесь с комментарием модератора.")
        application.moderatorComment?.takeIf { it.isNotBlank() }?.let {
            Text("Комментарий модератора", style = MaterialTheme.typography.titleMedium)
            Text(it)
        }
        application.event?.let {
            Text(it.description)
            Text("Дата: ${it.date}")
            Text("Место: ${it.placeAddress}")
            Text(if (it.isFree) "Бесплатно" else "Цена: ${it.price?.amount?.toBigDecimal()?.movePointLeft(2)?.toPlainString() ?: "—"} ₽")
        }
        application.clubPage?.let {
            Text(it.description)
            it.meetingPlace?.let { place -> Text("Место встреч: $place") }
            it.schedule?.let { schedule -> Text("Расписание: $schedule") }
            it.contacts.orEmpty().forEach { (channel, address) -> Text("$channel: $address") }
        }
        if (application.status == ApplicationStatus.approved) application.resultObjectId?.let { id ->
            Button(onClick = { onObject(id.toString(), application.type == ApplicationType.event) }) {
                Text(if (application.type == ApplicationType.event) "Открыть мероприятие" else "Открыть секцию")
            }
        }
    }
}
