package com.example.profiles.ui.profile

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.profiles.ProfilesApp
import com.example.profiles.R
import com.example.profiles.data.ProfilesRepository
import com.example.profiles.domain.FieldDef
import com.example.profiles.domain.Group
import com.example.profiles.domain.Person
import com.example.profiles.utils.Messenger
import com.example.profiles.utils.UiMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProfileUiState(
    val loaded: Boolean = false,
    val person: Person? = null,
    val group: Group? = null,
    val fields: List<FieldDef> = emptyList()
)

class ProfileViewModel(
    savedState: SavedStateHandle,
    private val repo: ProfilesRepository,
    private val messenger: Messenger,
    private val appScope: CoroutineScope,
    private val onDataChanged: () -> Unit
) : ViewModel() {

    private val id: String = checkNotNull(savedState["id"])

    val state: StateFlow<ProfileUiState> = combine(
        repo.observePerson(id), repo.observeGroups(), repo.observeFields()
    ) { person, groups, fields ->
        ProfileUiState(true, person, groups.find { it.id == person?.groupId }, fields)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProfileUiState())

    /** Deletes the person; the snackbar offers Undo. */
    fun delete(onDeleted: () -> Unit) {
        appScope.launch {
            val deleted = repo.deletePerson(id) ?: return@launch
            onDataChanged()
            onDeleted()
            messenger.show(
                UiMessage(
                    text = R.string.msg_person_deleted,
                    args = listOf(deleted.fullName),
                    action = R.string.undo,
                    onAction = { repo.restorePerson(deleted); onDataChanged() }
                )
            )
        }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ProfilesApp
                ProfileViewModel(
                    createSavedStateHandle(), app.current.repository, app.messenger, app.appScope,
                    onDataChanged = { com.example.profiles.notifications.BirthdayWorker.runNow(app) }
                )
            }
        }
    }
}
