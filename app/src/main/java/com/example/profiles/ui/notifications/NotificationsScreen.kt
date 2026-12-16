package com.example.profiles.ui.notifications

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.profiles.ProfilesApp
import com.example.profiles.R
import com.example.profiles.data.ProfilesRepository
import com.example.profiles.domain.Reminder
import com.example.profiles.ui.components.BackButton
import com.example.profiles.ui.components.EmptyState
import com.example.profiles.utils.Messenger
import com.example.profiles.utils.UiMessage
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** A sent reminder and whether its person still exists. */
data class ReminderItem(val reminder: Reminder, val personExists: Boolean)

data class NotificationsUiState(val loaded: Boolean = false, val items: List<ReminderItem> = emptyList())

class NotificationsViewModel(repo: ProfilesRepository, private val messenger: Messenger) : ViewModel() {

    val state: StateFlow<NotificationsUiState> =
        combine(repo.observeReminders(), repo.observePeople()) { reminders, people ->
            val ids = people.mapTo(HashSet()) { it.id }
            NotificationsUiState(true, reminders.map { ReminderItem(it, it.personId in ids) })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NotificationsUiState())

    fun onDeletedPersonClick() = messenger.show(UiMessage(R.string.msg_reminder_person_deleted))

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ProfilesApp
                NotificationsViewModel(app.current.repository, app.messenger)
            }
        }
    }
}

/** History of sent birthday reminders (opened from the bell in the top bar). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsScreen(
    onBack: () -> Unit,
    onOpenProfile: (String) -> Unit,
    viewModel: NotificationsViewModel = viewModel(factory = NotificationsViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.notifications)) }, navigationIcon = { BackButton(onBack) }) }
    ) { padding ->
        when {
            !state.loaded -> Unit
            state.items.isEmpty() -> EmptyState(
                icon = Icons.Outlined.NotificationsNone,
                title = stringResource(R.string.no_notifications),
                hint = stringResource(R.string.no_notifications_hint),
                modifier = Modifier.padding(padding)
            )
            else -> LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                items(state.items, key = { "${it.reminder.personId}-${it.reminder.birthday}-${it.reminder.daysBefore}" }) { item ->
                    ReminderRow(item) {
                        if (item.personExists) onOpenProfile(item.reminder.personId) else viewModel.onDeletedPersonClick()
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun ReminderRow(item: ReminderItem, onClick: () -> Unit) {
    val r = item.reminder
    val deleted = !item.personExists
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        overlineContent = {
            Text(
                Instant.ofEpochMilli(r.sentAt).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
            )
        },
        headlineContent = { Text(r.title, textDecoration = if (deleted) TextDecoration.LineThrough else null) },
        supportingContent = { Text(r.text) },
        trailingContent = if (deleted) ({
            Text(
                stringResource(R.string.reminder_profile_deleted),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error
            )
        }) else null,
        colors = if (deleted) ListItemDefaults.colors(headlineColor = muted, supportingColor = muted) else ListItemDefaults.colors()
    )
}
