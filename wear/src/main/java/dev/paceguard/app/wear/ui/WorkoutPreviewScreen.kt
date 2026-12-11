package dev.paceguard.app.wear.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.paceguard.app.wear.R
import dev.paceguard.app.wear.permissions.WearPermissionProvider
import dev.paceguard.app.wear.ui.theme.WearGuardColors
import dev.paceguard.app.wear.ui.theme.WearGuardType
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.engine.WorkoutFlattener
import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.WorkoutPlan

@Composable
fun WorkoutPreviewScreen(
    viewModel: WearViewModel,
    onCancel: () -> Unit,
    onOpenReadiness: () -> Unit,
    onRunStarted: () -> Unit
) {
    val context = LocalContext.current
    val target by viewModel.previewTarget.collectAsStateWithLifecycle()
    val workouts by viewModel.workouts.collectAsStateWithLifecycle()
    val mode by viewModel.selectedMode.collectAsStateWithLifecycle()
    val gpsStatus by viewModel.gpsStatus.collectAsStateWithLifecycle()
    val z2CapBpm by viewModel.z2CapBpm.collectAsStateWithLifecycle()
    val distanceUnit by viewModel.distanceUnit.collectAsStateWithLifecycle()

    DisposableEffect(Unit) {
        viewModel.startPreRunGpsProbe(highAccuracyHardware = true)
        onDispose { viewModel.stopPreRunGpsProbe() }
    }

    var pendingStart by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (WearPermissionProvider.hasCoreRunPermissions(context)) {
            pendingStart?.invoke()
            pendingStart = null
        } else {
            pendingStart = null
            onOpenReadiness()
        }
    }

    fun startWithPermissions(action: () -> Unit) {
        if (WearPermissionProvider.hasCoreRunPermissions(context)) {
            action()
            onRunStarted()
        } else {
            pendingStart = {
                action()
                onRunStarted()
            }
            permLauncher.launch(WearPermissionProvider.requiredForegroundPermissions())
        }
    }

    val plan: WorkoutPlan? = when (val t = target) {
        is PreviewTarget.Workout -> workouts.firstOrNull { it.id == t.workoutId }
        PreviewTarget.FreeRun, null -> null
    }

    val title = when (target) {
        is PreviewTarget.Workout -> plan?.name?.uppercase() ?: "WORKOUT"
        PreviewTarget.FreeRun, null -> "FREE HR-CAPPED RUN"
    }

    val metaLine = remember(target, plan, z2CapBpm, distanceUnit) {
        when (target) {
            is PreviewTarget.Workout -> {
                if (plan != null) buildPlanSummary(plan, distanceUnit) else ""
            }
            PreviewTarget.FreeRun, null -> "OPEN • CAP $z2CapBpm BPM"
        }
    }

    val descriptionText = remember(target, plan, z2CapBpm, distanceUnit) {
        when (target) {
            is PreviewTarget.Workout -> {
                val explicit = plan?.description?.trim().orEmpty()
                if (explicit.isNotEmpty()) {
                    explicit
                } else if (plan != null) {
                    buildFallbackStepDescription(plan, distanceUnit)
                } else {
                    "Structured workout ready to start."
                }
            }
            PreviewTarget.FreeRun, null ->
                "Open run with live Zone 2 heart-rate guardrail at $z2CapBpm bpm."
        }
    }

    val gpsLine = when {
        !gpsStatus.hasPermission -> "${mode.name} • GPS PERMISSION"
        gpsStatus.isLocked -> "${mode.name} • GPS ±${gpsStatus.accuracyMeters?.toInt() ?: 0}M"
        else -> "${mode.name} • GPS SEARCHING"
    }
    val gpsLineColor = if (gpsStatus.isLocked) WearGuardColors.SignalLime else WearGuardColors.Zone3

    val scrollState = rememberScrollState()

    ScreenScaffold(scrollState = scrollState) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(WearGuardColors.BlackCanvas)
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = gpsLine,
                style = WearGuardType.MetricHeader.copy(color = gpsLineColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(6.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(top = 4.dp, bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Top
            ) {
                Text(
                    text = title,
                    style = WearGuardType.WearTypography.titleMedium,
                    textAlign = TextAlign.Center
                )

                if (metaLine.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = metaLine,
                        style = WearGuardType.MetricHeader.copy(color = WearGuardColors.Zone2),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = descriptionText,
                    style = WearGuardType.WearTypography.bodyMedium.copy(color = WearGuardColors.TextSecondary),
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalIconButton(
                    onClick = {
                        viewModel.clearPreview()
                        onCancel()
                    },
                    modifier = Modifier.size(50.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = WearGuardColors.ElevatedSurface,
                        contentColor = WearGuardColors.TextPrimary
                    )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Cancel",
                        modifier = Modifier.size(24.dp)
                    )
                }

                FilledIconButton(
                    onClick = {
                        val currentTarget = target
                        startWithPermissions {
                            when (currentTarget) {
                                is PreviewTarget.Workout -> viewModel.startWorkout(currentTarget.workoutId)
                                PreviewTarget.FreeRun, null -> viewModel.startFreeHrCappedRun()
                            }
                            viewModel.clearPreview()
                        }
                    },
                    modifier = Modifier.size(54.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = WearGuardColors.SignalLime,
                        contentColor = WearGuardColors.SignalLimeInk
                    )
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_play_arrow),
                        contentDescription = "Start workout",
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
    }
}

private fun buildPlanSummary(plan: WorkoutPlan, unit: DistanceUnit): String {
    val steps = WorkoutFlattener.flatten(plan)
    val totalSec = steps.sumOf {
        when (val t = it.block.trigger) {
            is BlockTrigger.DurationTrigger -> t.durationSec.toLong()
            else -> 0L
        }
    }
    val totalDist = steps.sumOf {
        when (val t = it.block.trigger) {
            is BlockTrigger.DistanceTrigger -> t.distanceMeters
            else -> 0.0
        }
    }
    return buildList {
        add("${steps.size} STEP${if (steps.size == 1) "" else "S"}")
        if (totalSec > 0L) add(RunningAnalyticsMath.formatDuration(totalSec))
        if (totalDist > 0.0) {
            add("${RunningAnalyticsMath.formatDistance(totalDist, unit, decimals = 1)} ${RunningAnalyticsMath.unitLabel(unit)}")
        }
    }.joinToString(" • ")
}

private fun buildFallbackStepDescription(plan: WorkoutPlan, unit: DistanceUnit): String {
    val steps = WorkoutFlattener.flatten(plan)
    val paceLabel = RunningAnalyticsMath.paceUnitLabel(unit)
    val firstPace = steps.firstNotNullOfOrNull { it.block.paceWindow }
    val maxCap = steps.mapNotNull { it.block.hrCeilingBpm }.maxOrNull()
    val parts = buildList {
        firstPace?.let { pw ->
            add("Pace ${RunningAnalyticsMath.formatPace(pw.minSecPerKm, unit)}–${RunningAnalyticsMath.formatPace(pw.maxSecPerKm, unit)} $paceLabel")
        }
        maxCap?.let { add("HR cap $it bpm") }
    }
    return if (parts.isNotEmpty()) {
        parts.joinToString(" • ")
    } else {
        steps.take(3).joinToString(" → ") { it.block.label }
    }
}
