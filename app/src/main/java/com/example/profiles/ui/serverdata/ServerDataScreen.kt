package com.example.profiles.ui.serverdata

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SyncLock
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.profiles.ProfilesApp
import com.example.profiles.R
import com.example.profiles.data.SyncRepository
import com.example.profiles.data.remote.ApiResult
import com.example.profiles.domain.FieldDef
import com.example.profiles.domain.Group
import com.example.profiles.domain.Person
import com.example.profiles.sync.SyncError
import com.example.profiles.sync.toSyncError
import com.example.profiles.ui.components.Avatar
import com.example.profiles.ui.components.BackButton
import com.example.profiles.ui.components.EmptyState
import com.example.profiles.ui.components.LoadingBox
import com.example.profiles.ui.components.displayName
import com.example.profiles.ui.components.syncErrorText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

data class RemotePerson(val person: Person, val group: Group?, val values: List<Pair<FieldDef, String>>)

sealed interface ServerDataUiState {
    data object Loading : ServerDataUiState
    data class Success(val updatedAt: Instant?, val people: List<RemotePerson>) : ServerDataUiState
    data class Error(val error: SyncError) : ServerDataUiState
}

/** The copy on the server, loaded live (loading / empty / success / error with retry). */
class ServerDataViewModel(private val sync: SyncRepository?) : ViewModel() {

    private val _state = MutableStateFlow<ServerDataUiState>(ServerDataUiState.Loading)
    val state: StateFlow<ServerDataUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        val repo = sync ?: run { _state.value = ServerDataUiState.Error(SyncError.NeedsSignIn); return }
        _state.value = ServerDataUiState.Loading
        viewModelScope.launch {
            _state.value = when (val r = repo.fetchRemote()) {
                is ApiResult.Success -> {
                    val data = r.data.data
                    val groups = data.groups.associateBy { it.id }
                    val fields = data.fields.sortedWith(compareByDescending<FieldDef> { it.deletable }.thenBy { it.position })
                    ServerDataUiState.Success(
                        r.data.updatedAt,
                        data.persons.sortedBy { it.firstName.lowercase() }.map { p ->
                            RemotePerson(p, groups[p.groupId], fields.mapNotNull { f -> p.values[f.id]?.let { f to it } })
                        }
                    )
                }
                else -> ServerDataUiState.Error(r.toSyncError() ?: SyncError.Failure(null))
            }
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ProfilesApp
                ServerDataViewModel(app.current.syncManager?.sync)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerDataScreen(onBack: () -> Unit, viewModel: ServerDataViewModel = viewModel(factory = ServerDataViewModel.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.server_data)) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    IconButton(onClick = viewModel::load, enabled = state !is ServerDataUiState.Loading) {
                        Icon(Icons.Outlined.Refresh, stringResource(R.string.refresh))
                    }
                }
            )
        }
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (val s = state) {
            ServerDataUiState.Loading -> LoadingBox(modifier)
            is ServerDataUiState.Error -> EmptyState(
                icon = when (s.error) {
                    SyncError.ServerDown -> Icons.Outlined.CloudOff
                    SyncError.NeedsSignIn -> Icons.Outlined.SyncLock
                    else -> Icons.Outlined.SyncProblem
                },
                title = stringResource(R.string.server_data_error),
                hint = syncErrorText(s.error),
                modifier = modifier,
                actionLabel = stringResource(R.string.retry),
                onAction = viewModel::load
            )
            is ServerDataUiState.Success -> if (s.people.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.CloudQueue,
                    title = stringResource(R.string.server_data_empty),
                    hint = stringResource(R.string.server_data_empty_hint),
                    modifier = modifier
                )
            } else {
                LazyColumn(modifier.fillMaxSize()) {
                    item(key = "header") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                            s.updatedAt?.let {
                                Text(
                                    stringResource(
                                        R.string.server_data_updated,
                                        it.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT))
                                    ),
                                    style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(pluralStringResource(R.plurals.people_count, s.people.size, s.people.size))
                        }
                    }
                    items(s.people, key = { it.person.id }) { item ->
                        RemotePersonRow(item)
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun RemotePersonRow(item: RemotePerson) {
    val p = item.person
    val group = item.group?.displayName()
    ListItem(
        leadingContent = { Avatar(p.photo) },
        headlineContent = { Text(p.fullName) },
        supportingContent = {
            Column {
                val line = listOfNotNull(p.subtitle.takeIf { it.isNotBlank() }, group).joinToString(" · ")
                if (line.isNotEmpty()) Text(line)
                item.values.forEach { (def, value) ->
                    Text(
                        "${def.displayName()}: $value",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        trailingContent = {
            Text(p.birthDate.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)), style = MaterialTheme.typography.labelMedium)
        }
    )
}
