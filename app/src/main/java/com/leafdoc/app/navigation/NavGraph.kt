package com.leafdoc.app.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.leafdoc.app.ui.camera.CameraScreen
import com.leafdoc.app.ui.dashboard.DashboardScreen
import com.leafdoc.app.ui.gallery.GalleryScreen
import com.leafdoc.app.ui.results.ResultsScreen
import com.leafdoc.app.ui.settings.AiSettingsScreen
import com.leafdoc.app.ui.settings.SettingsScreen

sealed class Screen(val route: String) {
    data object Camera : Screen("camera")
    data object Gallery : Screen("gallery")
    data object Settings : Screen("settings")
    data object AiSettings : Screen("ai_settings")
    data object Dashboard : Screen("dashboard")
    data object Results : Screen("results/{sessionId}") {
        fun createRoute(sessionId: String) = "results/$sessionId"
    }
}

private const val NAV_MS = 300

// Material "shared axis X"-style motion: a short horizontal slide combined with a fade.
private fun AnimatedContentTransitionScope<NavBackStackEntry>.forwardEnter(): EnterTransition =
    slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(NAV_MS, easing = FastOutSlowInEasing)) { it / 8 } +
        fadeIn(tween(NAV_MS))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.forwardExit(): ExitTransition =
    slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.Start, tween(NAV_MS, easing = FastOutSlowInEasing)) { it / 8 } +
        fadeOut(tween(NAV_MS / 2))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.backEnter(): EnterTransition =
    slideIntoContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(NAV_MS, easing = FastOutSlowInEasing)) { it / 8 } +
        fadeIn(tween(NAV_MS))

private fun AnimatedContentTransitionScope<NavBackStackEntry>.backExit(): ExitTransition =
    slideOutOfContainer(AnimatedContentTransitionScope.SlideDirection.End, tween(NAV_MS, easing = FastOutSlowInEasing)) { it / 8 } +
        fadeOut(tween(NAV_MS / 2))

@Composable
fun NavGraph(
    navController: NavHostController,
    startDestination: String = Screen.Camera.route
) {
    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = { forwardEnter() },
        exitTransition = { forwardExit() },
        popEnterTransition = { backEnter() },
        popExitTransition = { backExit() }
    ) {
        // The camera preview is a TextureView: fade only — never slide or scale it.
        composable(
            Screen.Camera.route,
            enterTransition = { fadeIn(tween(200)) },
            exitTransition = { fadeOut(tween(200)) },
            popEnterTransition = { fadeIn(tween(200)) },
            popExitTransition = { fadeOut(tween(200)) }
        ) {
            CameraScreen(
                onNavigateToGallery = {
                    navController.navigate(Screen.Gallery.route) { launchSingleTop = true }
                },
                onNavigateToSettings = {
                    navController.navigate(Screen.Settings.route) { launchSingleTop = true }
                },
                onNavigateToResults = { sessionId ->
                    navController.navigate(Screen.Results.createRoute(sessionId)) {
                        // Keep Camera as the single root under Results after a session completes
                        popUpTo(Screen.Camera.route) { inclusive = false }
                        launchSingleTop = true
                    }
                },
                onNavigateToDashboard = {
                    navController.navigate(Screen.Dashboard.route) { launchSingleTop = true }
                }
            )
        }

        // dropUnlessResumed: a double-tap on Back during a transition must not pop twice
        // (which could pop the Camera root and leave a blank screen).

        composable(Screen.Dashboard.route) {
            DashboardScreen(
                onNavigateBack = dropUnlessResumed { navController.popBackStack() }
            )
        }

        composable(Screen.Gallery.route) {
            GalleryScreen(
                onNavigateBack = dropUnlessResumed { navController.popBackStack() },
                onNavigateToSession = { sessionId ->
                    navController.navigate(Screen.Results.createRoute(sessionId)) { launchSingleTop = true }
                }
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                onNavigateBack = dropUnlessResumed { navController.popBackStack() },
                onNavigateToAiSettings = {
                    navController.navigate(Screen.AiSettings.route) { launchSingleTop = true }
                }
            )
        }

        composable(Screen.AiSettings.route) {
            AiSettingsScreen(
                onNavigateBack = dropUnlessResumed { navController.popBackStack() }
            )
        }

        composable(
            route = Screen.Results.route,
            arguments = listOf(
                navArgument("sessionId") {
                    type = NavType.StringType
                }
            )
        ) {
            ResultsScreen(
                onNavigateBack = dropUnlessResumed { navController.popBackStack() }
            )
        }
    }
}
