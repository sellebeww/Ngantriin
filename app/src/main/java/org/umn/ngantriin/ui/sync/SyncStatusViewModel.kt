package org.umn.ngantriin.ui.sync

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import org.umn.ngantriin.core.AppError
import org.umn.ngantriin.core.ConnectivityObserver
import org.umn.ngantriin.work.Outbox

data class SyncStatusUiState(
    val isOnline: Boolean = true,
    val pending: Int = 0,
    val isSyncing: Boolean = false,
    val rejected: AppError? = null
)

class SyncStatusViewModel(
    private val outbox: Outbox,
    connectivityObserver: ConnectivityObserver
) : ViewModel() {

    val uiState: StateFlow<SyncStatusUiState> = combine(
        connectivityObserver.online,
        outbox.pendingCount,
        outbox.isSyncing,
        outbox.rejected,
        ::SyncStatusUiState
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SyncStatusUiState())

    fun dismissRejection() {
        outbox.rejected.value = null
    }
}
