package com.tingxia.app.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.tingxia.app.data.repo.ListeningReport
import com.tingxia.app.data.repo.StatsRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import javax.inject.Inject

sealed interface StatsUiState {
    data object Loading : StatsUiState
    data class Ready(val report: ListeningReport) : StatsUiState
    data object Error : StatsUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatsViewModel @Inject constructor(repository: StatsRepository) : ViewModel() {
    private val retry = MutableStateFlow(0)
    val state = retry.flatMapLatest {
        repository.observeReport().map<_, StatsUiState> { StatsUiState.Ready(it) }
            .onStart { emit(StatsUiState.Loading) }
            .catch { error ->
                if (error is CancellationException) throw error
                emit(StatsUiState.Error)
            }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(0, replayExpirationMillis = 0), StatsUiState.Loading)

    fun refresh() { retry.value++ }
}
