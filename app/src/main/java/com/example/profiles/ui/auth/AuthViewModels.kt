package com.example.profiles.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.profiles.MergeRequest
import com.example.profiles.ProfilesApp
import com.example.profiles.data.AuthError
import com.example.profiles.data.AuthOutcome
import com.example.profiles.data.Session
import com.example.profiles.domain.DataSet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

const val MIN_PASSWORD = 8
private val EMAIL = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")
fun isValidEmail(email: String) = EMAIL.matches(email.trim())

/** The guest's data, if the guest made anything (otherwise there is nothing to keep). */
private suspend fun ProfilesApp.guestData(): DataSet? {
    val session = data.value ?: return null
    if (session.session != Session.Guest) return null
    return session.repository.readAll().takeUnless { it.isEffectivelyEmpty() }
}

class WelcomeViewModel(private val app: ProfilesApp) : ViewModel() {
    fun continueAsGuest() = app.switchTo(Session.Guest)

    companion object {
        val Factory = viewModelFactory { initializer { WelcomeViewModel(this[APPLICATION_KEY] as ProfilesApp) } }
    }
}

// ---------------- sign up ----------------

enum class SignUpStage { FORM, ASK_SYNC, WORKING }

data class SignUpUiState(
    val name: String = "",
    val email: String = "",
    val password: String = "",
    val confirm: String = "",
    val showErrors: Boolean = false,
    val stage: SignUpStage = SignUpStage.FORM,
    val error: AuthError? = null
) {
    val nameError get() = name.isBlank()
    val emailError get() = !isValidEmail(email)
    val passwordError get() = password.length < MIN_PASSWORD
    val confirmError get() = confirm != password
    val valid get() = !nameError && !emailError && !passwordError && !confirmError
}

/**
 * Sign-up works offline: the account is created on the phone. Then "Back up to the cloud?":
 * yes registers it on the server (needs internet), no keeps it on this phone only.
 * A guest's data moves into the new account.
 */
class SignUpViewModel(private val app: ProfilesApp) : ViewModel() {

    private val _state = MutableStateFlow(SignUpUiState())
    val state: StateFlow<SignUpUiState> = _state.asStateFlow()

    fun update(change: (SignUpUiState) -> SignUpUiState) = _state.update { change(it).copy(error = null) }

    fun submit() {
        val s = _state.value
        if (!s.valid) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        viewModelScope.launch {
            if (app.auth.emailUsedOnPhone(s.email)) _state.update { it.copy(error = AuthError.EmailTakenOnPhone) }
            else _state.update { it.copy(stage = SignUpStage.ASK_SYNC) }
        }
    }

    fun chooseSync(backup: Boolean) {
        val s = _state.value
        _state.update { it.copy(stage = SignUpStage.WORKING, error = null) }
        viewModelScope.launch {
            val token = if (backup) {
                when (val r = app.auth.register(s.name, s.email, s.password)) {
                    is AuthOutcome.Ok -> r.value
                    is AuthOutcome.Failed -> {
                        _state.update { it.copy(stage = SignUpStage.ASK_SYNC, error = r.error) }
                        return@launch
                    }
                }
            } else null

            when (val created = app.auth.createAccount(s.name, s.email, s.password, token)) {
                is AuthOutcome.Failed -> _state.update { it.copy(stage = SignUpStage.FORM, error = created.error) }
                is AuthOutcome.Ok -> finish(created.value, uploads = token != null)
            }
        }
    }

    fun dismissSyncDialog() = _state.update { it.copy(stage = SignUpStage.FORM, error = null) }

    private suspend fun finish(accountId: Long, uploads: Boolean) {
        val guest = app.guestData()
        app.appScope.launch {
            app.switchTo(Session.Account(accountId), deleteOldGuest = true)
            val session = app.current
            guest?.let { session.repository.replaceAll(it, historyEntry = false) }
            if (uploads) {
                app.accounts.edit(accountId) { it.copy(needsInitialUpload = true) }
                session.syncManager?.requestSync()
            }
        }
    }

    companion object {
        val Factory = viewModelFactory { initializer { SignUpViewModel(this[APPLICATION_KEY] as ProfilesApp) } }
    }
}

// ---------------- sign in ----------------

enum class SignInDialog { ADD_GUEST_DATA, CONFIRM_LOSE_GUEST_DATA }

data class SignInUiState(
    val email: String = "",
    val password: String = "",
    val showErrors: Boolean = false,
    val working: Boolean = false,
    val error: AuthError? = null,
    val dialog: SignInDialog? = null
) {
    val emailError get() = !isValidEmail(email)
    val passwordError get() = password.isEmpty()
}

/**
 * Accounts already on this phone sign in offline; a new one needs the server once.
 * A guest with data is asked whether to add it to the account (then the Merge screen opens).
 */
class SignInViewModel(private val app: ProfilesApp) : ViewModel() {

    private val _state = MutableStateFlow(SignInUiState())
    val state: StateFlow<SignInUiState> = _state.asStateFlow()

    private var accountId: Long? = null
    private var guest: DataSet? = null

    fun update(change: (SignInUiState) -> SignInUiState) = _state.update { change(it).copy(error = null) }

    fun submit() {
        val s = _state.value
        if (s.emailError || s.passwordError) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        _state.update { it.copy(working = true, error = null) }
        viewModelScope.launch {
            when (val r = app.auth.signIn(s.email, s.password)) {
                is AuthOutcome.Failed -> _state.update { it.copy(working = false, error = r.error) }
                is AuthOutcome.Ok -> {
                    accountId = r.value.accountId
                    guest = app.guestData()
                    if (guest != null) _state.update { it.copy(working = false, dialog = SignInDialog.ADD_GUEST_DATA) }
                    else finish(withGuestData = false)
                }
            }
        }
    }

    /** "Add your data to the account?" */
    fun answerAddGuestData(add: Boolean) {
        if (add) finish(withGuestData = true)
        else _state.update { it.copy(dialog = SignInDialog.CONFIRM_LOSE_GUEST_DATA) }
    }

    fun confirmLoseGuestData() = finish(withGuestData = false)

    fun dismissDialog() = _state.update { it.copy(dialog = null) }

    private fun finish(withGuestData: Boolean) {
        val id = accountId ?: return
        val local = guest
        if (withGuestData && local != null) {
            app.pendingMerge = MergeRequest(
                local = local,
                loadTarget = {
                    val session = app.current
                    session.syncManager?.syncNow()        // newest data from the server, if reachable
                    session.repository.readAll()
                },
                apply = { result -> app.current.repository.applyMerge(result.data, result.ops) }
            )
        }
        app.switchTo(Session.Account(id), deleteOldGuest = true)
    }

    companion object {
        val Factory = viewModelFactory { initializer { SignInViewModel(this[APPLICATION_KEY] as ProfilesApp) } }
    }
}
