package com.example.profiles.ui.edit

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.profiles.R
import com.example.profiles.ui.components.Avatar
import com.example.profiles.ui.components.BackButton
import com.example.profiles.ui.components.LoadingBox
import com.example.profiles.ui.components.NameDialog
import com.example.profiles.ui.components.SectionHeader
import com.example.profiles.ui.components.displayName
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditScreen(
    onDone: () -> Unit,
    viewModel: EditViewModel = viewModel(factory = EditViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { viewModel.onPhotoPicked(context, it) }
    }
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showNewGroup by rememberSaveable { mutableStateOf(false) }
    var showNewField by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (state.isNew) stringResource(R.string.new_person) else state.originalName)
                },
                navigationIcon = { BackButton(onDone) },
                actions = {
                    TextButton(onClick = { viewModel.save(onDone) }, enabled = state.loaded && !state.saving) {
                        Text(stringResource(R.string.save))
                    }
                }
            )
        }
    ) { padding ->
        if (!state.loaded) {
            LoadingBox(Modifier.padding(padding))
            return@Scaffold
        }
        val f = state.form
        val e = state.errors.takeIf { state.showErrors }

        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            // photo
            Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.clickable {
                    pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Avatar(f.photo, size = 96.dp) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }) { Text(stringResource(if (f.photo == null) R.string.add_photo else R.string.change_photo)) }
                    if (f.photo != null) TextButton(onClick = viewModel::removePhoto) { Text(stringResource(R.string.remove_photo)) }
                }
            }

            SectionHeader(stringResource(R.string.section_main), Modifier.padding(start = 0.dp))
            Field(stringResource(R.string.first_name_required), f.firstName, e?.firstName, capitalize = true) { v ->
                viewModel.update { it.copy(firstName = v) }
            }
            Field(stringResource(R.string.surname), f.surname, capitalize = true) { v -> viewModel.update { it.copy(surname = v) } }
            DateField(f.birthDate, e?.birthDate) { showDatePicker = true }
            GroupPicker(state, onNewGroup = { showNewGroup = true }) { id -> viewModel.update { it.copy(groupId = id) } }

            SectionHeader(stringResource(R.string.section_met), Modifier.padding(start = 0.dp))
            Field(stringResource(R.string.met_hint), f.met, singleLine = false) { v -> viewModel.update { it.copy(met = v) } }

            SectionHeader(stringResource(R.string.section_subtitle), Modifier.padding(start = 0.dp))
            Field(stringResource(R.string.subtitle_hint), f.subtitle) { v -> viewModel.update { it.copy(subtitle = v) } }

            SectionHeader(stringResource(R.string.section_contacts), Modifier.padding(start = 0.dp))
            Field(stringResource(R.string.phone), f.phone, e?.phone, keyboard = KeyboardType.Phone) { v ->
                viewModel.update { it.copy(phone = v) }
            }
            Field(stringResource(R.string.telegram), f.telegram) { v -> viewModel.update { it.copy(telegram = v) } }
            Field(stringResource(R.string.instagram), f.instagram) { v -> viewModel.update { it.copy(instagram = v) } }
            Field(stringResource(R.string.other_media), f.otherMedia, keyboard = KeyboardType.Uri) { v ->
                viewModel.update { it.copy(otherMedia = v) }
            }

            // fields come ordered with Facts last
            SectionHeader(stringResource(R.string.section_custom_fields), Modifier.padding(start = 0.dp))
            state.fields.forEach { def ->
                Field(def.displayName(), f.values[def.id].orEmpty(), singleLine = false) { v -> viewModel.setValue(def.id, v) }
            }
            TextButton(onClick = { showNewField = true }) {
                Icon(Icons.Filled.Add, null)
                Text(stringResource(R.string.new_field), Modifier.padding(start = 8.dp))
            }

            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { viewModel.save(onDone) },
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.save)) }
            Spacer(Modifier.height(24.dp))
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
    if (showNewField) {
        NameDialog(
            title = stringResource(R.string.new_field),
            label = stringResource(R.string.field_name),
            confirmText = stringResource(R.string.create),
            existingNames = state.fields.map { it.name },
            onDismiss = { showNewField = false },
            onConfirm = viewModel::addField
        )
    }

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = state.form.birthDate?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { millis ->
                        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        viewModel.update { it.copy(birthDate = date) }
                    }
                    showDatePicker = false
                }) { Text(stringResource(R.string.ok)) }
            },
            dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text(stringResource(R.string.cancel)) } }
        ) { DatePicker(pickerState) }
    }
}

@Composable
private fun Field(
    label: String,
    value: String,
    error: Int? = null,
    singleLine: Boolean = true,
    capitalize: Boolean = false,
    keyboard: KeyboardType = KeyboardType.Text,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = singleLine,
        isError = error != null,
        supportingText = if (error != null) ({ Text(stringResource(error)) }) else null,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard,
            capitalization = if (capitalize) KeyboardCapitalization.Words else KeyboardCapitalization.Sentences
        ),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    )
}

@Composable
private fun DateField(date: LocalDate?, error: Int?, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        OutlinedTextField(
            value = date?.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)).orEmpty(),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.birth_date_required)) },
            trailingIcon = { Icon(Icons.Outlined.CalendarMonth, null) },
            isError = error != null,
            supportingText = if (error != null) ({ Text(stringResource(error)) }) else null,
            modifier = Modifier.fillMaxWidth()
        )
        Box(Modifier.matchParentSize().clickable(onClick = onClick))
    }
}

@Composable
private fun GroupPicker(state: EditUiState, onNewGroup: () -> Unit, onSelect: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val selected = state.groups.find { it.id == state.form.groupId }
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        OutlinedTextField(
            value = selected?.displayName() ?: stringResource(R.string.no_group),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.group)) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
            modifier = Modifier.fillMaxWidth()
        )
        Box(Modifier.matchParentSize().clickable { expanded = true })
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            state.groups.forEach { g ->
                DropdownMenuItem(text = { Text(g.displayName()) }, onClick = { onSelect(g.id); expanded = false })
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.new_group)) },
                leadingIcon = { Icon(Icons.Filled.Add, null) },
                onClick = { expanded = false; onNewGroup() }
            )
        }
    }
}