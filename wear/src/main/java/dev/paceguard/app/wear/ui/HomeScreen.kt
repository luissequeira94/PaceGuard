package dev.paceguard.app.wear.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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

@Composable
fun HomeScreen(
    viewModel: WearViewModel,
    onOpenReadiness: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectActivity: (PreviewTarget) -> Unit
) {
    val homeWorkouts by viewModel.homeWorkouts.collectAsStateWithLifecycle()
    val pendingUploads by viewModel.pendingUploadsCount.collectAsStateWithLifecycle()
    val gpsStatus by viewModel.gpsStatus.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        viewModel.startPreRunGpsProbe()
        onDispose { viewModel.stopPreRunGpsProbe() }
    }

    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    val todaysWorkouts = homeWorkouts.todays
    val upcomingWorkouts = homeWorkouts.upcoming
    val libraryWorkouts = homeWorkouts.library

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
                            viewModel.startPreRunGpsProbe(highAccuracyHardware = true)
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
                items(todaysWorkouts, key = { "today_${it.id}" }) { row ->
                    FilledTonalButton(
                        onClick = { onSelectActivity(PreviewTarget.Workout(row.id)) },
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
                                text = row.upperName,
                                maxLines = 1
                            )
                        },
                        secondaryLabel = {
                            Text(
                                text = "TODAY • ${row.stepCount} STEPS",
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
                items(upcomingWorkouts, key = { "up_${it.id}" }) { row ->
                    FilledTonalButton(
                        onClick = { onSelectActivity(PreviewTarget.Workout(row.id)) },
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
                                text = row.upperName,
                                maxLines = 1
                            )
                        },
                        secondaryLabel = {
                            Text(
                                text = "${row.scheduleLabel} • ${row.stepCount} STEPS",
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

            items(libraryWorkouts, key = { "lib_${it.id}" }) { row ->
                FilledTonalButton(
                    onClick = { onSelectActivity(PreviewTarget.Workout(row.id)) },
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
                            text = row.upperName,
                            maxLines = 1
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = "${row.stepCount} STEPS",
                            style = WearGuardType.MetricHeader
                        )
                    }
                )
            }

            item {
                OutlinedButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    label = {
                        Text(
                            text = if (pendingUploads > 0) "SETTINGS ($pendingUploads PENDING)" else "SETTINGS",
                            style = WearGuardType.MetricHeader.copy(
                                color = if (pendingUploads > 0) WearGuardColors.Zone3 else WearGuardColors.TextPrimary
                            ),
                            maxLines = 1
                        )
                    }
                )
            }
        }
    }
}
