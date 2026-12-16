package com.example.profiles.ui.edit

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.profiles.ProfilesApp
import com.example.profiles.R
import com.example.profiles.data.PhotoStorage
import com.example.profiles.data.ProfilesRepository
import com.example.profiles.domain.BuiltIn
import com.example.profiles.domain.FieldDef
import com.example.profiles.domain.FieldType
import com.example.profiles.domain.Group
import com.example.profiles.domain.Person
import com.example.profiles.domain.newId
import com.example.profiles.notifications.BirthdayWorker
import com.example.profiles.utils.Messenger
import com.example.profiles.utils.UiMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

data class EditForm(
    val firstName: String = "",
    val surname: String = "",
    val birthDate: LocalDate? = null,
    val groupId: String = BuiltIn.NO_GROUP_ID,
    val met: String = "",
    val subtitle: String = "",
    val phone: String = "",
    val telegram: String = "",
    val instagram: String = "",
    val otherMedia: String = "",
    val photo: String? = null,
    val values: Map<String, String> = emptyMap()
)

/** Validation errors as string resources; null = valid. */
data class FormErrors(val firstName: Int? = null, val birthDate: Int? = null, val phone: Int? = null) {
    val any get() = firstName != null || birthDate != null || phone != null
}

data class EditUiState(
    val loaded: Boolean = false,
    val isNew: Boolean = true,
    val originalName: String = "",
    val form: EditForm = EditForm(),
    val errors: FormErrors = FormErrors(),
    val showErrors: Boolean = false,
    val saving: Boolean = false,
    val groups: List<Group> = emptyList(),
    val fields: List<FieldDef> = emptyList()
)

class EditViewModel(
    savedState: SavedStateHandle,
    private val repo: ProfilesRepository,
    private val photos: PhotoStorage,
    private val messenger: Messenger,
    private val onDataChanged: () -> Unit
) : ViewModel() {

    private val id: String? = savedState["id"]
    private val form = MutableStateFlow(EditForm())
    private val meta = MutableStateFlow(EditUiState(isNew = id == null))

    val state: StateFlow<EditUiState> = combine(meta, form, repo.observeGroups(), repo.observeFields()) { m, f, groups, fields ->
        m.copy(form = f, errors = validate(f), groups = groups, fields = fields)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), meta.value)

    init {
        viewModelScope.launch {
            val person = id?.let { repo.getPerson(it) }
            if (person != null) {
                form.value = EditForm(
                    person.firstName, person.surname, person.birthDate, person.groupId, person.met, person.subtitle,
                    person.phone, person.telegram, person.instagram, person.otherMedia, person.photo, person.values
                )
            }
            meta.update { it.copy(loaded = true, originalName = person?.fullName.orEmpty()) }
        }
    }

    fun update(change: (EditForm) -> EditForm) = form.update(change)

    fun setValue(fieldId: String, value: String) = form.update { it.copy(values = it.values + (fieldId to value)) }

    fun onPhotoPicked(context: Context, uri: Uri) {
        viewModelScope.launch {
            val hash = photos.save(context.applicationContext, uri)
            if (hash != null) form.update { it.copy(photo = hash) }
            else messenger.show(UiMessage(R.string.msg_photo_failed))
        }
    }

    fun removePhoto() = form.update { it.copy(photo = null) }

    /** Creates a group from the edit screen and selects it for this person. */
    fun addGroup(name: String) {
        viewModelScope.launch {
            val group = repo.addGroup(name)
            form.update { it.copy(groupId = group.id) }
            messenger.show(UiMessage(R.string.msg_group_created, listOf(group.name)))
        }
    }

    /** Creates a custom field; it appears in the form right away. */
    fun addField(name: String) {
        viewModelScope.launch {
            val field = repo.addField(name, FieldType.TEXT)
            messenger.show(UiMessage(R.string.msg_field_created, listOf(field.name)))
        }
    }

    fun save(onDone: () -> Unit) {
        val f = form.value
        if (validate(f).any) {
            meta.update { it.copy(showErrors = true) }
            return
        }
        meta.update { it.copy(saving = true) }
        viewModelScope.launch {
            val person = Person(
                id = id ?: newId(),
                firstName = f.firstName.trim(),
                surname = f.surname.trim(),
                birthDate = f.birthDate!!,
                groupId = f.groupId,
                met = f.met, subtitle = f.subtitle,
                phone = f.phone, telegram = f.telegram, instagram = f.instagram, otherMedia = f.otherMedia,
                photo = f.photo,
                values = f.values.filterValues { it.isNotBlank() }
            )
            repo.savePerson(person)
            onDataChanged()
            messenger.show(
                UiMessage(if (id == null) R.string.msg_person_created else R.string.msg_person_saved, listOf(person.fullName))
            )
            onDone()
        }
    }

    private fun validate(f: EditForm) = FormErrors(
        firstName = if (f.firstName.isBlank()) R.string.error_required else null,
        birthDate = when {
            f.birthDate == null -> R.string.error_required
            f.birthDate.isAfter(LocalDate.now()) -> R.string.error_future_date
            else -> null
        },
        phone = if (f.phone.isNotBlank() && !PHONE.matches(f.phone.trim())) R.string.error_phone else null
    )

    companion object {
        private val PHONE = Regex("^\\+?[0-9 ()\\-]{5,20}$")

        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as ProfilesApp
                EditViewModel(
                    createSavedStateHandle(), app.current.repository, app.photos, app.messenger,
                    onDataChanged = { BirthdayWorker.runNow(app) }
                )
            }
        }
    }
}