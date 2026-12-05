package dev.paceguard.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.paceguard.app.ui.profile.ProfileScreen
import dev.paceguard.app.ui.profile.ProfileViewModel
import dev.paceguard.app.ui.runs.RunDetailScreen
import dev.paceguard.app.ui.runs.RunsScreen
import dev.paceguard.app.ui.runs.RunsViewModel
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.cappedFontSize
import dev.paceguard.app.ui.watch.WatchHubScreen
import dev.paceguard.app.ui.watch.WatchHubViewModel
import dev.paceguard.app.ui.workouts.WorkoutEditorScreen
import dev.paceguard.app.ui.workouts.WorkoutsScreen
import dev.paceguard.app.ui.workouts.WorkoutsViewModel

private enum class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    RUNS("runs", "RUNS", Icons.Outlined.DirectionsRun),
    WORKOUTS("workouts", "WORKOUTS", Icons.Outlined.EditCalendar),
    PROFILE("profile", "PROFILE", Icons.Outlined.Person),
    WATCH("watch", "WATCH", Icons.Outlined.Watch)
}

@Composable
fun PaceGuardNavHost(
    requestedTab: String? = null,
    onRequestedTabConsumed: () -> Unit = {}
) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = TopTab.entries.any { it.route == currentRoute }

    LaunchedEffect(requestedTab) {
        val target = TopTab.entries.firstOrNull { it.route == requestedTab }
        if (target != null) {
            navController.navigate(target.route) {
                popUpTo(TopTab.RUNS.route) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
            onRequestedTabConsumed()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = PaceGuardColors.Canvas,
        bottomBar = {
            if (showBottomBar) {
                Box {
                    HorizontalDivider(thickness = 1.dp, color = PaceGuardColors.HairlineBorder)
                    NavigationBar(
                        containerColor = PaceGuardColors.SurfaceCard,
                        tonalElevation = 0.dp
                    ) {
                        TopTab.entries.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navController.navigate(tab.route) {
                                            popUpTo(TopTab.RUNS.route) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = {
                                    Text(
                                        text = tab.label,
                                        style = PaceGuardType.MetricHeader.copy(
                                            fontSize = cappedFontSize(11.sp, 1.25f),
                                            lineHeight = cappedFontSize(14.sp, 1.25f),
                                            letterSpacing = 0.02.em,
                                            color = if (selected) PaceGuardColors.SignalLime else PaceGuardColors.TextSecondary
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = PaceGuardColors.SignalLime,
                                    unselectedIconColor = PaceGuardColors.TextSecondary,
                                    indicatorColor = PaceGuardColors.ElevatedSurface
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopTab.RUNS.route,
            modifier = Modifier
                .fillMaxSize()
                .background(PaceGuardColors.Canvas)
                .padding(innerPadding)
        ) {
            composable(TopTab.RUNS.route) {
                val vm: RunsViewModel = hiltViewModel()
                RunsScreen(
                    viewModel = vm,
                    onRunClick = { runId -> navController.navigate("run_detail/$runId") }
                )
            }
            composable(
                route = "run_detail/{runId}",
                arguments = listOf(navArgument("runId") { type = NavType.StringType })
            ) { entry ->
                val runId = entry.arguments?.getString("runId") ?: return@composable
                val vm: RunsViewModel = hiltViewModel()
                RunDetailScreen(
                    runId = runId,
                    viewModel = vm,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(TopTab.WORKOUTS.route) {
                val vm: WorkoutsViewModel = hiltViewModel()
                WorkoutsScreen(
                    viewModel = vm,
                    onEditWorkout = { wId -> navController.navigate("workout_editor/$wId") }
                )
            }
            composable(
                route = "workout_editor/{workoutId}",
                arguments = listOf(navArgument("workoutId") { type = NavType.StringType })
            ) { entry ->
                val wId = entry.arguments?.getString("workoutId") ?: "new"
                val vm: WorkoutsViewModel = hiltViewModel()
                WorkoutEditorScreen(
                    workoutId = wId,
                    viewModel = vm,
                    onDone = { navController.popBackStack() }
                )
            }
            composable(TopTab.PROFILE.route) {
                val vm: ProfileViewModel = hiltViewModel()
                ProfileScreen(viewModel = vm)
            }
            composable(TopTab.WATCH.route) {
                val vm: WatchHubViewModel = hiltViewModel()
                WatchHubScreen(viewModel = vm)
            }
        }
    }
}
