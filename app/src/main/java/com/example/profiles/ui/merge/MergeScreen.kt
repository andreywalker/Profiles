package com.example.profiles.ui.merge

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.SyncProblem
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.profiles.MergeRequest
import com.example.profiles.ProfilesApp
import com.example.profiles.R
import com.example.profiles.domain.BuiltIn
import com.example.profiles.domain.DataSet
import com.example.profiles.domain.MergeEngine
import com.example.profiles.domain.MergeItem
import com.example.profiles.domain.MergeOption
import com.example.profiles.domain.RecordKind
import com.example.profiles.ui.components.BackButton
import com.example.profiles.ui.components.EmptyState
import com.example.profiles.ui.components.LoadingBox
import com.example.profiles.utils.UiMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface MergeUiState {
    data object Loading : MergeUiState
    data object Error : MergeUiState
    data class Ready(
        val items: List<MergeItem>,
        val options: Map<RecordKind, List<MergeOption>>,
        val applying: Boolean = false
    ) : MergeUiState
    data object Done : MergeUiState
}

class MergeViewModel(private val app: ProfilesApp) : ViewModel() {

    private val request: MergeRequest? = app.pendingMerge
    private var target: DataSet? = null

    private val _state = MutableStateFlow<MergeUiState>(MergeUiState.Loading)
    val state: StateFlow<MergeUiState> = _state.asStateFlow()

    init { load() }

    fun load() {
        val r = request ?: run { _state.value = MergeUiState.Done; return }
        _state.value = MergeUiState.Loading
        viewModelScope.launch {
            val t = r.loadTarget()
            target = t
            _state.value = if (t == null) MergeUiState.Error else MergeUiState.Ready(
                items = MergeEngine.plan(r.local, t),
                options = RecordKind.entries.associateWith { MergeEngine.options(it, t) }
            )
        }
    }

    fun toggle(item: MergeItem) = change(item) { it.copy(include = !it.include) }
    fun setTarget(item: MergeItem, targetId: String?) = change(item) { it.copy(targetId = targetId) }

    private fun change(item: MergeItem, f: (MergeItem) -> MergeItem) = _state.update { s ->
        if (s !is MergeUiState.Ready || item.locked) s
        else s.copy(items = s.items.map { if (it.kind == item.kind && it.localId == item.localId) f(it) else it })
    }

    fun apply() {
        val r = request ?: return
        val t = target ?: return
        val s = _state.value as? MergeUiState.Ready ?: return
        _state.value = s.copy(applying = true)
        app.appScope.launch {
            r.apply(MergeEngine.apply(r.local, t, s.items))
            app.pendingMerge = null
            app.messenger.show(UiMessage(R.string.msg_merged))
            _state.value = MergeUiState.Done
        }
    }

    /** Leaving without combining: the target data stays as it is. */
    fun cancel() {
        app.pendingMerge = null
        _state.value = MergeUiState.Done
    }

    companion object {
        val Factory = viewModelFactory { initializer { MergeViewModel(this[APPLICATION_KEY] as ProfilesApp) } }
    }
}

/** Which local person/group/field matches which on the other side, and what to keep. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergeScreen(onDone: () -> Unit, viewModel: MergeViewModel = viewModel(factory = MergeViewModel.Factory)) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (state == MergeUiState.Done) {
        LaunchedEffect(Unit) { onDone() }
    }
    BackHandler { viewModel.cancel() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.merge_title)) },
                navigationIcon = { BackButton(viewModel::cancel) }
            )
        },
        bottomBar = {
            val s = state
            if (s is MergeUiState.Ready) {
                Button(
                    onClick = viewModel::apply, enabled = !s.applying,
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) { Text(stringResource(R.string.merge_apply)) }
            }
        }
    ) { padding ->
        when (val s = state) {
            MergeUiState.Loading, MergeUiState.Done -> LoadingBox(Modifier.padding(padding))
            MergeUiState.Error -> EmptyState(
                icon = Icons.Outlined.SyncProblem,
                title = stringResource(R.string.merge_load_error),
                hint = stringResource(R.string.sync_server_down),
                modifier = Modifier.padding(padding),
                actionLabel = stringResource(R.string.retry),
                onAction = viewModel::load
            )
            is MergeUiState.Ready -> LazyColumn(Modifier.padding(padding).fillMaxSize()) {
                item {
                    Text(
                        stringResource(R.string.merge_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
                listOf(
                    RecordKind.PERSON to R.string.merge_people,
                    RecordKind.GROUP to R.string.merge_groups,
                    RecordKind.FIELD to R.string.merge_fields
                ).forEach { (kind, title) ->
                    val list = s.items.filter { it.kind == kind }
                    if (list.isNotEmpty()) {
                        item(key = "h-$kind") {
                            Text(
                                stringResource(title), style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
                            )
                        }
                        items(list, key = { "${it.kind}-${it.localId}" }) { item ->
                            MergeRow(item, s.options[kind].orEmpty(), viewModel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun itemLabel(builtInKey: String?, label: String): String = when (builtInKey) {
    "no_group" -> stringResource(R.string.no_group)
    BuiltIn.KEY_FACTS -> stringResource(R.string.facts)
    BuiltIn.KEY_WISHLIST -> stringResource(R.string.wishlist)
    BuiltIn.KEY_FAVORITE_COLOR -> stringResource(R.string.favorite_color)
    else -> label
}

@Composable
private fun MergeRow(item: MergeItem, options: List<MergeOption>, viewModel: MergeViewModel) {
    var menuOpen by remember { mutableStateOf(false) }
    val target = options.find { it.id == item.targetId }
    val excludedText = stringResource(
        when (item.kind) {
            RecordKind.PERSON -> R.string.merge_excluded_person
            RecordKind.GROUP -> R.string.merge_excluded_group
            RecordKind.FIELD -> R.string.merge_excluded_field
        }
    )

    ListItem(
        leadingContent = {
            Checkbox(checked = item.include, onCheckedChange = { viewModel.toggle(item) }, enabled = !item.locked)
        },
        headlineContent = { Text(itemLabel(item.builtInKey, item.label)) },
        supportingContent = {
            Column {
                if (item.details.isNotBlank()) Text(item.details)
                when {
                    !item.include -> Text(excludedText, color = MaterialTheme.colorScheme.error)
                    item.locked -> Text(stringResource(R.string.merge_target, itemLabel(item.builtInKey, item.label)))
                    else -> Box {
                        TextButton(onClick = { menuOpen = true }) {
                            Text(
                                if (target == null) stringResource(R.string.merge_add_new)
                                else stringResource(R.string.merge_target, itemLabel(target.builtInKey, target.label))
                            )
                            Icon(Icons.Filled.ArrowDropDown, null)
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.merge_add_new)) },
                                onClick = { viewModel.setTarget(item, null); menuOpen = false }
                            )
                            options.forEach { o ->
                                DropdownMenuItem(
                                    text = {
                                        Text(itemLabel(o.builtInKey, o.label) + if (o.details.isNotBlank()) " · ${o.details}" else "")
                                    },
                                    onClick = { viewModel.setTarget(item, o.id); menuOpen = false }
                                )
                            }
                        }
                    }
                }
            }
        },
        modifier = Modifier.clickable(enabled = !item.locked) { viewModel.toggle(item) }
    )
}
