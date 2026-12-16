package com.example.profiles.ui.profile

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PersonOff
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.profiles.R
import com.example.profiles.domain.Birthdays
import com.example.profiles.domain.Person
import com.example.profiles.ui.components.Avatar
import com.example.profiles.ui.components.BackButton
import com.example.profiles.ui.components.ConfirmDialog
import com.example.profiles.ui.components.EmptyState
import com.example.profiles.ui.components.SectionHeader
import com.example.profiles.ui.components.displayName
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    viewModel: ProfileViewModel = viewModel(factory = ProfileViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    val person = state.person

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(person?.fullName.orEmpty()) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    if (person != null) {
                        IconButton(onClick = { onEdit(person.id) }) { Icon(Icons.Outlined.Edit, stringResource(R.string.edit)) }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Outlined.Delete, stringResource(R.string.delete)) }
                    }
                }
            )
        }
    ) { padding ->
        when {
            !state.loaded -> Unit
            person == null -> EmptyState(
                icon = Icons.Outlined.PersonOff,
                title = stringResource(R.string.person_not_found),
                modifier = Modifier.padding(padding),
                actionLabel = stringResource(R.string.back),
                onAction = onBack
            )
            else -> ProfileContent(person, state, Modifier.padding(padding))
        }
    }

    if (confirmDelete && person != null) {
        ConfirmDialog(
            title = stringResource(R.string.delete_person_title, person.fullName),
            text = stringResource(R.string.delete_person_text),
            confirmText = stringResource(R.string.delete),
            destructive = true,
            onDismiss = { confirmDelete = false },
            onConfirm = { confirmDelete = false; viewModel.delete(onDeleted = onBack) }
        )
    }
}

@Composable
private fun ProfileContent(p: Person, state: ProfileUiState, modifier: Modifier) {
    val context = LocalContext.current
    val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)
    val age = Birthdays.ageOf(p.birthDate)
    val daysLeft = Birthdays.daysUntil(p.birthDate)

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(p.photo, size = 112.dp)
            Spacer(Modifier.height(12.dp))
            Text(p.fullName, style = MaterialTheme.typography.headlineSmall)
            if (p.subtitle.isNotBlank()) {
                Text(p.subtitle, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        SectionHeader(stringResource(R.string.section_main))
        Info(stringResource(R.string.birth_date), p.birthDate.format(dateFormat))
        Info(stringResource(R.string.age), pluralStringResource(R.plurals.age_years, age, age))
        Info(
            stringResource(R.string.next_birthday),
            if (daysLeft == 0) stringResource(R.string.birthday_today)
            else pluralStringResource(R.plurals.days_left, daysLeft, daysLeft)
        )
        Info(stringResource(R.string.group), state.group?.displayName() ?: stringResource(R.string.no_group))

        SectionHeader(stringResource(R.string.section_met))
        Info(null, p.met.ifBlank { "—" })

        SectionHeader(stringResource(R.string.section_subtitle))
        Info(null, p.subtitle.ifBlank { "—" })

        SectionHeader(stringResource(R.string.section_contacts))
        val contacts = listOf(
            Triple(R.string.phone, p.phone, Icons.Outlined.Call),
            Triple(R.string.telegram, p.telegram, Icons.AutoMirrored.Outlined.OpenInNew),
            Triple(R.string.instagram, p.instagram, Icons.AutoMirrored.Outlined.OpenInNew),
            Triple(R.string.other_media, p.otherMedia, Icons.AutoMirrored.Outlined.OpenInNew)
        ).filter { it.second.isNotBlank() }
        if (contacts.isEmpty()) Info(null, stringResource(R.string.no_contacts))
        contacts.forEach { (label, value, icon) ->
            Info(stringResource(label), value, icon) { openContact(context, label, value) }
        }

        SectionHeader(stringResource(R.string.section_custom_fields))
        val filled = state.fields.filter { !p.values[it.id].isNullOrBlank() }
        if (filled.isEmpty()) Info(null, stringResource(R.string.no_custom_values))
        filled.forEach { def -> Info(def.displayName(), p.values.getValue(def.id)) }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Info(label: String?, value: String, actionIcon: ImageVector? = null, onAction: (() -> Unit)? = null) {
    ListItem(
        overlineContent = if (label != null) ({ Text(label) }) else null,
        headlineContent = { Text(value) },
        trailingContent = if (actionIcon != null && onAction != null) ({
            IconButton(onClick = onAction) { Icon(actionIcon, contentDescription = label) }
        }) else null
    )
}

/** Phone opens the dialer; Telegram and Instagram open the account; other media opens the link. */
private fun openContact(context: Context, label: Int, value: String) {
    val handle = value.trim().removePrefix("@")
    val intent = when (label) {
        R.string.phone -> Intent(Intent.ACTION_DIAL, "tel:${value.filter { it.isDigit() || it == '+' }}".toUri())
        R.string.telegram -> Intent(Intent.ACTION_VIEW, (if (handle.startsWith("http")) handle else "https://t.me/$handle").toUri())
        R.string.instagram -> Intent(Intent.ACTION_VIEW, (if (handle.startsWith("http")) handle else "https://instagram.com/$handle").toUri())
        else -> Intent(Intent.ACTION_VIEW, (if (value.contains("://")) value.trim() else "https://${value.trim()}").toUri())
    }
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // no app can open it
    }
}
