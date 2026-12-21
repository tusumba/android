package com.example.tusumba.ui.complaints

import com.example.tusumba.ui.components.StatusBadge
import com.example.tusumba.ui.components.StatusTone

import com.example.tusumba.ui.components.NavigationButton

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tusumba.R
import com.example.tusumba.data.moderation.model.Complaint
import com.example.tusumba.data.moderation.model.ComplaintReason
import com.example.tusumba.data.moderation.model.ComplaintStatus
import com.example.tusumba.data.moderation.model.ComplaintTargetType
import com.example.tusumba.ui.catalog.CatalogTheme
import com.example.tusumba.ui.components.ContentEmpty
import com.example.tusumba.ui.components.ContentError
import com.example.tusumba.ui.components.ContentLoading
import com.example.tusumba.ui.components.ContentStateAction
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

@Composable
fun ComplaintsScreen(
    userId: String?,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onComplaint: (UUID) -> Unit,
    onSubmitted: (UUID) -> Unit,
    onMyComplaints: () -> Unit = {},
    onOpenTarget: (ComplaintTargetType, UUID) -> Unit = { _, _ -> },
    viewModel: ComplaintsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel, userId) {
        viewModel.onResume(userId)
        onPauseOrDispose { }
    }
    val visible = when {
        userId == null -> state.copy(userId = null, content = ComplaintsContent.SignInRequired)
        state.userId != userId -> state.copy(userId = userId, content = ComplaintsContent.Loading)
        else -> state
    }
    val submittedId = (visible.content as? ComplaintsContent.Form)?.submittedId
    LaunchedEffect(userId, submittedId) { submittedId?.let(onSubmitted) }
    key(userId) {
        ComplaintsScreenContent(visible, onBack, onSignIn, onComplaint, onMyComplaints,
            viewModel::selectReason, viewModel::editComment, viewModel::submit, viewModel::refresh,
            viewModel::loadMore, onOpenTarget)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ComplaintsScreenContent(
    state: ComplaintsState,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onComplaint: (UUID) -> Unit,
    onMyComplaints: () -> Unit,
    onReason: (ComplaintReason) -> Unit,
    onComment: (String) -> Unit,
    onSubmit: () -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenTarget: (ComplaintTargetType, UUID) -> Unit = { _, _ -> },
) {
    val content = if (state.userId == null) ComplaintsContent.SignInRequired else state.content
    val sending = (content as? ComplaintsContent.Form)?.sending == true
    BackHandler(enabled = sending) { }
    CatalogTheme {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(when (content) {
                        is ComplaintsContent.Form -> R.string.complaints_report
                        is ComplaintsContent.Detail -> R.string.complaints_detail_title
                        else -> R.string.complaints_title
                    })) },
                    navigationIcon = { NavigationButton(onBack, enabled = !sending) },
                    actions = {
                        if (content is ComplaintsContent.ListPage) {
                            TextButton(onClick = onRefresh, enabled = !content.loadingMore) { Text(stringResource(R.string.complaints_refresh)) }
                        }
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            },
        ) { padding ->
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).imePadding().testTag("complaints_content"),
                contentPadding = PaddingValues(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (content) {
                    ComplaintsContent.SignInRequired -> item {
                        ContentEmpty(R.string.complaints_sign_in, action = ContentStateAction(R.string.auth_sign_in, onSignIn))
                    }
                    ComplaintsContent.Loading -> item { ContentLoading() }
                    is ComplaintsContent.Failure -> item { ComplaintFailure(content.text, onRefresh) }
                    is ComplaintsContent.Form -> complaintForm(content, onReason, onComment, onSubmit, onBack, onMyComplaints)
                    is ComplaintsContent.ListPage -> {
                        if (content.items.isEmpty() && !content.loadingMore && content.pageError == null) {
                            item { ContentEmpty(R.string.complaints_empty) }
                        }
                        items(content.items, key = { it.id.toString() }) { complaint ->
                            ComplaintListCard(complaint, onComplaint)
                        }
                        if (content.pageError != null) item { ComplaintFailure(content.pageError, onLoadMore) }
                        if (content.loadingMore) item { ContentLoading() }
                        else if (content.nextPage != null && content.pageError == null) item {
                            OutlinedButton(onClick = onLoadMore, modifier = Modifier.fillMaxWidth().testTag("complaints_more")) {
                                Text(stringResource(R.string.complaints_more))
                            }
                        }
                    }
                    is ComplaintsContent.Detail -> {
                        complaintDetails(content.complaint, onOpenTarget)
                        item {
                            OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth()) {
                                Text(stringResource(R.string.complaints_refresh_status))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun LazyListScope.complaintForm(
    form: ComplaintsContent.Form,
    onReason: (ComplaintReason) -> Unit,
    onComment: (String) -> Unit,
    onSubmit: () -> Unit,
    onCancel: () -> Unit,
    onMyComplaints: () -> Unit,
) {
    val enabled = !form.sending && form.submittedId == null
    item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(form.targetType.label()), style = MaterialTheme.typography.titleLarge)
            form.targetTitle?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            Text(stringResource(R.string.complaints_reason), Modifier.semantics { heading() },
                style = MaterialTheme.typography.titleMedium)
        }
    }
    items(ComplaintReason.entries, key = { it.value }) { reason ->
        Row(
            modifier = Modifier.fillMaxWidth().testTag("complaint_reason_${reason.value}")
                .selectable(selected = form.reason == reason, enabled = enabled, role = Role.RadioButton,
                    onClick = { onReason(reason) }).padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            RadioButton(selected = form.reason == reason, onClick = null, enabled = enabled)
            Text(stringResource(reason.label()))
        }
    }
    item {
        val count = form.comment.codePointCount(0, form.comment.length)
        OutlinedTextField(
            value = form.comment, onValueChange = onComment, enabled = enabled,
            label = { Text(stringResource(R.string.complaints_comment)) },
            modifier = Modifier.fillMaxWidth().testTag("complaint_comment"),
            minLines = 4, maxLines = 8, isError = count > 1000,
            supportingText = { Text(stringResource(R.string.complaints_comment_count, count)) },
        )
    }
    form.error?.let { error -> item {
        Text(error, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = MaterialTheme.colorScheme.error)
    } }
    item {
        Button(onClick = onSubmit, enabled = enabled, modifier = Modifier.fillMaxWidth().testTag("complaint_submit")) {
            Text(stringResource(if (form.sending) R.string.complaints_sending else R.string.complaints_send))
        }
    }
    item {
        OutlinedButton(onClick = onCancel, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.complaints_cancel))
        }
    }
    if (form.error == "Жалоба уже отправлена.") item {
        OutlinedButton(onClick = onMyComplaints, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.complaints_title), style = MaterialTheme.typography.titleLarge)
        }
    }
}

