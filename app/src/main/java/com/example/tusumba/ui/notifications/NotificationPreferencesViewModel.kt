package com.example.tusumba.ui.notifications

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.data.notifications.api.DefaultApi
import com.example.tusumba.data.notifications.model.NotificationSettings
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import retrofit2.Response

internal data class NotificationPreferencesState(
    val userId: String? = null,
    val content: NotificationPreferencesContent = NotificationPreferencesContent.SignInRequired,
)

internal sealed interface NotificationPreferencesContent {
    data object SignInRequired : NotificationPreferencesContent
    data object Loading : NotificationPreferencesContent
    data object LoadFailed : NotificationPreferencesContent

    data class Editing(
        val saved: NotificationSettings,
        val draft: NotificationSettings = saved,
        val saving: Boolean = false,
        val saveFailed: Boolean = false,
        val saveConfirmed: Boolean = false,
    ) : NotificationPreferencesContent {
        val dirty: Boolean get() = draft != saved
    }
}

@HiltViewModel
class NotificationPreferencesViewModel @Inject constructor(
    private val api: DefaultApi,
) : ViewModel() {
    private val mutableState = MutableStateFlow(NotificationPreferencesState())
    internal val state = mutableState.asStateFlow()
    private var request: Job? = null

    fun onResume(userId: String?) {
        if (state.value.userId != userId) {
            request?.cancel()
            mutableState.value = NotificationPreferencesState(userId)
        }
        // Returning from Android settings should preserve edits that have not been saved.
        if (editing()?.dirty == true) return
        load()
    }

    fun load() {
        if (state.value.userId == null || request?.isActive == true) return
        show(NotificationPreferencesContent.Loading)
        request = viewModelScope.launch {
            show(requestSettings(NotificationPreferencesContent.LoadFailed, call = api::getNotificationSettings))
        }
    }

    fun setPush(enabled: Boolean) = edit { it.copy(pushEnabled = enabled) }
    fun setEmail(enabled: Boolean) = edit { it.copy(emailEnabled = enabled) }

    fun save() {
        val current = editing() ?: return
        if (current.saving || !current.dirty || request?.isActive == true) return
        show(current.copy(saving = true, saveFailed = false, saveConfirmed = false))
        request = viewModelScope.launch {
            show(requestSettings(current.copy(saveFailed = true), saved = true) {
                api.updateNotificationSettings(current.draft)
            })
        }
    }

    private fun edit(transform: (NotificationSettings) -> NotificationSettings) {
        val current = editing() ?: return
        if (current.saving) return
        show(current.copy(draft = transform(current.draft), saveFailed = false, saveConfirmed = false))
    }

    private suspend fun requestSettings(
        failure: NotificationPreferencesContent,
        saved: Boolean = false,
        call: suspend () -> Response<NotificationSettings>,
    ): NotificationPreferencesContent {
        val response = try {
            call()
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
        currentCoroutineContext().ensureActive()
        if (response == null) return failure
        response.errorBody()?.close()
        if (response.code() == 401) return NotificationPreferencesContent.SignInRequired
        if (!response.isSuccessful) return failure
        val settings = response.body() ?: return failure
        return NotificationPreferencesContent.Editing(settings, saveConfirmed = saved)
    }

    private fun editing() = state.value.content as? NotificationPreferencesContent.Editing

    private fun show(content: NotificationPreferencesContent) {
        mutableState.value = state.value.copy(content = content)
    }
}
