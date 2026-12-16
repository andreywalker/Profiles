package com.example.profiles.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.profiles.ProfilesApp
import com.example.profiles.R
import com.example.profiles.data.ProfilesRepository
import com.example.profiles.domain.Group
import com.example.profiles.domain.Person
import com.example.profiles.sync.SyncManager
import com.example.profiles.sync.SyncState
import com.example.profiles.utils.Messenger
import com.example.profiles.utils.UiMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PersonItem(val person: Person, val group: Group?)

data class MainUiState(
    val loaded: Boolean = false,
    val query: String = "",
    val groups: List<Group> = emptyList(),
    val selectedGroupId: String? = null,     // null = all
    val people: List<PersonItem> = emptyList()
)

class MainViewModel(
    private val repo: ProfilesRepository,
    private val syncManager: SyncManager?,
    private val messenger: Messenger
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val selectedGroup = MutableStateFlow<String?>(null)

    val state: StateFlow<MainUiState> = combine(
        repo.observePeople(), repo.observeGroups(), query, selectedGroup
    ) { people, groups, q, selected ->
        val byId = groups.associateBy { it.id }
        val validSelected = selected?.takeIf { it in byId }
        val needle = q.trim()
        MainUiState(
            loaded = true,
            query = q,
            groups = groups,
            selectedGroupId = validSelected,
            people = people
                .filter { validSelected == null || it.groupId == validSelected }
                .filter { needle.isEmpty() || it.fullName.contains(needle, ignoreCase = true) }
                .map { PersonItem(it, byId[it.groupId]) }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    val syncState: StateFlow<SyncState> = syncManager?.state ?: flowOf(SyncState())
        .stateIn(viewModelScope, SharingStarted.Eagerly, SyncState())

    fun onQueryChange(value: String) { query.value = value }
    fun onGroupSelected(id: String?) { selectedGroup.value = id }

    fun addGroup(name: String) {
        viewModelScope.launch {
            repo.addGroup(name)
            messenger.show(UiMessage(R.string.msg_group_created, listOf(name)))
        }
    }

    fun onSyncClick() { syncManager?.requestSync() }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ProfilesApp
                MainViewModel(app.current.repository, app.current.syncManager, app.messenger)
            }
        }
    }
}
