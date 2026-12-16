package com.example.profiles.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.profiles.R
import com.example.profiles.data.AuthError
import com.example.profiles.ui.components.BackButton
import com.example.profiles.ui.components.ConfirmDialog
import com.example.profiles.ui.components.PasswordField

@Composable
fun authErrorText(error: AuthError): String = when (error) {
    AuthError.EmailTakenOnPhone -> stringResource(R.string.auth_error_email_taken_phone)
    AuthError.EmailTakenOnServer -> stringResource(R.string.auth_error_email_taken_server)
    AuthError.WrongCredentials -> stringResource(R.string.auth_error_wrong_credentials)
    AuthError.ServerUnreachable -> stringResource(R.string.auth_error_unreachable)
    AuthError.FirstSignInNeedsServer -> stringResource(R.string.auth_error_needs_server)
    is AuthError.Server -> stringResource(R.string.auth_error_server, error.code, error.message.orEmpty())
    is AuthError.Unexpected -> stringResource(R.string.auth_error_unexpected, error.message.orEmpty())
}

/** First screen when nobody is signed in. */
@Composable
fun WelcomeScreen(
    onSignUp: () -> Unit,
    onSignIn: () -> Unit,
    viewModel: WelcomeViewModel = viewModel(factory = WelcomeViewModel.Factory)
) {
    Scaffold { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(Icons.Outlined.Groups, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(16.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.welcome_tagline), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(32.dp))
            Button(onClick = onSignUp, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sign_up)) }
            OutlinedButton(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sign_in)) }
            TextButton(onClick = viewModel::continueAsGuest, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.continue_as_guest))
            }
            Text(
                stringResource(R.string.guest_hint), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthScaffold(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Scaffold(topBar = { TopAppBar(title = { Text(title) }, navigationIcon = { BackButton(onBack) }) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) { content() }
    }
}

@Composable
private fun EmailField(value: String, error: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = true,
        label = { Text(stringResource(R.string.email)) },
        isError = error,
        supportingText = if (error) ({ Text(stringResource(R.string.error_email_invalid)) }) else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun ErrorText(error: AuthError?) {
    if (error != null) Text(authErrorText(error), color = MaterialTheme.colorScheme.error)
}

@Composable
fun SignUpScreen(
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    viewModel: SignUpViewModel = viewModel(factory = SignUpViewModel.Factory)
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val show = s.showErrors

    AuthScaffold(stringResource(R.string.sign_up), onBack) {
        Text(stringResource(R.string.sign_up_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = s.name, onValueChange = { v -> viewModel.update { it.copy(name = v) } }, singleLine = true,
            label = { Text(stringResource(R.string.display_name)) },
            isError = show && s.nameError,
            supportingText = if (show && s.nameError) ({ Text(stringResource(R.string.error_required)) }) else null,
            modifier = Modifier.fillMaxWidth()
        )
        EmailField(s.email, show && s.emailError) { v -> viewModel.update { it.copy(email = v) } }
        PasswordField(
            s.password, { v -> viewModel.update { it.copy(password = v) } }, stringResource(R.string.password),
            Modifier.fillMaxWidth(),
            error = if (show && s.passwordError) stringResource(R.string.error_password_short, MIN_PASSWORD) else null
        )
        PasswordField(
            s.confirm, { v -> viewModel.update { it.copy(confirm = v) } }, stringResource(R.string.confirm_password),
            Modifier.fillMaxWidth(),
            error = if (show && s.confirmError) stringResource(R.string.error_passwords_differ) else null
        )
        if (s.stage == SignUpStage.FORM) ErrorText(s.error)
        Button(onClick = viewModel::submit, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.sign_up)) }
        TextButton(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.have_account)) }
    }

    if (s.stage != SignUpStage.FORM) {
        val working = s.stage == SignUpStage.WORKING
        AlertDialog(
            onDismissRequest = { if (!working) viewModel.dismissSyncDialog() },
            title = { Text(stringResource(R.string.sync_dialog_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.sync_dialog_text))
                    s.error?.let { Spacer(Modifier.height(8.dp)); Text(authErrorText(it), color = MaterialTheme.colorScheme.error) }
                    if (working) CircularProgressIndicator(Modifier.padding(top = 16.dp).align(Alignment.CenterHorizontally))
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.chooseSync(true) }, enabled = !working) {
                    Text(stringResource(if (s.error == null) R.string.sync_dialog_yes else R.string.sync_dialog_retry))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.chooseSync(false) }, enabled = !working) {
                    Text(stringResource(R.string.sync_dialog_no))
                }
            }
        )
    }
}

@Composable
fun SignInScreen(
    onBack: () -> Unit,
    onSignUp: () -> Unit,
    viewModel: SignInViewModel = viewModel(factory = SignInViewModel.Factory)
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val show = s.showErrors

    AuthScaffold(stringResource(R.string.sign_in), onBack) {
        Text(stringResource(R.string.sign_in_hint), color = MaterialTheme.colorScheme.onSurfaceVariant)
        EmailField(s.email, show && s.emailError) { v -> viewModel.update { it.copy(email = v) } }
        PasswordField(
            s.password, { v -> viewModel.update { it.copy(password = v) } }, stringResource(R.string.password),
            Modifier.fillMaxWidth(),
            error = if (show && s.passwordError) stringResource(R.string.error_required) else null
        )
        ErrorText(s.error)
        Button(onClick = viewModel::submit, enabled = !s.working, modifier = Modifier.fillMaxWidth()) {
            if (s.working) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Text(stringResource(R.string.sign_in))
        }
        TextButton(onClick = onSignUp, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.no_account)) }
    }

    when (s.dialog) {
        SignInDialog.ADD_GUEST_DATA -> ConfirmDialog(
            title = stringResource(R.string.guest_merge_title),
            text = stringResource(R.string.guest_merge_text),
            confirmText = stringResource(R.string.guest_merge_yes),
            dismissText = stringResource(R.string.guest_merge_no),
            onDismiss = viewModel::dismissDialog,
            onDismissButton = { viewModel.answerAddGuestData(false) },
            onConfirm = { viewModel.answerAddGuestData(true) }
        )
        SignInDialog.CONFIRM_LOSE_GUEST_DATA -> ConfirmDialog(
            title = stringResource(R.string.guest_lose_title),
            text = stringResource(R.string.guest_lose_text),
            confirmText = stringResource(R.string.guest_lose_confirm),
            destructive = true,
            onDismiss = viewModel::dismissDialog,
            onConfirm = viewModel::confirmLoseGuestData
        )
        null -> Unit
    }
}
