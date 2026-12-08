package com.myra.assistant.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.myra.assistant.ui.chat.ChatScreen
import com.myra.assistant.ui.home.HomeScreen
import com.myra.assistant.ui.home.HomeViewModel
import com.myra.assistant.ui.settings.SettingsScreen
import com.myra.assistant.ui.settings.SettingsViewModel

/** Top-level navigation — smooth fade/slide transitions between screens. */
@Composable
fun MyraNavHost() {
    val navController = rememberNavController()
    val homeViewModel: HomeViewModel = viewModel()

    NavHost(navController = navController, startDestination = "home") {
        composable(
            "home",
            enterTransition = { fadeIn(tween(300)) },
            exitTransition = { fadeOut(tween(200)) },
            popEnterTransition = { fadeIn(tween(300)) },
            popExitTransition = { fadeOut(tween(200)) }
        ) {
            HomeScreen(
                viewModel = homeViewModel,
                onOpenChat = { navController.navigate("chat") },
                onOpenSettings = { navController.navigate("settings") }
            )
        }
        composable(
            "chat",
            enterTransition = {
                fadeIn(tween(320)) + slideInHorizontally(tween(320)) { it / 4 }
            },
            exitTransition = { fadeOut(tween(200)) },
            popEnterTransition = { fadeIn(tween(240)) },
            popExitTransition = {
                fadeOut(tween(280)) + slideOutHorizontally(tween(280)) { it / 4 }
            }
        ) {
            ChatScreen(viewModel = homeViewModel, onBack = { navController.popBackStack() })
        }
        composable(
            "settings",
            enterTransition = {
                fadeIn(tween(320)) + slideInHorizontally(tween(320)) { it / 4 }
            },
            exitTransition = { fadeOut(tween(200)) },
            popEnterTransition = { fadeIn(tween(240)) },
            popExitTransition = {
                fadeOut(tween(280)) + slideOutHorizontally(tween(280)) { it / 4 }
            }
        ) {
            val settingsViewModel: SettingsViewModel = viewModel()
            SettingsScreen(viewModel = settingsViewModel, onBack = { navController.popBackStack() })
        }
    }
}
