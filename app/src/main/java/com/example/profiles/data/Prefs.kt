package com.example.profiles.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/** Who is signed in. null = nobody (the Welcome screen). */
sealed interface Session {
    data object Guest : Session
    data class Account(val accountId: Long) : Session

    val dbName: String
        get() = when (this) {
            Guest -> "profiles_guest.db"
            is Account -> "profiles_$accountId.db"
        }

    companion object {
        fun encode(session: Session?): String = when (session) {
            null -> "none"
            Guest -> "guest"
            is Account -> "account:${session.accountId}"
        }

        fun decode(value: String?): Session? = when {
            value == "guest" -> Guest
            value?.startsWith("account:") == true -> value.removePrefix("account:").toLongOrNull()?.let(::Account)
            else -> null
        }
    }
}

/** Small per-phone settings. Read synchronously, so the theme and language are right from the first frame. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _theme = MutableStateFlow(sp.getString(KEY_THEME, "DARK") ?: "DARK")
    val theme: StateFlow<String> = _theme.asStateFlow()
    fun setTheme(value: String) { sp.edit { putString(KEY_THEME, value) }; _theme.value = value }

    private val _language = MutableStateFlow(sp.getString(KEY_LANGUAGE, "system") ?: "system")
    val language: StateFlow<String> = _language.asStateFlow()
    fun setLanguage(value: String) { sp.edit(commit = true) { putString(KEY_LANGUAGE, value) }; _language.value = value }

    private val _serverUrl = MutableStateFlow(sp.getString(KEY_SERVER_URL, DEFAULT_SERVER_URL) ?: DEFAULT_SERVER_URL)
    val serverUrl: StateFlow<String> = _serverUrl.asStateFlow()
    fun setServerUrl(value: String) {
        val url = value.trim().let { if (it.endsWith("/")) it else "$it/" }
        sp.edit { putString(KEY_SERVER_URL, url) }
        _serverUrl.value = url
    }

    var session: Session?
        get() = Session.decode(sp.getString(KEY_SESSION, null))
        set(value) = sp.edit(commit = true) { putString(KEY_SESSION, Session.encode(value)) }

    /** Random id of this phone, sent with every change block. */
    val deviceId: String
        get() = sp.getString(KEY_DEVICE_ID, null) ?: UUID.randomUUID().toString().also {
            sp.edit { putString(KEY_DEVICE_ID, it) }
        }

    companion object {
        const val DEFAULT_SERVER_URL = "https://andreywalker.pythonanywhere.com/"
        private const val KEY_THEME = "theme"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_SESSION = "session"
        private const val KEY_DEVICE_ID = "device_id"
    }
}
