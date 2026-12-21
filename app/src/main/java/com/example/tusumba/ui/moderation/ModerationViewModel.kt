package com.example.tusumba.ui.moderation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.data.moderation.api.ModerationApplicationsApi
import com.example.tusumba.data.moderation.api.ModerationComplaintsApi
import com.example.tusumba.data.moderation.model.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import retrofit2.Response
import retrofit2.Retrofit
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

internal data class ModerationState(
    val complaints: Boolean = false,
    val applications: List<Application> = emptyList(),
    val reports: List<ModeratorComplaint> = emptyList(),
    val application: Application? = null,
    val report: ModeratorComplaint? = null,
    val nextPage: Int? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val comment: String = "",
    val decisionMessage: String? = null,
)

@HiltViewModel
class ModerationViewModel @Inject constructor(retrofit: Retrofit) : ViewModel() {
    private val apps = retrofit.create(ModerationApplicationsApi::class.java)
    private val reports = retrofit.create(ModerationComplaintsApi::class.java)
    private val mutable = MutableStateFlow(ModerationState())
    internal val state = mutable.asStateFlow()
    private var job: Job? = null

    fun queue(complaints: Boolean, more: Boolean = false) {
        if (more && mutable.value.loading) return
        val page = if (more) mutable.value.nextPage ?: return else 1
        val previous = mutable.value
        job?.cancel()
        mutable.value = if (more) previous.copy(loading = true, error = null)
            else ModerationState(complaints = complaints, loading = true)
        run {
            if (complaints) {
                val result = body(reports.listComplaintsForModeration(page = page))
                mutable.value = mutable.value.copy(
                    reports = ((if (more) previous.reports else emptyList()) + result.items).distinctBy { it.id },
                    nextPage = if (result.items.isNotEmpty() && result.page.toLong() * result.propertySize < result.total) page + 1 else null,
                    loading = false)
            } else {
                val result = body(apps.listApplicationsForModeration(page = page))
                mutable.value = mutable.value.copy(
                    applications = ((if (more) previous.applications else emptyList()) + result.items).distinctBy { it.id },
                    nextPage = if (result.items.isNotEmpty() && result.page.toLong() * result.propertySize < result.total) page + 1 else null,
                    loading = false)
            }
        }
    }

    fun detail(id: UUID, complaints: Boolean) {
        job?.cancel()
        mutable.value = ModerationState(complaints = complaints, loading = true)
        run {
            if (complaints) mutable.value = mutable.value.copy(report = body(reports.getComplaintForModeration(id)), loading = false)
            else mutable.value = mutable.value.copy(application = body(apps.getApplicationForModeration(id)), loading = false)
        }
    }

    fun comment(value: String) {
        if (!mutable.value.loading) mutable.value = mutable.value.copy(comment = value.take(1000), error = null)
    }

    fun decide(decision: String) {
        val current = mutable.value
        if (current.loading) return
        val comment = current.comment.trim().ifEmpty { null }
        if (!current.complaints && decision == "reject" && comment == null) {
            mutable.value = current.copy(error = "Укажите комментарий к отказу.")
            return
        }
        mutable.value = current.copy(loading = true, error = null)
        run {
            if (current.complaints) {
                val id = current.report?.id ?: throw IOException("Жалоба недоступна.")
                val result = body(reports.decideComplaint(id, ComplaintDecisionRequest(
                    ComplaintDecisionRequest.Decision.valueOf(decision), comment)))
                mutable.value = current.copy(
                    report = result.copy(targetSnapshot = current.report.targetSnapshot),
                    loading = false,
                    comment = "",
                    decisionMessage = when (decision) {
                        "confirm" -> "Жалоба подтверждена."
                        "reject" -> "Жалоба отклонена."
                        else -> "Жалоба отправлена на дополнительную проверку."
                    },
                )
            } else {
                val id = current.application?.id ?: throw IOException("Заявка недоступна.")
                val result = body(apps.decideApplication(id, ApplicationDecisionRequest(
                    ApplicationDecisionRequest.Decision.valueOf(decision), comment)))
                mutable.value = current.copy(application = result, loading = false, comment = "")
            }
        }
    }

    private fun run(block: suspend () -> Unit) {
        job = viewModelScope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                val message = when ((e as? HttpFailure)?.status) {
                    401 -> "Войдите снова, чтобы продолжить."
                    403 -> "Доступно только модератору."
                    409 -> "Объект уже рассмотрен. Обновите карточку."
                    404 -> "Объект не найден."
                    else -> "Не удалось выполнить запрос. Попробуйте ещё раз."
                }
                mutable.value = mutable.value.copy(loading = false, error = message)
            }
        }
    }

    private class HttpFailure(val status: Int) : IOException()
    private fun <T> body(response: Response<T>): T {
        if (!response.isSuccessful) throw HttpFailure(response.code())
        return response.body() ?: throw IOException("Пустой ответ.")
    }
}
