package com.example.profiles.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.profiles.ProfilesApp
import com.example.profiles.R
import com.example.profiles.data.Prefs
import com.example.profiles.data.ProfilesRepository
import com.example.profiles.data.accounts.AccountsRepository
import com.example.profiles.domain.Account
import com.example.profiles.domain.FieldDef
import com.example.profiles.domain.FieldType
import com.example.profiles.domain.Group
import com.example.profiles.domain.SyncMode
import com.example.profiles.ui.theme.ThemeMode
import com.example.profiles.utils.Messenger
import com.example.profiles.utils.UiMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val loaded: Boolean = false,
    val theme: ThemeMode = ThemeMode.DARK,
    val language: String = "system",
    val serverUrl: String = Prefs.DEFAULT_SERVER_URL,
    val account: Account? = null,
    val isGuest: Boolean = true,
    val groups: List<Group> = emptyList(),
    val fields: List<FieldDef> = emptyList()
)

class SettingsViewModel(
    private val repo: ProfilesRepository,
    private val prefs: Prefs,
    private val accounts: AccountsRepository,
    private val accountId: Long?,
    private val messenger: Messenger,
    private val appScope: CoroutineScope
) : ViewModel() {

    private val appSettings = combine(prefs.theme, prefs.language, prefs.serverUrl) { t, l, u -> Triple(t, l, u) }

    val state: StateFlow<SettingsUiState> = combine(
        appSettings,
        accountId?.let { accounts.observe(it) } ?: flowOf(null),
        repo.observeGroups(),
        repo.observeFields()
    ) { (theme, language, url), account, groups, fields ->
        SettingsUiState(
            loaded = true,
            theme = runCatching { ThemeMode.valueOf(theme) }.getOrDefault(ThemeMode.DARK),
            language = language,
            serverUrl = url,
            account = account,
            isGuest = accountId == null,
            groups = groups,
            fields = fields
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState(isGuest = accountId == null))

    fun setTheme(mode: ThemeMode) = prefs.setTheme(mode.name)
    fun setLanguage(language: String) = prefs.setLanguage(language)
    fun setServerUrl(url: String) = prefs.setServerUrl(url)

    fun setSyncMode(mode: SyncMode) {
        val id = accountId ?: return
        viewModelScope.launch { accounts.edit(id) { it.copy(syncMode = mode.name) } }
    }

    fun addGroup(name: String) = launch {
        repo.addGroup(name)
        messenger.show(UiMessage(R.string.msg_group_created, listOf(name)))
    }

    fun renameGroup(group: Group, name: String) = launch { repo.renameGroup(group, name) }

    fun deleteGroup(group: Group) = launch {
        val deleted = repo.deleteGroup(group) ?: return@launch
        val moved = deleted.memberIds.size
        messenger.show(
            if (moved == 0) {
                UiMessage(R.string.msg_group_deleted, listOf(group.name), action = R.string.undo,
                    onAction = { repo.restoreGroup(deleted) })
            } else {
                UiMessage(R.plurals.msg_group_deleted_moved, listOf(group.name, moved), quantity = moved,
                    action = R.string.undo, onAction = { repo.restoreGroup(deleted) })
            }
        )
    }

    fun addField(name: String, type: FieldType) = launch { repo.addField(name, type) }

    fun renameField(field: FieldDef, name: String) = launch { repo.renameField(field, name) }

    fun deleteField(field: FieldDef, displayName: String) = launch {
        val deleted = repo.deleteField(field) ?: return@launch
        messenger.show(
            UiMessage(R.string.msg_field_deleted, listOf(displayName), action = R.string.undo,
                onAction = { repo.restoreField(deleted) })
        )
    }

    /** In the app scope: the change finishes even if the screen is closed right away. */
    private fun launch(block: suspend () -> Unit) {
        appScope.launch { block() }
    }

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ProfilesApp
                SettingsViewModel(
                    app.current.repository, app.prefs, app.accounts, app.current.accountId, app.messenger, app.appScope
                )
            }
        }
    }
}
