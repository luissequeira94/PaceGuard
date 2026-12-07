package dev.paceguard.app.ui.run

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paceguard.app.run.PhoneRunUiState
import dev.paceguard.app.ui.theme.AdaptiveButtonPair
import dev.paceguard.app.ui.theme.InstrumentCard
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.SectionHeader
import dev.paceguard.app.ui.theme.StatusPill
import dev.paceguard.app.ui.theme.TacticalOutlinedButton
import dev.paceguard.app.ui.theme.TacticalPrimaryButton
import dev.paceguard.shared.engine.ExecutableStep
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.engine.WorkoutFlattener
import dev.paceguard.shared.model.BlockTrigger
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.WorkoutPlan

@Composable
fun PhoneRunScreen(
    workoutIdArg: String?,
    viewModel: PhoneRunViewModel,
    onBack: () -> Unit,
    onRunSaved: (String) -> Unit
) {
    val state by viewModel.runState.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val selectedWorkout by viewModel.selectedWorkout.collectAsStateWithLifecycle()
    val gpsStatus by viewModel.gpsStatus.collectAsStateWithLifecycle()

    LaunchedEffect(workoutIdArg) {
        viewModel.loadWorkout(workoutIdArg)
    }

    LaunchedEffect(state.lastFinishedRunId) {
        val finishedId = state.lastFinishedRunId
        if (!finishedId.isNullOrBlank()) {
            viewModel.consumeFinishedRunId()
            onRunSaved(finishedId)
        }
    }

    val requiredPermissions = remember {
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(Manifest.permission.ACTIVITY_RECOGNITION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
    }

    var pendingStart by remember { mutableStateOf(false) }
    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.startPreRunGpsProbe()
        if (pendingStart) {
            pendingStart = false
            viewModel.startWorkout(workoutIdArg)
        }
    }

    if (!state.isActive) {
        DisposableEffect(Unit) {
            viewModel.startPreRunGpsProbe()
            onDispose { viewModel.stopPreRunGpsProbe() }
        }

        PhonePreRunBriefing(
            workout = selectedWorkout,
            isFreeRun = workoutIdArg == null || workoutIdArg == "free",
            distanceUnit = profile.distanceUnit,
            gpsStatus = gpsStatus,
            onRequestPermissions = { permLauncher.launch(requiredPermissions) },
            onStart = {
                if (viewModel.hasFineLocation()) {
                    viewModel.startWorkout(workoutIdArg)
                } else {
                    pendingStart = true
                    permLauncher.launch(requiredPermissions)
                }
            },
            onBack = onBack
        )
    } else {
        PhoneActiveCockpit(
            state = state,
            onPauseResume = { viewModel.pauseOrResume() },
            onSkip = { viewModel.skipBlock() },
            onToggleMute = { viewModel.toggleMute() },
            onFinishSave = { viewModel.stopAndSaveRun() },
            onDiscard = {
                viewModel.discardRun()
                onBack()
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhonePreRunBriefing(
    workout: WorkoutPlan?,
    isFreeRun: Boolean,
    distanceUnit: DistanceUnit,
    gpsStatus: PhonePreRunGpsStatus,
    onRequestPermissions: () -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit
) {
    val steps = remember(workout) { workout?.let { WorkoutFlattener.flatten(it) }.orEmpty() }
    val gpsBadgeText = when {
        !gpsStatus.hasPermission -> "LOCATION PERMISSION REQUIRED"
        gpsStatus.isLocked -> "GPS LOCKED (±${gpsStatus.accuracyMeters?.toInt() ?: 0}M)"
        gpsStatus.accuracyMeters != null -> "GPS WEAK (±${gpsStatus.accuracyMeters.toInt()}M)"
        else -> "GPS SEARCHING..."
    }
    val gpsBadgeColor = when {
        !gpsStatus.hasPermission -> PaceGuardColors.Zone5
        gpsStatus.isLocked -> PaceGuardColors.SignalLime
        else -> PaceGuardColors.Zone3
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PaceGuardColors.Canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = if (isFreeRun) "FREE RUN ON PHONE" else "PHONE WORKOUT BRIEFING",
                trailing = {
                    TacticalOutlinedButton(text = "BACK", onClick = onBack)
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard(elevated = true) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(text = gpsBadgeText, color = gpsBadgeColor)
                    StatusPill(text = "AUDIO CUES ON", color = PaceGuardColors.Zone2)
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = (workout?.name ?: "FREE RUN").uppercase(),
                    style = PaceGuardType.MaterialTypography.headlineMedium
                )
                if (!workout?.description.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = workout!!.description,
                        style = PaceGuardType.MaterialTypography.bodyMedium.copy(color = PaceGuardColors.TextSecondary)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Phone mode tracks GPS pace, distance, cadence, and voice interval coaching. HR metrics show -- without a watch or chest strap.",
                    style = PaceGuardType.MaterialTypography.bodySmall.copy(color = PaceGuardColors.TextMuted)
                )

                if (!gpsStatus.hasPermission) {
                    Spacer(modifier = Modifier.height(10.dp))
                    TacticalOutlinedButton(
                        text = "GRANT LOCATION + SENSOR PERMISSIONS",
                        onClick = onRequestPermissions,
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = PaceGuardColors.Zone3,
                        contentColor = PaceGuardColors.Zone3
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                TacticalPrimaryButton(
                    text = "START RUN ON PHONE",
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (steps.isNotEmpty()) {
            item {
                SectionHeader(title = "WORKOUT BLOCKS (${steps.size})")
            }
            itemsIndexed(steps, key = { idx, _ -> "step_$idx" }) { idx, step ->
                BriefingStepCard(index = idx + 1, step = step, unit = distanceUnit)
            }
        }
    }
}

@Composable
private fun BriefingStepCard(
    index: Int,
    step: ExecutableStep,
    unit: DistanceUnit
) {
    val b = step.block
    val triggerText = when (val t = b.trigger) {
        is BlockTrigger.DurationTrigger -> RunningAnalyticsMath.formatDuration(t.durationSec.toLong())
        is BlockTrigger.DistanceTrigger -> "${RunningAnalyticsMath.formatDistance(t.distanceMeters, unit)} ${RunningAnalyticsMath.unitLabel(unit)}"
        BlockTrigger.OpenTrigger -> "OPEN LAP"
    }
    val paceText = b.paceWindow?.let {
        "${RunningAnalyticsMath.formatPace(it.minSecPerKm, unit)}–${RunningAnalyticsMath.formatPace(it.maxSecPerKm, unit)} ${RunningAnalyticsMath.paceUnitLabel(unit)}"
    }

    InstrumentCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPill(text = "#$index ${b.type.name}", color = PaceGuardColors.Zone2)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = (step.repeatLabel ?: b.label).uppercase(),
                    style = PaceGuardType.MaterialTypography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(triggerText, paceText).joinToString(" • "),
                    style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PhoneActiveCockpit(
    state: PhoneRunUiState,
    onPauseResume: () -> Unit,
    onSkip: () -> Unit,
    onToggleMute: () -> Unit,
    onFinishSave: () -> Unit,
    onDiscard: () -> Unit
) {
    var showEndDialog by remember { mutableStateOf(false) }

    val unit = state.distanceUnit
    val paceUnit = RunningAnalyticsMath.paceUnitLabel(unit)
    val distUnit = RunningAnalyticsMath.unitLabel(unit)

    val paceEval = evaluatePhonePace(state)
    val cadenceLow = state.targetCadenceFloorSpm != null &&
        state.liveCadenceSpm in 1 until state.targetCadenceFloorSpm
    val ringColor = when {
        state.isPaused -> PaceGuardColors.TextMuted
        paceEval.severity == 2 -> PaceGuardColors.Zone4
        paceEval.severity == 1 || cadenceLow -> PaceGuardColors.Zone3
        else -> PaceGuardColors.SignalLime
    }

    val gpsPillText = when {
        !state.hasGpsPermission -> "NO GPS"
        state.isGpsLocked -> "GPS ±${state.gpsAccuracyMeters?.toInt() ?: 0}M"
        else -> "GPS..."
    }
    val gpsPillColor = when {
        !state.hasGpsPermission -> PaceGuardColors.Zone5
        state.isGpsLocked -> PaceGuardColors.SignalLime
        else -> PaceGuardColors.Zone3
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PaceGuardColors.Canvas)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Top Status Row
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            StatusPill(
                text = "STEP ${state.currentStepNumber}/${state.totalSteps} • ${state.blockLabel.uppercase()}",
                color = ringColor
            )
            StatusPill(text = gpsPillText, color = gpsPillColor)
            if (state.isPaused) {
                StatusPill(text = "PAUSED", color = PaceGuardColors.Zone3)
            }
        }

        // Circular Bezel Progress Ring + Hero Block Timer
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp),
            contentAlignment = Alignment.Center
        ) {
            val trackColor = PaceGuardColors.HairlineBorder
            Canvas(modifier = Modifier.size(168.dp)) {
                val strokeW = 8.dp.toPx()
                val inset = strokeW / 2f
                val arcSize = Size(size.width - strokeW, size.height - strokeW)
                drawArc(
                    color = trackColor,
                    startAngle = -90f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeW)
                )
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = 360f * state.blockProgressFraction.coerceIn(0f, 1f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "ELAPSED",
                    style = PaceGuardType.MetricHeader
                )
                Text(
                    text = RunningAnalyticsMath.formatDuration(state.totalElapsedSec),
                    style = PaceGuardType.NumericDisplay.copy(
                        color = if (state.isPaused) PaceGuardColors.TextMuted else ringColor
                    )
                )
                Text(
                    text = state.workoutName.uppercase(),
                    style = PaceGuardType.MetricHeader,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 2x2 Color-Coded Telemetry Grid
        InstrumentCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CockpitGridTile(
                    modifier = Modifier.weight(1f),
                    label = buildString {
                        append("PACE ")
                        append(paceUnit)
                        if (paceEval.indicator.isNotEmpty()) {
                            append(" ")
                            append(paceEval.indicator)
                        }
                    },
                    value = RunningAnalyticsMath.formatPace(state.livePaceSecPerKm, unit),
                    accentColor = paceEval.color,
                    highlighted = paceEval.bgAlpha > 0f
                )
                CockpitGridTile(
                    modifier = Modifier.weight(1f),
                    label = "DIST $distUnit",
                    value = RunningAnalyticsMath.formatDistance(state.totalDistanceMeters, unit),
                    accentColor = if (!state.isGpsLocked && state.totalDistanceMeters == 0.0) {
                        PaceGuardColors.Zone3
                    } else {
                        PaceGuardColors.SignalLime
                    },
                    highlighted = false
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val blockLeftValue = when {
                    state.isTimedBlock && state.blockRemainingSec != null ->
                        RunningAnalyticsMath.formatDuration(state.blockRemainingSec)
                    state.blockRemainingMeters != null ->
                        "${RunningAnalyticsMath.formatDistance(state.blockRemainingMeters, unit)} $distUnit"
                    else -> "OPEN"
                }
                val blockLeftLow = state.isTimedBlock && (state.blockRemainingSec ?: Long.MAX_VALUE) <= 10L
                CockpitGridTile(
                    modifier = Modifier.weight(1f),
                    label = "BLOCK LEFT",
                    value = blockLeftValue,
                    accentColor = if (blockLeftLow) PaceGuardColors.Zone3 else PaceGuardColors.TextPrimary,
                    highlighted = blockLeftLow
                )
                CockpitGridTile(
                    modifier = Modifier.weight(1f),
                    label = "CADENCE",
                    value = if (state.liveCadenceSpm > 0) "${state.liveCadenceSpm} SPM" else "-- SPM",
                    accentColor = if (cadenceLow) PaceGuardColors.Zone3 else PaceGuardColors.Zone2,
                    highlighted = cadenceLow
                )
            }

            // Target Guardrail / Alert Banner / Next Step
            if (state.activeAlertBanner != null || state.targetPaceWindow != null || state.nextBlockLabel != null) {
                Spacer(modifier = Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (state.activeAlertBanner != null) {
                        StatusPill(
                            text = state.activeAlertBanner,
                            color = PaceGuardColors.zoneColor(state.activeAlertZoneColor)
                        )
                    }
                    state.targetPaceWindow?.let { pw ->
                        val f = RunningAnalyticsMath.formatPace(pw.minSecPerKm, unit)
                        val s = RunningAnalyticsMath.formatPace(pw.maxSecPerKm, unit)
                        StatusPill(
                            text = "TGT $f–$s $paceUnit",
                            color = paceEval.color
                        )
                    }
                    StatusPill(
                        text = "NEXT: ${state.nextBlockLabel?.uppercase() ?: "FINISH"}",
                        color = PaceGuardColors.TextSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        // Live Controls
        AdaptiveButtonPair(
            first = { mod ->
                TacticalPrimaryButton(
                    text = if (state.isPaused) "RESUME" else "PAUSE",
                    onClick = onPauseResume,
                    modifier = mod
                )
            },
            second = { mod ->
                TacticalOutlinedButton(
                    text = "NEXT STEP",
                    onClick = onSkip,
                    modifier = mod,
                    borderColor = PaceGuardColors.Zone2,
                    contentColor = PaceGuardColors.Zone2
                )
            }
        )
        AdaptiveButtonPair(
            first = { mod ->
                TacticalOutlinedButton(
                    text = if (state.isVoiceMuted) "VOICE: MUTED" else "VOICE: ON",
                    onClick = onToggleMute,
                    modifier = mod,
                    borderColor = if (state.isVoiceMuted) PaceGuardColors.Zone3 else PaceGuardColors.HairlineBorder,
                    contentColor = if (state.isVoiceMuted) PaceGuardColors.Zone3 else PaceGuardColors.TextPrimary
                )
            },
            second = { mod ->
                TacticalOutlinedButton(
                    text = "END RUN",
                    onClick = { showEndDialog = true },
                    modifier = mod,
                    borderColor = PaceGuardColors.Zone5,
                    contentColor = PaceGuardColors.Zone5
                )
            }
        )
    }

    if (showEndDialog) {
        AlertDialog(
            onDismissRequest = { showEndDialog = false },
            containerColor = PaceGuardColors.SurfaceCard,
            titleContentColor = PaceGuardColors.TextPrimary,
            textContentColor = PaceGuardColors.TextSecondary,
            title = { Text("FINISH PHONE RUN?") },
            text = {
                val distStr = RunningAnalyticsMath.formatDistance(state.totalDistanceMeters, unit)
                val durStr = RunningAnalyticsMath.formatDuration(state.totalElapsedSec)
                Text("Elapsed $durStr • Distance $distStr $distUnit.\nSave to PaceGuard Runs & Health Connect?")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEndDialog = false
                        onFinishSave()
                    }
                ) {
                    Text("SAVE & FINISH", color = PaceGuardColors.SignalLime, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            showEndDialog = false
                            onDiscard()
                        }
                    ) {
                        Text("DISCARD", color = PaceGuardColors.Zone5)
                    }
                    TextButton(onClick = { showEndDialog = false }) {
                        Text("KEEP RUNNING", color = PaceGuardColors.TextSecondary)
                    }
                }
            }
        )
    }
}

@Composable
private fun CockpitGridTile(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    accentColor: Color,
    highlighted: Boolean
) {
    val bgColor = if (highlighted) {
        accentColor.copy(alpha = 0.14f)
    } else {
        PaceGuardColors.ElevatedSurface
    }
    val borderColor = if (highlighted) {
        accentColor.copy(alpha = 0.65f)
    } else {
        PaceGuardColors.HairlineBorder
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(
            text = label,
            style = PaceGuardType.MetricHeader.copy(
                color = if (highlighted) accentColor else PaceGuardColors.TextSecondary
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = PaceGuardType.NumericLarge.copy(color = accentColor),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private data class PhonePaceEval(
    val color: Color,
    val bgAlpha: Float,
    val indicator: String,
    val severity: Int
)

@Composable
private fun evaluatePhonePace(state: PhoneRunUiState): PhonePaceEval {
    val pw = state.targetPaceWindow ?: return PhonePaceEval(
        color = PaceGuardColors.TextPrimary,
        bgAlpha = 0f,
        indicator = "",
        severity = 0
    )
    val pace = state.livePaceSecPerKm ?: return PhonePaceEval(
        color = PaceGuardColors.TextSecondary,
        bgAlpha = 0f,
        indicator = "",
        severity = 0
    )
    return when {
        pace < pw.minSecPerKm -> PhonePaceEval(
            color = PaceGuardColors.Zone4,
            bgAlpha = 0.16f,
            indicator = "▲",
            severity = 2
        )
        pace > pw.maxSecPerKm -> PhonePaceEval(
            color = PaceGuardColors.Zone3,
            bgAlpha = 0.16f,
            indicator = "▼",
            severity = 1
        )
        else -> PhonePaceEval(
            color = PaceGuardColors.SignalLime,
            bgAlpha = 0.12f,
            indicator = "✓",
            severity = 0
        )
    }
}