@Composable
private fun ComplaintListCard(complaint: Complaint, onComplaint: (UUID) -> Unit) {
    OutlinedCard(onClick = { onComplaint(complaint.id) },
        modifier = Modifier.fillMaxWidth().testTag("complaint_${complaint.id}")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(complaint.targetType.label()), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(complaint.reason.label()))
            StatusBadge(stringResource(complaint.status.label()), complaintTone(complaint.status))
            Text(stringResource(R.string.complaints_sent_at, complaint.createdAt.displayDate()))
        }
    }
}

private fun LazyListScope.complaintDetails(complaint: Complaint, onOpenTarget: (ComplaintTargetType, UUID) -> Unit) {
    item { Text(stringResource(complaint.targetType.label()), style = MaterialTheme.typography.titleLarge) }
    item { StatusBadge(stringResource(complaint.status.label()), complaintTone(complaint.status), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    item { Text(stringResource(R.string.complaints_sent_at, complaint.createdAt.displayDate())) }
    item { ComplaintInformation(stringResource(R.string.complaints_reason), stringResource(complaint.reason.label())) }
    complaint.comment?.takeIf { it.isNotBlank() }?.let { comment -> item {
        ComplaintInformation(stringResource(R.string.complaints_your_comment), comment)
    } }
    if (complaint.status == ComplaintStatus.`true` || complaint.status == ComplaintStatus.`false`) item {
        ComplaintInformation(stringResource(R.string.complaints_result), stringResource(when (complaint.status) {
            ComplaintStatus.`true` -> R.string.complaints_result_true
            else -> R.string.complaints_result_false
        }))
    }
    complaint.moderatorComment?.takeIf { it.isNotBlank() }?.let { comment -> item {
        ComplaintInformation(stringResource(R.string.complaints_moderator_comment), comment)
    } }
    complaint.processedAt?.let { date -> item { Text(stringResource(R.string.complaints_processed_at, date.displayDate())) } }
    item {
        OutlinedButton(onClick = { onOpenTarget(complaint.targetType, complaint.targetId) }) {
            Text(stringResource(if (complaint.targetType == ComplaintTargetType.event) R.string.complaints_open_event else R.string.complaints_open_club))
        }
    }
}

@Composable
private fun ComplaintInformation(label: String, value: String) {
    Text(label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
    Text(value)
}

@Composable
private fun ComplaintFailure(text: String, onRetry: () -> Unit) {
    val resource = when (text) {
        stringResource(R.string.complaints_load_error) -> R.string.complaints_load_error
        stringResource(R.string.complaints_status_error) -> R.string.complaints_status_error
        else -> null
    }
    if (resource != null) ContentError(resource, onRetry)
    else Column(Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text)
        OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.content_retry)) }
    }
}

@StringRes
private fun ComplaintTargetType.label(): Int = when (this) {
    ComplaintTargetType.event -> R.string.complaints_on_event
    ComplaintTargetType.club -> R.string.complaints_on_club
}

@StringRes
internal fun ComplaintReason.label(): Int = when (this) {
    ComplaintReason.fraud -> R.string.complaints_reason_fraud
    ComplaintReason.misleading_info -> R.string.complaints_reason_misleading
    ComplaintReason.offensive -> R.string.complaints_reason_offensive
    ComplaintReason.prohibited_content -> R.string.complaints_reason_prohibited
    ComplaintReason.spam -> R.string.complaints_reason_spam
    ComplaintReason.other -> R.string.complaints_reason_other
}

@StringRes
internal fun ComplaintStatus.label(): Int = when (this) {
    ComplaintStatus.new -> R.string.complaints_status_new
    ComplaintStatus.extra_check -> R.string.complaints_status_extra
    ComplaintStatus.`true` -> R.string.complaints_status_true
    ComplaintStatus.`false` -> R.string.complaints_status_false
}

private val ComplaintsDateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm", Locale("ru"))
private val ComplaintsTimeZone = ZoneId.of("Asia/Novosibirsk")
private fun OffsetDateTime.displayDate(): String = atZoneSameInstant(ComplaintsTimeZone).format(ComplaintsDateFormat)

private fun complaintTone(status: ComplaintStatus): StatusTone = when (status) {
    ComplaintStatus.new, ComplaintStatus.extra_check -> StatusTone.Attention
    ComplaintStatus.`true` -> StatusTone.Positive
    ComplaintStatus.`false` -> StatusTone.Negative
}
