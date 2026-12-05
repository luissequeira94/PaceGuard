package dev.paceguard.app.wear.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import dev.paceguard.app.wear.ui.theme.WearGuardColors
import dev.paceguard.app.wear.ui.theme.WearGuardType
import dev.paceguard.shared.engine.WorkoutFlattener
import dev.paceguard.shared.model.RunMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeScreen(
    viewModel: WearViewModel,
    onOpenReadiness: () -> Unit,
    onSelectActivity: (PreviewTarget) -> Unit
) {
    val workouts by viewModel.workouts.collectAsStateWithLifecycle()
    val mode by viewModel.selectedMode.collectAsStateWithLifecycle()
    val pendingUploads by viewModel.pendingUploadsCount.collectAsStateWithLifecycle()
    val gpsStatus by viewModel.gpsStatus.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        viewModel.startPreRunGpsProbe()
        onDispose { viewModel.stopPreRunGpsProbe() }
    }

    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    val todayIso = remember { LocalDate.now().toString() }
    val tomorrowIso = remember { LocalDate.now().plusDays(1).toString() }
    val todaysWorkouts = remember(workouts, todayIso) {
        workouts.filter { it.scheduledDateIso == todayIso }
    }
    val upcomingWorkouts = remember(workouts, todayIso) {
        workouts.filter { it.scheduledDateIso != null && it.scheduledDateIso!! > todayIso }
            .sortedBy { it.scheduledDateIso }
    }
    val libraryWorkouts = remember(workouts, todayIso) {
        workouts.filter { it.scheduledDateIso == null || it.scheduledDateIso!! < todayIso }
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding
        ) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec)
                ) {
                    Text(
                        text = "PACEGUARD",
                        style = WearGuardType.MetricHeader.copy(color = WearGuardColors.SignalLime)
                    )
                }
            }

            item {
                val gpsColor = when {
                    gpsStatus.isLocked -> WearGuardColors.SignalLime
                    else -> WearGuardColors.Zone3
                }
                val gpsLabel = when {
                    !gpsStatus.hasPermission -> "GPS PERMISSION NEEDED"
                    gpsStatus.isLocked -> "GPS LOCKED (±${gpsStatus.accuracyMeters?.toInt() ?: 0}M)"
                    gpsStatus.accuracyMeters != null -> "GPS WEAK (±${gpsStatus.accuracyMeters!!.toInt()}M)"
                    else -> "GPS SEARCHING..."
                }
                FilledTonalButton(
                    onClick = {
                        if (!gpsStatus.hasPermission) {
                            onOpenReadiness()
                        } else {
                            viewModel.startPreRunGpsProbe()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = WearGuardColors.SurfaceCard,
                        contentColor = gpsColor
                    ),
                    label = {
                        Text(
                            text = gpsLabel,
                            style = WearGuardType.MetricHeader.copy(color = gpsColor),
                            maxLines = 1
                        )
                    }
                )
            }

            item {
                FilledTonalButton(
                    onClick = { viewModel.toggleRunMode() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = WearGuardColors.ElevatedSurface,
                        contentColor = if (mode == RunMode.SIDECAR) WearGuardColors.Zone2 else WearGuardColors.SignalLime
                    ),
                    label = {
                        Text(
                            text = "MODE: ${mode.name}",
                            style = WearGuardType.CockpitSmall
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = if (mode == RunMode.SIDECAR) "COEXISTS WITH OHEALTH" else "WRITES HEALTH CONNECT",
                            style = WearGuardType.MetricHeader
                        )
                    }
                )
            }

            item {
                Button(
                    onClick = { onSelectActivity(PreviewTarget.FreeRun) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = WearGuardColors.SignalLime,
                        contentColor = WearGuardColors.SignalLimeInk
                    ),
                    label = {
                        Text(
                            text = "FREE HR-CAPPED RUN",
                            style = WearGuardType.CockpitSmall.copy(color = WearGuardColors.SignalLimeInk)
                        )
                    }
                )
            }

            if (todaysWorkouts.isNotEmpty()) {
                item {
                    ListHeader(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec)
                    ) {
                        Text(
                            text = "TODAY'S PLAN",
                            style = WearGuardType.MetricHeader.copy(color = WearGuardColors.SignalLime)
                        )
                    }
                }
                items(todaysWorkouts, key = { "today_${it.id}" }) { plan ->
                    val steps = WorkoutFlattener.flatten(plan).size
                    FilledTonalButton(
                        onClick = { onSelectActivity(PreviewTarget.Workout(plan.id)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = WearGuardColors.ElevatedSurface,
                            contentColor = WearGuardColors.SignalLime
                        ),
                        label = {
                            Text(
                                text = plan.name.uppercase(),
                                maxLines = 1
                            )
                        },
                        secondaryLabel = {
                            Text(
                                text = "TODAY • $steps STEPS",
                                style = WearGuardType.MetricHeader.copy(color = WearGuardColors.SignalLime)
                            )
                        }
                    )
                }
            }

            if (upcomingWorkouts.isNotEmpty()) {
                item {
                    ListHeader(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec)
                    ) {
                        Text(
                            text = "UPCOMING",
                            style = WearGuardType.MetricHeader
                        )
                    }
                }
                items(upcomingWorkouts, key = { "up_${it.id}" }) { plan ->
                    val steps = WorkoutFlattener.flatten(plan).size
                    val dateLabel = formatWearScheduleDate(plan.scheduledDateIso, tomorrowIso)
                    FilledTonalButton(
                        onClick = { onSelectActivity(PreviewTarget.Workout(plan.id)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = WearGuardColors.SurfaceCard,
                            contentColor = WearGuardColors.TextPrimary
                        ),
                        label = {
                            Text(
                                text = plan.name.uppercase(),
                                maxLines = 1
                            )
                        },
                        secondaryLabel = {
                            Text(
                                text = "$dateLabel • $steps STEPS",
                                style = WearGuardType.MetricHeader
                            )
                        }
                    )
                }
            }

            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec)
                ) {
                    Text(
                        text = "WORKOUTS",
                        style = WearGuardType.MetricHeader
                    )
                }
            }

            items(libraryWorkouts, key = { "lib_${it.id}" }) { plan ->
                val steps = WorkoutFlattener.flatten(plan).size
                FilledTonalButton(
                    onClick = { onSelectActivity(PreviewTarget.Workout(plan.id)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = WearGuardColors.SurfaceCard,
                        contentColor = WearGuardColors.TextPrimary
                    ),
                    label = {
                        Text(
                            text = plan.name.uppercase(),
                            maxLines = 1
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = "$steps STEPS",
                            style = WearGuardType.MetricHeader
                        )
                    }
                )
            }

            if (pendingUploads > 0) {
                item {
                    OutlinedButton(
                        onClick = { viewModel.retryUploads() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        label = {
                            Text(
                                text = "SYNC $pendingUploads PENDING RUNS",
                                style = WearGuardType.MetricHeader.copy(color = WearGuardColors.Zone3)
                            )
                        }
                    )
                }
            }

            item {
                OutlinedButton(
                    onClick = onOpenReadiness,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    label = {
                        Text(
                            text = "WATCH READINESS",
                            style = WearGuardType.MetricHeader
                        )
                    }
                )
            }
        }
    }
}

private fun formatWearScheduleDate(iso: String?, tomorrowIso: String): String {
    if (iso == null) return ""
    if (iso == tomorrowIso) return "TOMORROW"
    return runCatching {
        LocalDate.parse(iso).format(DateTimeFormatter.ofPattern("MMM dd", Locale.getDefault())).uppercase()
    }.getOrElse { iso }
}
