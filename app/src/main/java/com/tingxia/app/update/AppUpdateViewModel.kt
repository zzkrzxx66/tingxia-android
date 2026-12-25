package com.tingxia.app.update

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

@HiltViewModel
class AppUpdateViewModel @Inject constructor(
    private val repository: AppUpdateRepository,
) : ViewModel() {
    val state: StateFlow<AppUpdateState> = repository.state

    fun checkOrOpenUpdate() {
        when (state.value) {
            is AppUpdateState.Available,
            is AppUpdateState.Downloading,
            is AppUpdateState.Verifying,
            is AppUpdateState.ReadyToInstall,
            -> repository.openSheet()
            else -> {
                repository.openSheet()
                repository.checkForUpdate(manual = true)
            }
        }
    }
}
