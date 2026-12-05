package dev.paceguard.app.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController

@Composable
fun WearNavGraph(viewModel: WearViewModel = hiltViewModel()) {
    val navController = rememberSwipeDismissableNavController()
    val activeState by viewModel.activeRunState.collectAsStateWithLifecycle()

    LaunchedEffect(activeState.isActive) {
        if (activeState.isActive && navController.currentDestination?.route != "active_run") {
            navController.navigate("active_run") {
                launchSingleTop = true
            }
        }
    }

    AppScaffold {
        SwipeDismissableNavHost(
            navController = navController,
            startDestination = if (activeState.isActive) "active_run" else "home"
        ) {
            composable("home") {
                HomeScreen(
                    viewModel = viewModel,
                    onOpenReadiness = { navController.navigate("readiness") },
                    onSelectActivity = { target ->
                        viewModel.selectPreview(target)
                        navController.navigate("workout_preview") {
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable("workout_preview") {
                WorkoutPreviewScreen(
                    viewModel = viewModel,
                    onCancel = { navController.popBackStack() },
                    onOpenReadiness = { navController.navigate("readiness") },
                    onRunStarted = {
                        navController.navigate("active_run") {
                            popUpTo("home") { inclusive = false }
                            launchSingleTop = true
                        }
                    }
                )
            }
            composable("active_run") {
                ActiveRunScreen(
                    viewModel = viewModel,
                    onRunFinished = {
                        navController.popBackStack("home", inclusive = false)
                    }
                )
            }
            composable("readiness") {
                ReadinessScreen(
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
