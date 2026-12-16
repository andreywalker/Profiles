package com.example.profiles.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.SyncLock
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.example.profiles.R
import com.example.profiles.sync.SyncAvailability
import com.example.profiles.sync.SyncError
import com.example.profiles.sync.SyncState

private data class Look(val icon: ImageVector, val tint: Color, val label: Int)

/**
 * Top-bar sync button. Hidden for guests. Local-only accounts see a phone icon that opens the
 * Account screen (to turn backup on); so does "sign in to the server again".
 */
@Composable
fun SyncButton(state: SyncState, onSync: () -> Unit, onOpenAccount: () -> Unit) {
    if (state.availability == SyncAvailability.GUEST) return

    val transition = rememberInfiniteTransition(label = "sync")
    val spin by transition.animateFloat(
        initialValue = 0f, targetValue = -360f,
        animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "angle"
    )

    val normal = LocalContentColor.current
    val error = MaterialTheme.colorScheme.error
    val primary = MaterialTheme.colorScheme.primary
    val look = when {
        state.availability == SyncAvailability.LOCAL_ONLY -> Look(Icons.Outlined.PhoneAndroid, normal, R.string.sync_local_only)
        state.syncing -> Look(Icons.Outlined.Sync, normal, R.string.sync_in_progress)
        state.error == SyncError.NeedsSignIn -> Look(Icons.Outlined.SyncLock, error, R.string.sync_needs_sign_in)
        state.error == SyncError.ServerDown -> Look(Icons.Outlined.CloudOff, error, R.string.sync_server_down)
        state.error != null -> Look(Icons.Outlined.SyncProblem, error, R.string.sync_error)
        state.serverHasChanges -> Look(Icons.Outlined.CloudDownload, primary, R.string.sync_server_has_changes)
        state.pending > 0 -> Look(Icons.Outlined.CloudUpload, normal, R.string.sync_pending)
        else -> Look(Icons.Outlined.CloudDone, primary, R.string.synced)
    }
    val opensAccount = state.availability == SyncAvailability.LOCAL_ONLY || state.error == SyncError.NeedsSignIn

    IconButton(onClick = if (opensAccount) onOpenAccount else onSync, enabled = !state.syncing) {
        Icon(
            look.icon, stringResource(look.label), tint = look.tint,
            modifier = if (state.syncing) Modifier.rotate(spin) else Modifier
        )
    }
}

@Composable
fun syncErrorText(error: SyncError): String = when (error) {
    SyncError.ServerDown -> stringResource(R.string.sync_server_down)
    SyncError.NeedsSignIn -> stringResource(R.string.sync_needs_sign_in)
    is SyncError.Http -> stringResource(R.string.sync_http_error, error.code, error.message.orEmpty())
    is SyncError.Failure -> stringResource(R.string.sync_failed, error.message.orEmpty())
}
