package com.example.profiles.ui.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.PersonRemove
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.profiles.domain.FieldDef
import com.example.profiles.domain.Group
import com.example.profiles.domain.HistoryEntry
import com.example.profiles.domain.HistoryType
import com.example.profiles.domain.Person
import com.example.profiles.notifications.BirthdayWorker
import com.example.profiles.ui.components.BackButton
import com.example.profiles.ui.components.ConfirmDialog
import com.example.profiles.ui.components.EmptyState
import com.example.profiles.ui.components.displayName
import com.example.profiles.utils.Messenger
import com.example.profiles.utils.UiMessage
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.concurrent.TimeUnit

data class HistoryUiState(
    val loaded: Boolean = false,
    val entries: List<HistoryEntry> = emptyList(),
    val groups: List<Group> = emptyList(),
    val fields: List<FieldDef> = emptyList()
)

class HistoryViewModel(
    private val repo: ProfilesRepository,
    private val messenger: Messenger,
    private val onDataChanged: () -> Unit
) : ViewModel() {

    private val since = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(30)

    val state: StateFlow<HistoryUiState> = combine(
        repo.observeHistory(since), repo.observeGroups(), repo.observeFields()
    ) { entries, groups, fields -> HistoryUiState(true, entries, groups, fields) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    init {
        viewModelScope.launch { repo.purgeHistory(since) }   // keep 30 days
    }

    fun revert(entryId: Long) {
        viewModelScope.launch {
            if (repo.revert(entryId)) {
                onDataChanged()
                messenger.show(UiMessage(R.string.msg_reverted))
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ProfilesApp
                HistoryViewModel(app.current.repository, app.messenger) { BirthdayWorker.runNow(app) }
            }
        }
    }
}

/** Changes of the last 30 days. Each one (except updates from the server) can be reverted. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    onBack: () -> Unit,
    viewModel: HistoryViewModel = viewModel(factory = HistoryViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var revertId by rememberSaveable { mutableStateOf<Long?>(null) }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.history)) }, navigationIcon = { BackButton(onBack) }) }
    ) { padding ->
        when {
            !state.loaded -> Unit
            state.entries.isEmpty() -> EmptyState(
                icon = Icons.Outlined.History,
                title = stringResource(R.string.history_empty),
                hint = stringResource(R.string.history_empty_hint),
                modifier = Modifier.padding(padding)
            )
            else -> LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                items(state.entries, key = { it.id }) { entry ->
                    HistoryRow(entry, state.groups, state.fields, onRevert = { revertId = entry.id })
                    HorizontalDivider()
                }
            }
        }
    }

    state.entries.find { it.id == revertId }?.let { e ->
        ConfirmDialog(
            title = stringResource(R.string.revert_title),
            text = stringResource(
                when (e.type) {
                    HistoryType.CREATED -> R.string.revert_created_text
                    HistoryType.DELETED -> R.string.revert_deleted_text
                    else -> R.string.revert_updated_text
                },
                e.personName
            ),
            confirmText = stringResource(R.string.revert),
            onDismiss = { revertId = null },
            onConfirm = { viewModel.revert(e.id); revertId = null }
        )
    }
}

@Composable
private fun HistoryRow(e: HistoryEntry, groups: List<Group>, fields: List<FieldDef>, onRevert: () -> Unit) {
    val changes = if (e.type == HistoryType.UPDATED && e.before != null && e.after != null) {
        diff(e.before, e.after, groups, fields)
    } else emptyList()

    ListItem(
        leadingContent = {
            Icon(
                when (e.type) {
                    HistoryType.CREATED -> Icons.Outlined.PersonAdd
                    HistoryType.UPDATED -> Icons.Outlined.Edit
                    HistoryType.DELETED -> Icons.Outlined.PersonRemove
                    HistoryType.SYNCED -> Icons.Outlined.CloudDownload
                },
                null
            )
        },
        overlineContent = {
            Text(
                Instant.ofEpochMilli(e.timestamp).atZone(ZoneId.systemDefault())
                    .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
            )
        },
        headlineContent = {
            Text(
                when (e.type) {
                    HistoryType.CREATED -> stringResource(R.string.history_created, e.personName)
                    HistoryType.UPDATED -> stringResource(R.string.history_updated, e.personName)
                    HistoryType.DELETED -> stringResource(R.string.history_deleted, e.personName)
                    HistoryType.SYNCED -> stringResource(R.string.history_synced)
                }
            )
        },
        supportingContent = if (changes.isEmpty()) null else ({
            Column {
                changes.forEach { (label, old, new) ->
                    Text(
                        "$label: $old → $new",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }),
        trailingContent = {
            when {
                e.type == HistoryType.SYNCED -> Unit
                e.revertedAt == null -> TextButton(onClick = onRevert) { Text(stringResource(R.string.revert)) }
                else -> Text(
                    stringResource(R.string.reverted),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

/** What changed between two versions of a person: (label, old, new). */
@Composable
private fun diff(before: Person, after: Person, groups: List<Group>, fields: List<FieldDef>): List<Triple<String, String, String>> {
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val groupNames = groups.associate { it.id to it.displayName() }
    val empty = "—"
    fun s(v: String) = v.ifBlank { empty }

    val rows = mutableListOf<Triple<String, String, String>>()
    fun add(label: String, old: String, new: String) { if (old != new) rows += Triple(label, s(old), s(new)) }

    add(stringResource(R.string.first_name), before.firstName, after.firstName)
    add(stringResource(R.string.surname), before.surname, after.surname)
    add(stringResource(R.string.birth_date), before.birthDate.format(dateFormat), after.birthDate.format(dateFormat))
    add(stringResource(R.string.group), groupNames[before.groupId] ?: empty, groupNames[after.groupId] ?: empty)
    add(stringResource(R.string.section_met), before.met, after.met)
    add(stringResource(R.string.section_subtitle), before.subtitle, after.subtitle)
    add(stringResource(R.string.phone), before.phone, after.phone)
    add(stringResource(R.string.telegram), before.telegram, after.telegram)
    add(stringResource(R.string.instagram), before.instagram, after.instagram)
    add(stringResource(R.string.other_media), before.otherMedia, after.otherMedia)
    if (before.photo != after.photo) rows += Triple(stringResource(R.string.photo), stringResource(R.string.photo_old), stringResource(R.string.photo_new))
    fields.forEach { def ->
        add(def.displayName(), before.values[def.id].orEmpty(), after.values[def.id].orEmpty())
    }
    return rows
}
