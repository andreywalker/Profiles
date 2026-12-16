package com.example.profiles.ui.settings

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.profiles.R
import com.example.profiles.domain.FieldType
import com.example.profiles.domain.SyncMode
import com.example.profiles.ui.components.BackButton
import com.example.profiles.ui.components.ConfirmDialog
import com.example.profiles.ui.components.NameDialog
import com.example.profiles.ui.components.SectionHeader
import com.example.profiles.ui.components.displayName
import com.example.profiles.ui.theme.ThemeMode
import java.net.URI

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onHistoryClick: () -> Unit,
    onAccountClick: () -> Unit,
    onServerDataClick: () -> Unit,
    viewModel: SettingsViewModel = viewModel(factory = SettingsViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current

    var showAddGroup by rememberSaveable { mutableStateOf(false) }
    var renameGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteGroupId by rememberSaveable { mutableStateOf<String?>(null) }
    var showAddField by rememberSaveable { mutableStateOf(false) }
    var renameFieldId by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteFieldId by rememberSaveable { mutableStateOf<String?>(null) }
    var showServerDialog by rememberSaveable { mutableStateOf(false) }

    val groupNames = state.groups.map { it.displayName() }
    val fieldNames = state.fields.map { it.displayName() }
    val languages = listOf("system" to stringResource(R.string.language_system), "en" to "English", "ru" to "Русский")
    val account = state.account

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.settings)) }, navigationIcon = { BackButton(onBack) }) }
    ) { padding ->
        // draw the list once, when everything is loaded, so it doesn't change size while you look at it
        if (!state.loaded) return@Scaffold

        // one list for everything: no nested scrolling
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {

            item(key = "h_account") { SectionHeader(stringResource(R.string.account)) }
            item(key = "account") {
                ListItem(
                    modifier = Modifier.clickable(onClick = onAccountClick),
                    leadingContent = { Icon(Icons.Outlined.AccountCircle, null) },
                    headlineContent = { Text(account?.displayName ?: stringResource(R.string.guest)) },
                    supportingContent = { Text(account?.email ?: stringResource(R.string.guest_short_info)) }
                )
            }

            item(key = "h_theme") { SectionHeader(stringResource(R.string.theme)) }
            items(ThemeMode.entries, key = { "theme_${it.name}" }) { mode ->
                RadioRow(
                    label = stringResource(
                        when (mode) {
                            ThemeMode.SYSTEM -> R.string.theme_system
                            ThemeMode.LIGHT -> R.string.theme_light
                            ThemeMode.DARK -> R.string.theme_dark
                        }
                    ),
                    selected = state.theme == mode,
                    onClick = { viewModel.setTheme(mode) }
                )
            }

            item(key = "h_language") { SectionHeader(stringResource(R.string.language)) }
            items(languages, key = { "lang_${it.first}" }) { (code, label) ->
                RadioRow(label, state.language == code) {
                    if (state.language != code) {
                        viewModel.setLanguage(code)
                        activity?.recreate()
                    }
                }
            }

            if (account != null) {
                item(key = "h_sync") { SectionHeader(stringResource(R.string.backup_section)) }
                if (account.syncEnabled) {
                    items(SyncMode.entries, key = { "mode_${it.name}" }) { mode ->
                        RadioRow(
                            label = stringResource(if (mode == SyncMode.ALWAYS) R.string.sync_mode_always else R.string.sync_mode_manual),
                            hint = stringResource(if (mode == SyncMode.ALWAYS) R.string.sync_mode_always_hint else R.string.sync_mode_manual_hint),
                            selected = account.syncMode == mode,
                            onClick = { viewModel.setSyncMode(mode) }
                        )
                    }
                    item(key = "server_data") {
                        ListItem(
                            modifier = Modifier.clickable(onClick = onServerDataClick),
                            leadingContent = { Icon(Icons.Outlined.CloudQueue, null) },
                            headlineContent = { Text(stringResource(R.string.server_data)) },
                            supportingContent = { Text(stringResource(R.string.server_data_hint)) }
                        )
                    }
                } else {
                    item(key = "sync_off") {
                        ListItem(
                            modifier = Modifier.clickable(onClick = onAccountClick),
                            leadingContent = { Icon(Icons.Outlined.CloudQueue, null) },
                            headlineContent = { Text(stringResource(R.string.sync_switch)) },
                            supportingContent = { Text(stringResource(R.string.sync_switch_off)) }
                        )
                    }
                }
                item(key = "server_address") {
                    ListItem(
                        modifier = Modifier.clickable { showServerDialog = true },
                        leadingContent = { Icon(Icons.Outlined.Dns, null) },
                        headlineContent = { Text(stringResource(R.string.server_address)) },
                        supportingContent = { Text(state.serverUrl) }
                    )
                }
            }

            item(key = "h_groups") { SectionHeader(stringResource(R.string.groups)) }
            items(state.groups, key = { "g" + it.id }) { group ->
                ListItem(
                    headlineContent = { Text(group.displayName()) },
                    trailingContent = {
                        if (!group.isDefault) Row {
                            IconButton(onClick = { renameGroupId = group.id }) { Icon(Icons.Outlined.Edit, stringResource(R.string.rename)) }
                            IconButton(onClick = { deleteGroupId = group.id }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                        }
                    }
                )
            }
            item(key = "add_group") { AddRow(stringResource(R.string.new_group)) { showAddGroup = true } }

            item(key = "h_fields") { SectionHeader(stringResource(R.string.section_custom_fields)) }
            items(state.fields, key = { "f" + it.id }) { field ->
                ListItem(
                    headlineContent = { Text(field.displayName()) },
                    supportingContent = { Text(typeLabel(field.type)) },
                    trailingContent = {
                        Row {
                            IconButton(onClick = { renameFieldId = field.id }) { Icon(Icons.Outlined.Edit, stringResource(R.string.rename)) }
                            if (field.deletable) {
                                IconButton(onClick = { deleteFieldId = field.id }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                            }
                        }
                    }
                )
            }
            item(key = "add_field") { AddRow(stringResource(R.string.new_field)) { showAddField = true } }

            item(key = "history") {
                ListItem(
                    modifier = Modifier.padding(top = 16.dp).clickable(onClick = onHistoryClick),
                    leadingContent = { Icon(Icons.Outlined.History, null) },
                    headlineContent = { Text(stringResource(R.string.history)) },
                    supportingContent = { Text(stringResource(R.string.history_hint)) }
                )
            }
            item(key = "bottom_space") { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showServerDialog) {
        ServerAddressDialog(state.serverUrl, onDismiss = { showServerDialog = false }, onConfirm = viewModel::setServerUrl)
    }
    if (showAddGroup) {
        NameDialog(
            title = stringResource(R.string.new_group), label = stringResource(R.string.group_name),
            confirmText = stringResource(R.string.create), existingNames = groupNames,
            onDismiss = { showAddGroup = false }, onConfirm = viewModel::addGroup
        )
    }
    state.groups.find { it.id == renameGroupId }?.let { group ->
        NameDialog(
            title = stringResource(R.string.rename_group), label = stringResource(R.string.group_name),
            confirmText = stringResource(R.string.save), existingNames = groupNames, initial = group.name,
            onDismiss = { renameGroupId = null }, onConfirm = { viewModel.renameGroup(group, it) }
        )
    }
    state.groups.find { it.id == deleteGroupId }?.let { group ->
        ConfirmDialog(
            title = stringResource(R.string.delete_group_title, group.name),
            text = stringResource(R.string.delete_group_text),
            confirmText = stringResource(R.string.delete), destructive = true,
            onDismiss = { deleteGroupId = null },
            onConfirm = { viewModel.deleteGroup(group); deleteGroupId = null }
        )
    }
    if (showAddField) {
        var type by rememberSaveable { mutableStateOf(FieldType.TEXT) }
        NameDialog(
            title = stringResource(R.string.new_field), label = stringResource(R.string.field_name),
            confirmText = stringResource(R.string.create), existingNames = fieldNames,
            onDismiss = { showAddField = false }, onConfirm = { viewModel.addField(it, type) }
        ) {
            Text(stringResource(R.string.field_type), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
            FieldType.entries.forEach { t ->
                Row(
                    Modifier.fillMaxWidth().selectable(selected = type == t, onClick = { type = t }, role = Role.RadioButton),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    RadioButton(selected = type == t, onClick = null)
                    Text(typeLabel(t), Modifier.padding(start = 8.dp))
                }
            }
        }
    }
    state.fields.find { it.id == renameFieldId }?.let { field ->
        val name = field.displayName()
        NameDialog(
            title = stringResource(R.string.rename_field), label = stringResource(R.string.field_name),
            confirmText = stringResource(R.string.save), existingNames = fieldNames, initial = name,
            onDismiss = { renameFieldId = null }, onConfirm = { viewModel.renameField(field, it) }
        )
    }
    state.fields.find { it.id == deleteFieldId }?.let { field ->
        val name = field.displayName()
        ConfirmDialog(
            title = stringResource(R.string.delete_field_title, name),
            text = stringResource(R.string.delete_field_text),
            confirmText = stringResource(R.string.delete), destructive = true,
            onDismiss = { deleteFieldId = null },
            onConfirm = { viewModel.deleteField(field, name); deleteFieldId = null }
        )
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, hint: String? = null, onClick: () -> Unit) {
    ListItem(
        modifier = Modifier.selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        headlineContent = { Text(label) },
        supportingContent = if (hint != null) ({ Text(hint) }) else null
    )
}

@Composable
private fun AddRow(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.padding(horizontal = 8.dp)) {
        Icon(Icons.Filled.Add, null)
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

@Composable
private fun typeLabel(type: FieldType): String = when (type) {
    FieldType.TEXT -> stringResource(R.string.type_text)
}

@Composable
private fun ServerAddressDialog(initial: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var url by rememberSaveable { mutableStateOf(initial) }
    val valid = runCatching {
        val uri = URI(url.trim())
        (uri.scheme == "http" || uri.scheme == "https") && !uri.host.isNullOrBlank()
    }.getOrDefault(false)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.server_address)) },
        text = {
            Column {
                OutlinedTextField(
                    value = url, onValueChange = { url = it }, singleLine = true, isError = !valid,
                    supportingText = if (!valid) ({ Text(stringResource(R.string.error_url)) }) else null
                )
                TextButton(onClick = { url = com.example.profiles.data.Prefs.DEFAULT_SERVER_URL }) {
                    Text(stringResource(R.string.reset_default))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(url); onDismiss() }, enabled = valid) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } }
    )
}