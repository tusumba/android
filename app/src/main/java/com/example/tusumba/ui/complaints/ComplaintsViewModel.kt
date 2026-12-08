package com.example.tusumba.ui.complaints

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.data.complaints.ComplaintApiException
import com.example.tusumba.data.complaints.ComplaintsRepository
import com.example.tusumba.data.moderation.model.Complaint
import com.example.tusumba.data.moderation.model.ComplaintCreate
import com.example.tusumba.data.moderation.model.ComplaintReason
import com.example.tusumba.data.moderation.model.ComplaintTargetType
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class ComplaintsState(
    val userId: String? = null,
    val content: ComplaintsContent = ComplaintsContent.SignInRequired,
)

internal sealed interface ComplaintsContent {
    data object SignInRequired : ComplaintsContent
    data object Loading : ComplaintsContent
    data class Failure(val text: String) : ComplaintsContent
    data class Form(
        val targetType: ComplaintTargetType,
        val reason: ComplaintReason? = null,
        val comment: String = "",
        val sending: Boolean = false,
        val error: String? = null,
        val submittedId: UUID? = null,
        val targetTitle: String? = null,
    ) : ComplaintsContent
    data class ListPage(
        val items: List<Complaint>,
        val nextPage: Int?,
        val loadingMore: Boolean = false,
        val pageError: String? = null,
    ) : ComplaintsContent
    data class Detail(val complaint: Complaint) : ComplaintsContent
}

@HiltViewModel
class ComplaintsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repository: ComplaintsRepository,
) : ViewModel() {
    private val detailArgument = savedState.get<String>("complaintId")
    private val targetArgument = savedState.get<String>("targetId")
    private val targetId = targetArgument?.toUuid()
    private val targetType = savedState.get<String>("targetType")?.let { value ->
        ComplaintTargetType.entries.firstOrNull { it.value == value }
    }
    private val targetTitle = savedState.get<String>("targetTitle")?.takeIf { it.isNotBlank() }
    private val mutableState = MutableStateFlow(ComplaintsState())
    internal val state = mutableState.asStateFlow()
    private var request: Job? = null

    fun onResume(userId: String?) {
        if (state.value.userId != userId) {
            request?.cancel()
            request = null
            mutableState.value = ComplaintsState(userId)
        }
        refresh()
    }

    fun refresh() {
        if (state.value.userId == null || request?.isActive == true) return
        when {
            targetArgument != null -> {
                if (state.value.content is ComplaintsContent.Form) return
                show(if (targetId != null && targetType != null) {
                    ComplaintsContent.Form(targetType, targetTitle = targetTitle)
                } else ComplaintsContent.Failure(TargetUnavailable))
            }
            detailArgument != null -> {
                val id = detailArgument.toUuid()
                if (id == null) show(ComplaintsContent.Failure("Жалоба не найдена."))
                else {
                    show(ComplaintsContent.Loading)
                    perform("Не удалось загрузить статус жалобы. Попробуйте позже.") {
                        ComplaintsContent.Detail(repository.get(id))
                    }
                }
            }
            else -> loadPage(1)
        }
    }

    fun loadMore() {
        val list = state.value.content as? ComplaintsContent.ListPage ?: return
        val page = list.nextPage ?: return
        if (request?.isActive != true) loadPage(page, list)
    }

    fun selectReason(reason: ComplaintReason) = editForm { copy(reason = reason, error = null) }
    fun editComment(text: String) = editForm { copy(comment = text, error = null) }

    fun submit() {
        val form = state.value.content as? ComplaintsContent.Form ?: return
        val id = targetId ?: return
        if (state.value.userId == null || form.sending || form.submittedId != null) return
        val reason = form.reason
        if (reason == null) {
            show(form.copy(error = "Выберите причину жалобы."))
            return
        }
        val comment = form.comment.trim()
        if (comment.codePointCount(0, comment.length) > 1000) {
            show(form.copy(error = "Комментарий должен содержать не более 1000 символов."))
            return
        }
        show(form.copy(sending = true, error = null))
        perform(SendFailure, onError = { form.copy(error = it) }) {
            val saved = repository.submit(ComplaintCreate(form.targetType, id, reason, comment.ifEmpty { null }))
            form.copy(submittedId = saved.id, error = null)
        }
    }

    private fun editForm(edit: ComplaintsContent.Form.() -> ComplaintsContent.Form) {
        val form = state.value.content as? ComplaintsContent.Form ?: return
        if (!form.sending && form.submittedId == null) show(form.edit())
    }

    private fun loadPage(page: Int, previous: ComplaintsContent.ListPage? = null) {
        show(previous?.copy(loadingMore = true, pageError = null) ?: ComplaintsContent.Loading)
        perform("Не удалось загрузить жалобы. Попробуйте позже.", onError = { text ->
            previous?.copy(loadingMore = false, pageError = text) ?: ComplaintsContent.Failure(text)
        }) {
            val result = repository.list(page)
            val nextPage = if (result.items.isNotEmpty() && result.page.toLong() * result.propertySize < result.total) {
                result.page + 1
            } else null
            val merged = (previous?.items.orEmpty() + result.items).distinctBy { it.id }
            ComplaintsContent.ListPage(merged, nextPage)
        }
    }

    private fun perform(
        fallback: String,
        onError: (String) -> ComplaintsContent = { ComplaintsContent.Failure(it) },
        block: suspend () -> ComplaintsContent,
    ) {
        request = viewModelScope.launch {
            val content = try {
                block()
            } catch (error: IOException) {
                val failure = error as? ComplaintApiException
                if (failure?.status == 401) ComplaintsContent.SignInRequired
                else onError(failure?.message ?: fallback)
            }
            currentCoroutineContext().ensureActive()
            show(content)
        }
    }

    private fun show(content: ComplaintsContent) {
        mutableState.value = state.value.copy(content = content)
    }

    private fun String.toUuid(): UUID? = runCatching { UUID.fromString(this) }.getOrNull()
        ?.takeIf { it.toString().equals(this, ignoreCase = true) }

    private companion object {
        const val TargetUnavailable = "Объект жалобы недоступен."
        const val SendFailure = "Не удалось отправить жалобу. Попробуйте позже."
    }
}
