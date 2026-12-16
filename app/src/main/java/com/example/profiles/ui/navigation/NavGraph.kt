package com.example.profiles.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.profiles.ProfilesApp
import com.example.profiles.ui.account.AccountScreen
import com.example.profiles.ui.auth.SignInScreen
import com.example.profiles.ui.auth.SignUpScreen
import com.example.profiles.ui.auth.WelcomeScreen
import com.example.profiles.ui.edit.EditScreen
import com.example.profiles.ui.history.HistoryScreen
import com.example.profiles.ui.main.MainScreen
import com.example.profiles.ui.merge.MergeScreen
import com.example.profiles.ui.notifications.NotificationsScreen
import com.example.profiles.ui.profile.ProfileScreen
import com.example.profiles.ui.serverdata.ServerDataScreen
import com.example.profiles.ui.settings.SettingsScreen

/**
 * Pops [entry] only while it is still the top screen. A double tap on Back, or Back pressed
 * while a save finishes, would otherwise pop the screen below too and leave an empty screen.
 */
private fun NavController.popFrom(entry: NavBackStackEntry) {
    if (currentBackStackEntry?.id == entry.id) popBackStack()
}

object Routes {
    const val WELCOME = "welcome"
    const val SIGN_IN = "sign_in"
    const val SIGN_UP = "sign_up"
    const val MAIN = "main"
    const val PROFILE = "profile/{id}"
    const val EDIT = "edit?id={id}"
    const val SETTINGS = "settings"
    const val NOTIFICATIONS = "notifications"
    const val HISTORY = "history"
    const val ACCOUNT = "account"
    const val SERVER_DATA = "server_data"
    const val MERGE = "merge"

    fun profile(id: String) = "profile/$id"
    fun edit(id: String? = null) = if (id == null) "edit" else "edit?id=$id"
}

/** Nobody signed in: Welcome, Sign in, Sign up. */
@Composable
fun AuthNavGraph() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.WELCOME) {
        composable(Routes.WELCOME) {
            WelcomeScreen(onSignUp = { nav.navigate(Routes.SIGN_UP) }, onSignIn = { nav.navigate(Routes.SIGN_IN) })
        }
        composable(Routes.SIGN_IN) { entry ->
            SignInScreen(
                onBack = { nav.popFrom(entry) },
                onSignUp = { nav.navigate(Routes.SIGN_UP) { popUpTo(Routes.SIGN_IN) { inclusive = true } } }
            )
        }
        composable(Routes.SIGN_UP) { entry ->
            SignUpScreen(
                onBack = { nav.popFrom(entry) },
                onSignIn = { nav.navigate(Routes.SIGN_IN) { popUpTo(Routes.SIGN_UP) { inclusive = true } } }
            )
        }
    }
}

/**
 * Guest or account. MainActivity rebuilds this graph when the session changes,
 * so login and logout always start from a clean back stack.
 */
@Composable
fun NavGraph(takeOpenPersonId: () -> String? = { null }) {
    val nav = rememberNavController()
    val app = LocalContext.current.applicationContext as ProfilesApp

    NavHost(navController = nav, startDestination = Routes.MAIN) {
        composable(Routes.MAIN) {
            MainScreen(
                onPersonClick = { nav.navigate(Routes.profile(it)) },
                onAddClick = { nav.navigate(Routes.edit()) },
                onSettingsClick = { nav.navigate(Routes.SETTINGS) },
                onNotificationsClick = { nav.navigate(Routes.NOTIFICATIONS) },
                onAccountClick = { nav.navigate(Routes.ACCOUNT) }
            )
        }
        composable(Routes.PROFILE, arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            ProfileScreen(onBack = { nav.popFrom(entry) }, onEdit = { nav.navigate(Routes.edit(it)) })
        }
        composable(
            Routes.EDIT,
            arguments = listOf(navArgument("id") { type = NavType.StringType; nullable = true; defaultValue = null })
        ) { entry ->
            EditScreen(onDone = { nav.popFrom(entry) })
        }
        composable(Routes.SETTINGS) { entry ->
            SettingsScreen(
                onBack = { nav.popFrom(entry) },
                onHistoryClick = { nav.navigate(Routes.HISTORY) },
                onAccountClick = { nav.navigate(Routes.ACCOUNT) },
                onServerDataClick = { nav.navigate(Routes.SERVER_DATA) }
            )
        }
        composable(Routes.NOTIFICATIONS) { entry ->
            NotificationsScreen(onBack = { nav.popFrom(entry) }, onOpenProfile = { nav.navigate(Routes.profile(it)) })
        }
        composable(Routes.HISTORY) { entry -> HistoryScreen(onBack = { nav.popFrom(entry) }) }
        composable(Routes.SERVER_DATA) { entry -> ServerDataScreen(onBack = { nav.popFrom(entry) }) }
        composable(Routes.ACCOUNT) { entry ->
            AccountScreen(
                onBack = { nav.popFrom(entry) },
                onSignIn = { nav.navigate(Routes.SIGN_IN) },
                onSignUp = { nav.navigate(Routes.SIGN_UP) },
                onOpenMerge = { nav.navigate(Routes.MERGE) },
                onOpenServerData = { nav.navigate(Routes.SERVER_DATA) }
            )
        }
        // a guest signs in / up from the Account screen
        composable(Routes.SIGN_IN) { entry ->
            SignInScreen(
                onBack = { nav.popFrom(entry) },
                onSignUp = { nav.navigate(Routes.SIGN_UP) { popUpTo(Routes.SIGN_IN) { inclusive = true } } }
            )
        }
        composable(Routes.SIGN_UP) { entry ->
            SignUpScreen(
                onBack = { nav.popFrom(entry) },
                onSignIn = { nav.navigate(Routes.SIGN_IN) { popUpTo(Routes.SIGN_UP) { inclusive = true } } }
            )
        }
        composable(Routes.MERGE) { entry -> MergeScreen(onDone = { nav.popFrom(entry) }) }
    }

    LaunchedEffect(Unit) {
        // right after a guest signed in and chose to keep their data
        if (app.pendingMerge != null) nav.navigate(Routes.MERGE)
        // opened from a birthday notification
        takeOpenPersonId()?.let { nav.navigate(Routes.profile(it)) }
    }
}