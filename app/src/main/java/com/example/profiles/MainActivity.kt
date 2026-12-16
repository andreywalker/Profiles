package com.example.profiles

import android.content.Context
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.example.profiles.notifications.NotificationHelper
import com.example.profiles.ui.navigation.AuthNavGraph
import com.example.profiles.ui.navigation.NavGraph
import com.example.profiles.ui.theme.ProfilesTheme
import com.example.profiles.ui.theme.ThemeMode
import com.example.profiles.ui.theme.isDark
import com.example.profiles.utils.LocaleHelper
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** Person to open from a birthday notification; used once. */
    private var openPersonId: String? = null

    override fun attachBaseContext(newBase: Context) {
        val prefs = (newBase.applicationContext as ProfilesApp).prefs
        super.attachBaseContext(LocaleHelper.wrap(newBase, prefs.language.value))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as ProfilesApp
        if (savedInstanceState == null) openPersonId = intent.getStringExtra(NotificationHelper.EXTRA_PERSON_ID)

        setContent {
            val themeName by app.prefs.theme.collectAsStateWithLifecycle()
            val data by app.data.collectAsStateWithLifecycle()
            val mode = runCatching { ThemeMode.valueOf(themeName) }.getOrDefault(ThemeMode.DARK)
            val dark = mode.isDark(isSystemInDarkTheme())

            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose {}
            }

            // while the app is on screen: sync status every 30 s (and auto-pull in Always mode)
            val lifecycleOwner = LocalLifecycleOwner.current
            LaunchedEffect(data) {
                val manager = data?.syncManager ?: return@LaunchedEffect
                lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        manager.onForeground()
                        delay(30_000)
                    }
                }
            }

            ProfilesTheme(mode) {
                val snackbar = remember { SnackbarHostState() }
                val resources by rememberUpdatedState(LocalResources.current)

                LaunchedEffect(Unit) {
                    app.messenger.messages.collect { m ->
                        launch {
                            val args = m.args.toTypedArray()
                            val text = m.quantity?.let { resources.getQuantityString(m.text, it, *args) }
                                ?: resources.getString(m.text, *args)
                            val result = snackbar.showSnackbar(
                                message = text,
                                actionLabel = m.action?.let { resources.getString(it) },
                                duration = SnackbarDuration.Short
                            )
                            if (result == SnackbarResult.ActionPerformed) m.onAction?.let { app.appScope.launch { it() } }
                        }
                    }
                }

                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize()) {
                        key(data?.session) {
                            if (data == null) AuthNavGraph()
                            else NavGraph(takeOpenPersonId = { openPersonId.also { openPersonId = null } })
                        }
                        SnackbarHost(
                            snackbar,
                            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding()
                        ) { data -> SwipeableSnackbar(data) }
                    }
                }
            }
        }
    }
}

/** A snackbar the user can swipe away. */
@Composable
private fun SwipeableSnackbar(data: SnackbarData) {
    key(data) {
        val state = rememberSwipeToDismissBoxState()
        LaunchedEffect(state.currentValue) {
            if (state.currentValue != SwipeToDismissBoxValue.Settled) data.dismiss()
        }
        SwipeToDismissBox(state = state, backgroundContent = {}) {
            Snackbar(data)
        }
    }
}