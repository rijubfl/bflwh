package com.bfl.bflwh.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bfl.bflwh.data.db.DbSession
import com.bfl.bflwh.ui.home.HomeScreen
import com.bfl.bflwh.ui.login.LoginRoute

object Routes {
    const val LOGIN = "login"
    const val HOME = "home/{displayName}"

    fun home(displayName: String) = "home/${android.net.Uri.encode(displayName)}"
}

@Composable
fun AppNavHost() {
    val navController = rememberNavController()

    NavHost(navController = navController, startDestination = Routes.LOGIN) {
        composable(Routes.LOGIN) {
            LoginRoute(onLoginSuccess = { user ->
                navController.navigate(Routes.home(user.displayName)) {
                    popUpTo(Routes.LOGIN) { inclusive = true }
                }
            })
        }
        composable(
            Routes.HOME,
            arguments = listOf(navArgument("displayName") { type = NavType.StringType })
        ) { entry ->
            // Menu pages (e.g. Serialization) are shown inside HomeScreen so they share its menu.
            HomeScreen(
                displayName = entry.arguments?.getString("displayName").orEmpty(),
                onLogout = {
                    DbSession.clear()
                    navController.navigate(Routes.LOGIN) {
                        popUpTo(Routes.HOME) { inclusive = true }
                    }
                }
            )
        }
    }
}
