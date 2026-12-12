package com.example.tusumba.ui.clubs

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.tusumba.data.events.api.StatsApi
import com.example.tusumba.data.events.model.ClubStats
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import java.time.DateTimeException
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface ClubStatsContent {
    data object Loading : ClubStatsContent
    data object Forbidden : ClubStatsContent
    data object Unavailable : ClubStatsContent
    data object Error : ClubStatsContent
    data class Loaded(val stats: ClubStats) : ClubStatsContent
}

internal data class ClubStatsState(
    val userId: String? = null,
    val content: ClubStatsContent = ClubStatsContent.Forbidden,
)

@HiltViewModel
class ClubStatsViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val statsApi: StatsApi,
) : ViewModel() {
    private val clubId = savedState.get<String>("clubId")?.let {
        runCatching { UUID.fromString(it) }.getOrNull()
    }
    private val mutableState = MutableStateFlow(ClubStatsState())
    internal val state = mutableState.asStateFlow()
    private var loadJob: Job? = null

    fun refresh(userId: String?) {
        loadJob?.cancel()
        val id = clubId
        when {
            userId == null -> mutableState.value = ClubStatsState()
            id == null -> mutableState.value = ClubStatsState(userId, ClubStatsContent.Unavailable)
            else -> {
                mutableState.value = ClubStatsState(userId, ClubStatsContent.Loading)
                loadJob = viewModelScope.launch {
                    val content = load(id)
                    ensureActive()
                    mutableState.value = ClubStatsState(userId, content)
                }
            }
        }
    }

    private suspend fun load(id: UUID): ClubStatsContent = try {
        val response = statsApi.getClubStats(id)
        response.errorBody()?.close()
        when (response.code()) {
            401, 403 -> ClubStatsContent.Forbidden
            404, in 500..599 -> ClubStatsContent.Unavailable
            else -> {
                val stats = response.body()
                if (stats?.clubId == id) ClubStatsContent.Loaded(stats) else ClubStatsContent.Error
            }
        }
    } catch (_: IOException) {
        ClubStatsContent.Error
    } catch (_: IllegalArgumentException) {
        ClubStatsContent.Error
    } catch (_: DateTimeException) {
        ClubStatsContent.Error
    }
}
