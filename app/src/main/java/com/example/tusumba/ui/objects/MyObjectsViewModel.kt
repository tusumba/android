package com.example.tusumba.ui.objects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.data.events.MyObjectsFailure
import com.example.tusumba.data.events.MyObjectsRepository
import com.example.tusumba.data.events.model.ClubCard
import com.example.tusumba.data.events.model.EventCard
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class MyObjectsState(
    val userId: String? = null,
    val loading: Boolean = false,
    val events: List<EventCard> = emptyList(),
    val clubs: List<ClubCard> = emptyList(),
    val error: String? = null,
    val loaded: Boolean = false,
    val signInRequired: Boolean = false,
)

@HiltViewModel
class MyObjectsViewModel @Inject constructor(private val repository: MyObjectsRepository) : ViewModel() {
    private val mutable = MutableStateFlow(MyObjectsState())
    internal val state = mutable.asStateFlow()
    private var job: Job? = null

    fun account(id: String?) {
        if (state.value.userId != id) {
            job?.cancel()
            mutable.value = MyObjectsState(userId = id)
        }
        if (id != null && !state.value.loaded && !state.value.loading) load()
    }

    fun load() {
        if (state.value.userId == null || state.value.loading) return
        request {
            val events = repository.events()
            val clubs = repository.clubs()
            currentCoroutineContext().ensureActive()
            mutable.value = state.value.copy(events = events, clubs = clubs, loaded = true, loading = false)
        }
    }

    private fun request(block: suspend () -> Unit) {
        mutable.value = state.value.copy(loading = true, error = null, signInRequired = false)
        job = viewModelScope.launch {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: IOException) {
                currentCoroutineContext().ensureActive()
                val status = (error as? MyObjectsFailure)?.status
                mutable.value = state.value.copy(loading = false, signInRequired = status == 401,
                    error = when (status) {
                        401 -> "Войдите, чтобы продолжить."
                        403 -> "Недостаточно прав для просмотра."
                        404 -> "Каталог недоступен. Попробуйте позже."
                        else -> "Не удалось выполнить запрос. Попробуйте позже."
                    })
            } catch (_: IllegalArgumentException) {
                currentCoroutineContext().ensureActive()
                mutable.value = state.value.copy(loading = false, error = "Некорректный ответ сервера.")
            }
        }
    }
}
