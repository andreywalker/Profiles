package com.example.profiles.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.profiles.R
import com.example.profiles.domain.SyncMode
import com.example.profiles.sync.SyncError
import com.example.profiles.ui.auth.authErrorText
import com.example.profiles.ui.components.BackButton
import com.example.profiles.ui.components.ConfirmDialog
import com.example.profiles.ui.components.PasswordDialog
import com.example.profiles.ui.components.SectionHeader
import com.example.profiles.ui.components.syncErrorText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private fun formatTime(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountScreen(
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onSignUp: () -> Unit,
    onOpenMerge: () -> Unit,
    onOpenServerData: () -> Unit,
    viewModel: AccountViewModel = viewModel(factory = AccountViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.openMerge.collect { onOpenMerge() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.account)) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (!state.isGuest) {
                        IconButton(onClick = viewModel::refresh, enabled = !state.local.refreshing) {
                            Icon(Icons.Outlined.Refresh, stringResource(R.string.refresh))
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState())) {
            if (state.isGuest) GuestContent(onSignIn, onSignUp)
            else AccountContent(state, viewModel, onOpenServerData)

            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = viewModel::logout,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            ) {
                Icon(Icons.AutoMirrored.Outlined.Logout, null)
                Text(stringResource(R.string.log_out), Modifier.padding(start = 8.dp))
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    Dialogs(state, viewModel)
}

@Composable
private fun GuestContent(onSignIn: () -> Unit, onSignUp: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.AccountCircle, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(R.string.guest), style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.guest_info), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
        Button(onClick = onSignUp, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sign_up)) }
        FilledTonalButton(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sign_in)) }
    }
}

