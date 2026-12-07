package dev.paceguard.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.EditCalendar
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.paceguard.app.ui.profile.ProfileScreen
import dev.paceguard.app.ui.profile.ProfileViewModel
import dev.paceguard.app.ui.run.PhoneRunScreen
import dev.paceguard.app.ui.run.PhoneRunViewModel
import dev.paceguard.app.ui.runs.RunDetailScreen
import dev.paceguard.app.ui.runs.RunsScreen
import dev.paceguard.app.ui.runs.RunsViewModel
import dev.paceguard.app.ui.settings.SettingsScreen
import dev.paceguard.app.ui.settings.SettingsViewModel
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.cappedFontSize
import dev.paceguard.app.ui.watch.WatchHubScreen
import dev.paceguard.app.ui.watch.WatchHubViewModel
import dev.paceguard.app.ui.workouts.WorkoutEditorScreen
import dev.paceguard.app.ui.workouts.WorkoutsScreen
import dev.paceguard.app.ui.workouts.WorkoutsViewModel
import dev.paceguard.shared.engine.RunningAnalyticsMath

private enum class TopTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    RUNS("runs", "RUNS", Icons.Outlined.DirectionsRun),
    WORKOUTS("workouts", "WORKOUTS", Icons.Outlined.EditCalendar),
    PROFILE("profile", "PROFILE", Icons.Outlined.Person),
    WATCH("watch", "WATCH", Icons.Outlined.Watch),
    SETTINGS("settings", "SETTINGS", Icons.Outlined.Settings)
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
    val phoneRunBannerVm: PhoneRunViewModel = hiltViewModel()
    val activePhoneRun by phoneRunBannerVm.runState.collectAsStateWithLifecycle()

    LaunchedEffect(requestedTab) {
        if (requestedTab == "phone_run") {
            navController.navigate("phone_run/active") {
                launchSingleTop = true
            }
            onRequestedTabConsumed()
            return@LaunchedEffect
        }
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
                                            fontSize = cappedFontSize(10.sp, 1.15f),
                                            lineHeight = cappedFontSize(13.sp, 1.15f),
                                            letterSpacing = 0.01.em,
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PaceGuardColors.Canvas)
                .padding(innerPadding)
        ) {
            if (activePhoneRun.isActive && currentRoute?.startsWith("phone_run") != true) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(PaceGuardColors.SignalLime)
                        .clickable {
                            navController.navigate("phone_run/active") {
                                launchSingleTop = true
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val elapsed = RunningAnalyticsMath.formatDuration(activePhoneRun.totalElapsedSec)
                    Text(
                        text = "ACTIVE PHONE RUN • $elapsed • TAP TO RETURN",
                        style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.SignalLimeInk),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            NavHost(
                navController = navController,
                startDestination = TopTab.RUNS.route,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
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
                    onEditWorkout = { wId -> navController.navigate("workout_editor/$wId") },
                    onRunOnPhone = { wId -> navController.navigate("phone_run/${wId ?: "free"}") }
                )
            }
            composable(
                route = "phone_run/{workoutId}",
                arguments = listOf(navArgument("workoutId") { type = NavType.StringType })
            ) { entry ->
                val wId = entry.arguments?.getString("workoutId")
                val vm: PhoneRunViewModel = hiltViewModel()
                PhoneRunScreen(
                    workoutIdArg = wId,
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onRunSaved = { runId ->
                        navController.navigate("run_detail/$runId") {
                            popUpTo("phone_run/{workoutId}") { inclusive = true }
                        }
                    }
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
            composable(TopTab.SETTINGS.route) {
                val vm: SettingsViewModel = hiltViewModel()
                SettingsScreen(viewModel = vm)
            }
        }
        }
    }
}
