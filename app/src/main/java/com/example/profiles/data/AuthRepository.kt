package com.example.profiles.data

import com.example.profiles.data.accounts.AccountEntity
import com.example.profiles.data.accounts.AccountsRepository
import com.example.profiles.data.accounts.PasswordHasher
import com.example.profiles.data.remote.ApiResult
import com.example.profiles.data.remote.AuthResponse
import com.example.profiles.data.remote.LoginRequest
import com.example.profiles.data.remote.RegisterRequest
import com.example.profiles.data.remote.RemoteDataSource

sealed interface AuthError {
    data object EmailTakenOnPhone : AuthError
    data object EmailTakenOnServer : AuthError
    data object WrongCredentials : AuthError
    data object ServerUnreachable : AuthError
    data object FirstSignInNeedsServer : AuthError
    data class Server(val code: Int, val message: String?) : AuthError
    data class Unexpected(val message: String?) : AuthError
}

sealed interface AuthOutcome<out T> {
    data class Ok<T>(val value: T) : AuthOutcome<T>
    data class Failed(val error: AuthError) : AuthOutcome<Nothing>
}

data class SignInResult(val accountId: Long, val isNewOnPhone: Boolean)

private fun ApiResult<*>.toAuthError(): AuthError = when (this) {
    is ApiResult.Unauthorized -> AuthError.WrongCredentials
    is ApiResult.Unreachable -> AuthError.ServerUnreachable
    is ApiResult.HttpError -> if (code == 409) AuthError.EmailTakenOnServer else AuthError.Server(code, message)
    is ApiResult.Failure -> AuthError.Unexpected(error.message)
    is ApiResult.Success -> AuthError.Unexpected(null)
}

/**
 * Sign-up, sign-in and logout.
 * Accounts live on the phone first (works offline). The server is needed only for backup/sync,
 * and for the first sign-in on a phone where the account isn't saved yet.
 */
class AuthRepository(
    private val accounts: AccountsRepository,
    private val remote: RemoteDataSource
) {

    /** Registers the account on the server. Returns the session token. */
    suspend fun register(name: String, email: String, password: String): AuthOutcome<String> =
        when (val r = remote.call { register(RegisterRequest(email.normalized(), name.trim(), password)) }) {
            is ApiResult.Success -> AuthOutcome.Ok(r.data.token)
            else -> AuthOutcome.Failed(r.toAuthError())
        }

    /** Creates the account on this phone. [token] is set when it was registered on the server too. */
    suspend fun createAccount(name: String, email: String, password: String, token: String?): AuthOutcome<Long> {
        if (accounts.byEmail(email) != null) return AuthOutcome.Failed(AuthError.EmailTakenOnPhone)
        val id = accounts.insert(
            AccountEntity(
                email = email.normalized(),
                displayName = name.trim(),
                passwordHash = PasswordHasher.hash(password),
                createdAt = System.currentTimeMillis(),
                serverToken = token,
                syncEnabled = token != null
            )
        )
        return AuthOutcome.Ok(id)
    }

    suspend fun emailUsedOnPhone(email: String) = accounts.byEmail(email) != null

    /**
     * An account already on this phone is checked against its local hash (works offline);
     * if it syncs, the server session is renewed in the background when possible.
     * Otherwise the server checks the password and the account is saved on this phone.
     */
    suspend fun signIn(email: String, password: String): AuthOutcome<SignInResult> {
        val local = accounts.byEmail(email)
        if (local != null) {
            if (!PasswordHasher.verify(password, local.passwordHash)) return AuthOutcome.Failed(AuthError.WrongCredentials)
            if (local.syncEnabled && local.serverToken == null) {
                (remote.call { login(LoginRequest(local.email, password)) } as? ApiResult.Success)?.let { r ->
                    accounts.edit(local.id) { it.copy(serverToken = r.data.token) }
                }
            }
            return AuthOutcome.Ok(SignInResult(local.id, isNewOnPhone = false))
        }

        return when (val r = remote.call { login(LoginRequest(email.normalized(), password)) }) {
            is ApiResult.Success -> {
                val id = accounts.insert(
                    AccountEntity(
                        email = r.data.user.email,
                        displayName = r.data.user.displayName,
                        passwordHash = PasswordHasher.hash(password),
                        createdAt = System.currentTimeMillis(),
                        serverToken = r.data.token,
                        syncEnabled = true
                    )
                )
                AuthOutcome.Ok(SignInResult(id, isNewOnPhone = true))
            }
            is ApiResult.Unreachable -> AuthOutcome.Failed(AuthError.FirstSignInNeedsServer)
            else -> AuthOutcome.Failed(r.toAuthError())
        }
    }

    /**
     * Gets a server session for an account on this phone: registers it, or signs in if the
     * email is already registered (e.g. from another phone).
     */
    suspend fun connect(accountId: Long, password: String): AuthOutcome<Unit> {
        val account = accounts.get(accountId) ?: return AuthOutcome.Failed(AuthError.Unexpected(null))
        if (!PasswordHasher.verify(password, account.passwordHash)) return AuthOutcome.Failed(AuthError.WrongCredentials)

        var result: ApiResult<AuthResponse> = remote.call { login(LoginRequest(account.email, password)) }
        if (result is ApiResult.Unauthorized) {
            result = remote.call { register(RegisterRequest(account.email, account.displayName, password)) }
            if (result is ApiResult.HttpError && result.code == 409) {
                return AuthOutcome.Failed(AuthError.EmailTakenOnServer)   // registered with another password
            }
        }
        return when (result) {
            is ApiResult.Success -> {
                val token = result.data.token
                accounts.edit(accountId) { it.copy(serverToken = token) }
                AuthOutcome.Ok(Unit)
            }
            else -> AuthOutcome.Failed(result.toAuthError())
        }
    }

    /** Ends the server session (best effort; works offline too: the token is forgotten anyway). */
    suspend fun logOutFromServer(accountId: Long) {
        val token = accounts.get(accountId)?.serverToken ?: return
        remote.call { logout(RemoteDataSource.bearer(token)) }
        accounts.edit(accountId) { it.copy(serverToken = null) }
    }

    private fun String.normalized() = trim().lowercase()
}