@Composable
private fun AccountContent(state: AccountUiState, viewModel: AccountViewModel, onOpenServerData: () -> Unit) {
    val account = state.account ?: return
    val profile = state.profile
    val sync = state.sync
    val l = state.local

    // ---- who ----
    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.AccountCircle, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
        Text(profile?.displayName ?: account.displayName, style = MaterialTheme.typography.headlineSmall)
        Text(profile?.email ?: account.email, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    SectionHeader(stringResource(R.string.account_section))
    if (!account.syncEnabled) Info(stringResource(R.string.account_local_only))
    // offline: name and email above come from the cached server profile
    if (profile != null && l.serverReachable == false) Info(stringResource(R.string.profile_offline))

    // server availability
    ListItem(
        leadingContent = {
            when (l.serverReachable) {
                null -> CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                true -> Icon(Icons.Outlined.Cloud, null, tint = MaterialTheme.colorScheme.primary)
                false -> Icon(Icons.Outlined.CloudOff, null, tint = MaterialTheme.colorScheme.error)
            }
        },
        headlineContent = {
            Text(
                when (l.serverReachable) {
                    null -> stringResource(R.string.server_checking)
                    true -> stringResource(R.string.server_available)
                    false -> stringResource(R.string.server_unavailable)
                }
            )
        },
        supportingContent = if (l.checkedAt != null) ({ Text(stringResource(R.string.server_checked, formatTime(l.checkedAt))) }) else null
    )

    // ---- sync ----
    SectionHeader(stringResource(R.string.backup_section))
    ListItem(
        modifier = Modifier.clickable(enabled = !l.working) { viewModel.setSyncEnabled(!account.syncEnabled) },
        headlineContent = { Text(stringResource(R.string.sync_switch)) },
        supportingContent = {
            Text(stringResource(if (account.syncEnabled) R.string.sync_switch_on else R.string.sync_switch_off))
        },
        trailingContent = {
            if (l.working) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            else Switch(checked = account.syncEnabled, onCheckedChange = { viewModel.setSyncEnabled(it) })
        }
    )

    if (account.syncEnabled) {
        SyncMode.entries.forEach { mode ->
            ListItem(
                modifier = Modifier.selectable(account.syncMode == mode, onClick = { viewModel.setMode(mode) }, role = Role.RadioButton),
                leadingContent = { RadioButton(selected = account.syncMode == mode, onClick = null) },
                headlineContent = {
                    Text(stringResource(if (mode == SyncMode.ALWAYS) R.string.sync_mode_always else R.string.sync_mode_manual))
                },
                supportingContent = {
                    Text(stringResource(if (mode == SyncMode.ALWAYS) R.string.sync_mode_always_hint else R.string.sync_mode_manual_hint))
                }
            )
        }

        Info(account.lastSyncAt?.let { stringResource(R.string.last_synced, formatTime(it)) } ?: stringResource(R.string.never_synced))
        if (sync.pending > 0) Info(pluralStringResource(R.plurals.pending_changes, sync.pending, sync.pending))

        when {
            sync.error == SyncError.NeedsSignIn -> ActionRow(stringResource(R.string.needs_sign_in_text), stringResource(R.string.reconnect), viewModel::reconnect)
            sync.serverHasChanges -> ActionRow(stringResource(R.string.server_has_changes), stringResource(R.string.pull), viewModel::syncNow)
            sync.error != null -> ActionRow(syncErrorText(sync.error), stringResource(R.string.retry), viewModel::syncNow)
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = viewModel::syncNow, enabled = !sync.syncing, modifier = Modifier.weight(1f)) {
                Text(stringResource(if (sync.syncing) R.string.sync_in_progress else R.string.sync_now))
            }
            OutlinedButton(onClick = onOpenServerData, modifier = Modifier.weight(1f)) {
                Icon(Icons.Outlined.CloudQueue, null)
                Text(stringResource(R.string.server_data), Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun Info(text: String) {
    ListItem(headlineContent = { Text(text, style = MaterialTheme.typography.bodyMedium) })
}

@Composable
private fun ActionRow(text: String, action: String, onAction: () -> Unit) {
    ListItem(
        headlineContent = { Text(text, color = MaterialTheme.colorScheme.primary) },
        trailingContent = { FilledTonalButton(onClick = onAction) { Text(action) } }
    )
}

@Composable
private fun Dialogs(state: AccountUiState, viewModel: AccountViewModel) {
    val l = state.local
    val email = state.account?.email.orEmpty()
    when (l.dialog) {
        null -> Unit
        AccountDialog.LOGOUT_GUEST -> ConfirmDialog(
            title = stringResource(R.string.logout_guest_title), text = stringResource(R.string.logout_guest_text),
            confirmText = stringResource(R.string.log_out), destructive = true,
            onDismiss = viewModel::closeDialog, onConfirm = viewModel::confirmLogout
        )
        AccountDialog.LOGOUT_LOCAL -> ConfirmDialog(
            title = stringResource(R.string.logout_local_title), text = stringResource(R.string.logout_local_text),
            confirmText = stringResource(R.string.log_out),
            onDismiss = viewModel::closeDialog, onConfirm = viewModel::confirmLogout
        )
        AccountDialog.LOGOUT_SYNCED -> ConfirmDialog(
            title = stringResource(R.string.logout_synced_title), text = stringResource(R.string.logout_synced_text),
            confirmText = stringResource(R.string.log_out),
            onDismiss = viewModel::closeDialog, onConfirm = viewModel::confirmLogout
        )
        AccountDialog.LOGOUT_UNSYNCED -> ConfirmDialog(
            title = stringResource(R.string.logout_unsynced_title), text = stringResource(R.string.logout_unsynced_text),
            confirmText = stringResource(if (l.working) R.string.sync_in_progress else R.string.logout_sync_first),
            dismissText = stringResource(R.string.logout_dont_sync),
            onDismiss = viewModel::closeDialog,
            onDismissButton = viewModel::logoutWithoutSync,
            onConfirm = { if (!l.working) viewModel.logoutAfterSync() }
        )
        AccountDialog.LOGOUT_CONFIRM_UNSAVED -> ConfirmDialog(
            title = stringResource(R.string.logout_confirm_unsaved_title),
            text = stringResource(R.string.logout_confirm_unsaved_text),
            confirmText = stringResource(R.string.log_out), destructive = true,
            onDismiss = viewModel::closeDialog, onConfirm = viewModel::confirmLogout
        )
        AccountDialog.DISABLE_SYNC -> ConfirmDialog(
            title = stringResource(R.string.disable_sync_title), text = stringResource(R.string.disable_sync_text),
            confirmText = stringResource(R.string.disable_sync_confirm),
            onDismiss = viewModel::closeDialog, onConfirm = viewModel::confirmDisableSync
        )
        AccountDialog.PASSWORD_ENABLE, AccountDialog.PASSWORD_RECONNECT -> PasswordDialog(
            title = stringResource(
                if (l.dialog == AccountDialog.PASSWORD_ENABLE) R.string.password_title_enable else R.string.password_title_reconnect
            ),
            text = stringResource(R.string.password_dialog_text, email),
            working = l.working,
            error = l.passwordError?.let { authErrorText(it) },
            onDismiss = viewModel::closeDialog,
            onConfirm = viewModel::submitPassword
        )
    }
}