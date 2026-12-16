package com.example.profiles.ui.main

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.GroupOff
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.profiles.R
import com.example.profiles.domain.Birthdays
import com.example.profiles.notifications.NotificationHelper
import com.example.profiles.ui.components.Avatar
import com.example.profiles.ui.components.EmptyState
import com.example.profiles.ui.components.NameDialog
import com.example.profiles.ui.components.SyncButton
import com.example.profiles.ui.components.displayName

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    onPersonClick: (String) -> Unit,
    onAddClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onNotificationsClick: () -> Unit,
    onAccountClick: () -> Unit,
    viewModel: MainViewModel = viewModel(factory = MainViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val syncState by viewModel.syncState.collectAsStateWithLifecycle()
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var showNewGroup by rememberSaveable { mutableStateOf(false) }

    // ask for the notification permission once (Android 13+); reminders still go to the history without it
    val context = LocalContext.current
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33 && !NotificationHelper.hasPermission(context)) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onNotificationsClick) {
                        Icon(Icons.Outlined.Notifications, stringResource(R.string.notifications))
                    }
                },
                title = {
                    if (searchOpen) SearchField(state.query, viewModel::onQueryChange)
                    else Text(stringResource(R.string.app_name))
                },
                actions = {
                    if (searchOpen) {
                        IconButton(onClick = { searchOpen = false; viewModel.onQueryChange("") }) {
                            Icon(Icons.Filled.Close, stringResource(R.string.close_search))
                        }
                    } else {
                        IconButton(onClick = { searchOpen = true }) {
                            Icon(Icons.Filled.Search, stringResource(R.string.search))
                        }
                    }
                    SyncButton(syncState, onSync = viewModel::onSyncClick, onOpenAccount = onAccountClick)
                    IconButton(onClick = onSettingsClick) {
                        Icon(Icons.Outlined.Settings, stringResource(R.string.settings))
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddClick) { Icon(Icons.Filled.Add, stringResource(R.string.add_person)) }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            GroupTabs(state, viewModel::onGroupSelected, onAddGroup = { showNewGroup = true })
            when {
                !state.loaded -> Unit
                state.people.isNotEmpty() -> LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                    items(state.people, key = { it.person.id }) { item ->
                        PersonRow(item, onClick = { onPersonClick(item.person.id) })
                    }
                }
                state.query.isNotBlank() -> EmptyState(
                    icon = Icons.Outlined.SearchOff,
                    title = stringResource(R.string.no_results),
                    hint = stringResource(R.string.no_results_hint, state.query.trim()),
                    actionLabel = stringResource(R.string.clear_search),
                    onAction = { viewModel.onQueryChange("") }
                )
                state.selectedGroupId != null -> EmptyState(
                    icon = Icons.Outlined.GroupOff,
                    title = stringResource(R.string.group_empty),
                    hint = stringResource(R.string.group_empty_hint)
                )
                else -> EmptyState(
                    icon = Icons.Outlined.Group,
                    title = stringResource(R.string.no_profiles),
                    hint = stringResource(R.string.no_profiles_hint)
                )
            }
        }
    }

    if (showNewGroup) {
        NameDialog(
            title = stringResource(R.string.new_group),
            label = stringResource(R.string.group_name),
            confirmText = stringResource(R.string.create),
            existingNames = state.groups.map { it.name },
            onDismiss = { showNewGroup = false },
            onConfirm = viewModel::addGroup
        )
    }
}

@Composable
private fun SearchField(query: String, onQueryChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.search_hint)) },
        singleLine = true,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus)
    )
}

/** All · user groups · No group (last) · "+" */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupTabs(state: MainUiState, onSelect: (String?) -> Unit, onAddGroup: () -> Unit) {
    val selectedIndex = state.groups.indexOfFirst { it.id == state.selectedGroupId } + 1
    PrimaryScrollableTabRow(selectedTabIndex = selectedIndex, edgePadding = 0.dp) {
        Tab(
            selected = state.selectedGroupId == null,
            onClick = { onSelect(null) },
            text = { Text(stringResource(R.string.all_groups)) }
        )
        state.groups.forEach { group ->
            Tab(
                selected = group.id == state.selectedGroupId,
                onClick = { onSelect(group.id) },
                text = { Text(group.displayName()) }
            )
        }
        Tab(selected = false, onClick = onAddGroup, icon = { Icon(Icons.Filled.Add, stringResource(R.string.new_group)) })
    }
}

/** Minimal row: photo, name, subtitle · group, age. */
@Composable
private fun PersonRow(item: PersonItem, onClick: () -> Unit) {
    val p = item.person
    val supporting = listOfNotNull(p.subtitle.takeIf { it.isNotBlank() }, item.group?.displayName()).joinToString(" · ")
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = { Avatar(p.photo) },
        headlineContent = { Text(p.fullName) },
        supportingContent = { Text(supporting) },
        trailingContent = {
            val age = Birthdays.ageOf(p.birthDate)
            Text(pluralStringResource(R.plurals.age_years, age, age), style = MaterialTheme.typography.titleMedium)
        }
    )
}
