package org.umn.ngantriin.ui.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.umn.ngantriin.R
import org.umn.ngantriin.di.containerViewModel
import org.umn.ngantriin.ui.components.message
import org.umn.ngantriin.ui.theme.Spacing

/** Strip tipis yang selalu menjawab "apakah perubahanku sudah sampai?". */
@Composable
fun SyncStatusBar(modifier: Modifier = Modifier) {
    val viewModel = containerViewModel { SyncStatusViewModel(it.outbox, it.connectivityObserver) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val rejected = state.rejected
    val scheme = MaterialTheme.colorScheme

    val icon = when {
        rejected != null -> Icons.Filled.Warning
        !state.isOnline -> Icons.Filled.CloudOff
        state.isSyncing || state.pending > 0 -> Icons.Filled.CloudSync
        else -> Icons.Filled.CloudDone
    }
    val text = when {
        rejected != null -> stringResource(R.string.sync_rejected, rejected.message())
        !state.isOnline && state.pending > 0 ->
            pluralStringResource(R.plurals.sync_offline_pending, state.pending, state.pending)
        !state.isOnline -> stringResource(R.string.sync_offline)
        state.isSyncing -> stringResource(R.string.sync_syncing)
        state.pending > 0 -> pluralStringResource(R.plurals.sync_pending, state.pending, state.pending)
        else -> stringResource(R.string.sync_synced)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(if (rejected != null) scheme.errorContainer else scheme.surfaceVariant)
            .clickable(enabled = rejected != null, onClick = viewModel::dismissRejection)
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        val content = if (rejected != null) scheme.onErrorContainer else scheme.onSurfaceVariant
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(14.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = content)
    }
}
