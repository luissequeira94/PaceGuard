package dev.paceguard.app.wear.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.pager.HorizontalPager
import androidx.wear.compose.foundation.pager.rememberPagerState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.HorizontalPagerScaffold
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import dev.paceguard.app.wear.service.ActiveRunUiState
import dev.paceguard.app.wear.ui.theme.WearGuardColors
import dev.paceguard.app.wear.ui.theme.WearGuardType
import dev.paceguard.shared.engine.AlertHysteresisEngine
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.model.DistanceUnit
import kotlinx.coroutines.delay

@Composable
fun ActiveRunScreen(
    viewModel: WearViewModel,
    onRunFinished: () -> Unit
) {
    val state by viewModel.activeRunState.collectAsStateWithLifecycle()
    val isAmbient = LocalAmbientMode.current
    val pagerState = rememberPagerState(pageCount = { 3 })

    LaunchedEffect(state.isActive) {
        if (!state.isActive && state.totalElapsedSec > 0L) {
            onRunFinished()
        }
    }

    if (isAmbient) {
        AmbientCockpit(state = state)
        return
    }

    HorizontalPagerScaffold(pagerState = pagerState) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 0
        ) { page ->
            ScreenScaffold {
                when (page) {
                    0 -> PrimaryCockpitPage(state = state)
                    1 -> TelemetryDetailPage(state = state)
                    else -> ControlsPage(
                        isPaused = state.isPaused,
                        isVoiceMuted = state.isVoiceMuted,
                        onPauseResume = { viewModel.pauseOrResume() },
                        onSkip = { viewModel.skipBlock() },
                        onToggleMute = { viewModel.toggleMute() },
                        onEndRun = {
                            viewModel.stopAndSaveRun()
                            onRunFinished()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PrimaryCockpitPage(state: ActiveRunUiState) {
    val unit = state.distanceUnit
    val paceUnit = RunningAnalyticsMath.paceUnitLabel(unit)
    val distUnit = RunningAnalyticsMath.unitLabel(unit)

    val paceEval = evaluatePaceStatus(state)
    val hrEval = evaluateHrStatus(state)
    val ringColor = resolvePlanRingColor(state, paceEval, hrEval)

    val targetBand = remember(
        state.targetPaceWindow,
        state.targetHrCeilingBpm,
        state.targetZone,
        state.livePaceSecPerKm,
        state.liveHrBpm,
        unit
    ) {
        buildTargetBand(state, unit)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WearGuardColors.BlackCanvas),
        contentAlignment = Alignment.Center
    ) {
        // Outer circular bezel progress arc (block progress + plan compliance status color)
        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val strokeW = 5.dp.toPx()
            val inset = strokeW / 2f
            val arcSize = Size(size.width - strokeW, size.height - strokeW)
            drawArc(
                color = WearGuardColors.HairlineBorder,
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
                style = Stroke(width = strokeW, cap = StrokeCap.Butt)
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Compact Top Header: Pause badge OR Block label + GPS state
            TopCockpitHeader(state = state)

            // Upper Row (PACE | HR) + Center Hero ELAPSED Time + Lower Row (LEFT/CADENCE | DIST)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val paceLabel = buildString {
                        append("PACE ")
                        append(paceUnit)
                        if (paceEval.indicator.isNotEmpty()) {
                            append(" ")
                            append(paceEval.indicator)
                        }
                    }
                    GridMetricCell(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        label = paceLabel,
                        value = RunningAnalyticsMath.formatPace(state.livePaceSecPerKm, unit),
                        accentColor = paceEval.color,
                        bgTintAlpha = paceEval.bgAlpha
                    )

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(WearGuardColors.HairlineBorder)
                    )

                    val hrBase = when {
                        state.isHrStuck -> "HR • STUCK"
                        state.currentZone in 1..5 -> "HR • Z${state.currentZone}"
                        else -> "HR BPM"
                    }
                    val hrLabel = if (hrEval.indicator.isNotEmpty()) "$hrBase ${hrEval.indicator}" else hrBase
                    GridMetricCell(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        label = hrLabel,
                        value = "${state.liveHrBpm ?: "--"}",
                        accentColor = hrEval.color,
                        bgTintAlpha = hrEval.bgAlpha
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(WearGuardColors.HairlineBorder)
                )

                // Center Hero Band: Total Exercise Time Since Routine Start
                val totalElapsedColor = if (state.isPaused) WearGuardColors.TextMuted else WearGuardColors.SignalLime
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "ELAPSED",
                        style = WearGuardType.MetricHeader.copy(
                            color = if (state.isPaused) WearGuardColors.TextMuted else WearGuardColors.TextSecondary
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = RunningAnalyticsMath.formatDuration(state.totalElapsedSec),
                        style = WearGuardType.CockpitSecondary.copy(
                            fontSize = 24.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = totalElapsedColor
                        ),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(WearGuardColors.HairlineBorder)
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val isTimed = state.isTimedBlock && state.blockRemainingSec != null
                    val leftLabel: String
                    val leftValue: String
                    val leftColor: Color
                    val leftBgAlpha: Float
                    when {
                        isTimed -> {
                            val rem = state.blockRemainingSec!!
                            leftLabel = "LEFT"
                            leftValue = RunningAnalyticsMath.formatDuration(rem)
                            leftColor = when {
                                state.isPaused -> WearGuardColors.TextMuted
                                rem <= 10L -> WearGuardColors.Zone3
                                else -> WearGuardColors.TextPrimary
                            }
                            leftBgAlpha = if (!state.isPaused && rem <= 10L) 0.14f else 0f
                        }
                        state.blockRemainingMeters != null -> {
                            leftLabel = "LEFT $distUnit"
                            leftValue = RunningAnalyticsMath.formatDistance(state.blockRemainingMeters, unit)
                            leftColor = if (state.isPaused) WearGuardColors.TextMuted else WearGuardColors.TextPrimary
                            leftBgAlpha = 0f
                        }
                        else -> {
                            val cadenceLow = state.targetCadenceFloorSpm != null &&
                                state.liveCadenceSpm in AlertHysteresisEngine.MIN_PLAUSIBLE_RUNNING_CADENCE_SPM until state.targetCadenceFloorSpm
                            leftLabel = "CADENCE"
                            leftValue = if (state.liveCadenceSpm > 0) "${state.liveCadenceSpm}" else "--"
                            leftColor = when {
                                state.isPaused -> WearGuardColors.TextMuted
                                cadenceLow -> WearGuardColors.Zone3
                                else -> WearGuardColors.TextPrimary
                            }
                            leftBgAlpha = if (!state.isPaused && cadenceLow) 0.14f else 0f
                        }
                    }

                    GridMetricCell(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        label = leftLabel,
                        value = leftValue,
                        accentColor = leftColor,
                        bgTintAlpha = leftBgAlpha
                    )

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(WearGuardColors.HairlineBorder)
                    )

                    val distSearchingZero = !state.isGpsLocked && state.totalDistanceMeters == 0.0
                    GridMetricCell(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        label = "DIST $distUnit",
                        value = RunningAnalyticsMath.formatDistance(state.totalDistanceMeters, unit),
                        accentColor = if (distSearchingZero) WearGuardColors.Zone3 else WearGuardColors.TextPrimary,
                        bgTintAlpha = 0f
                    )
                }
            }

            // Compact Bottom Footer: Active Alert Banner > Target Band > Cadence
            BottomCockpitFooter(state = state, targetBand = targetBand)
        }
    }
}

@Composable
private fun TopCockpitHeader(state: ActiveRunUiState) {
    when {
        state.isPaused -> StatusHeaderBadge("PAUSED", WearGuardColors.Zone3)
        else -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.padding(horizontal = 16.dp)
            ) {
                Text(
                    text = state.blockLabel.uppercase(),
                    style = WearGuardType.MetricHeader.copy(color = WearGuardColors.TextSecondary),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!state.hasGpsPermission) {
                    Text(
                        text = " • NO GPS",
                        style = WearGuardType.MetricHeader.copy(color = WearGuardColors.Zone5),
                        maxLines = 1,
                        softWrap = false
                    )
                } else if (!state.isGpsLocked) {
                    Text(
                        text = " • GPS...",
                        style = WearGuardType.MetricHeader.copy(color = WearGuardColors.Zone3),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusHeaderBadge(text: String, color: Color) {
    Box(
        modifier = Modifier
            .background(color.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
            .border(1.dp, color.copy(alpha = 0.75f), RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    ) {
        Text(
            text = text,
            style = WearGuardType.MetricHeader.copy(color = color),
            maxLines = 1
        )
    }
}

@Composable
private fun GridMetricCell(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    accentColor: Color,
    bgTintAlpha: Float
) {
    val labelColor = if (bgTintAlpha > 0f) accentColor else WearGuardColors.TextSecondary
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (bgTintAlpha > 0f) accentColor.copy(alpha = bgTintAlpha) else Color.Transparent)
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = label,
            style = WearGuardType.MetricHeader.copy(color = labelColor),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = value,
            style = WearGuardType.CockpitSecondary.copy(
                fontSize = 19.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Bold,
                color = accentColor
            ),
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun BottomCockpitFooter(
    state: ActiveRunUiState,
    targetBand: TargetBandDisplay?
) {
    when {
        state.activeAlertBanner != null -> {
            val alertColor = WearGuardColors.zoneColor(state.activeAlertZoneColor)
            Box(
                modifier = Modifier
                    .background(alertColor, RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = state.activeAlertBanner,
                    style = WearGuardType.MetricHeader.copy(color = WearGuardColors.BlackCanvas),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        targetBand != null -> {
            Box(
                modifier = Modifier
                    .background(targetBand.color.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
                    .border(1.dp, targetBand.color.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = targetBand.text,
                    style = WearGuardType.MetricHeader.copy(color = targetBand.color),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        state.liveCadenceSpm > 0 -> {
            val floor = state.targetCadenceFloorSpm
            val cadenceColor = if (floor != null && state.liveCadenceSpm < floor) {
                WearGuardColors.Zone3
            } else {
                WearGuardColors.TextSecondary
            }
            Text(
                text = "${state.liveCadenceSpm} SPM",
                style = WearGuardType.MetricHeader.copy(color = cadenceColor),
                maxLines = 1
            )
        }
        else -> {
            Text(
                text = state.runMode.name,
                style = WearGuardType.MetricHeader.copy(color = WearGuardColors.TextMuted),
                maxLines = 1
            )
        }
    }
}

private data class MetricEval(
    val color: Color,
    val bgAlpha: Float,
    val indicator: String,
    val isOffPlan: Boolean,
    val severity: Int // 0 = neutral/ok, 1 = amber/warning, 2 = orange/fast, 3 = red/hr breach
)

private fun evaluatePaceStatus(state: ActiveRunUiState): MetricEval {
    val pw = state.targetPaceWindow ?: return MetricEval(
        color = WearGuardColors.TextPrimary,
        bgAlpha = 0f,
        indicator = "",
        isOffPlan = false,
        severity = 0
    )
    val pace = state.livePaceSecPerKm ?: return MetricEval(
        color = WearGuardColors.TextSecondary,
        bgAlpha = 0f,
        indicator = "",
        isOffPlan = false,
        severity = 0
    )
    return when {
        pace < pw.minSecPerKm -> MetricEval(
            color = WearGuardColors.Zone4,
            bgAlpha = 0.20f,
            indicator = "▲",
            isOffPlan = true,
            severity = 2
        )
        pace > pw.maxSecPerKm -> MetricEval(
            color = WearGuardColors.Zone3,
            bgAlpha = 0.20f,
            indicator = "▼",
            isOffPlan = true,
            severity = 1
        )
        else -> MetricEval(
            color = WearGuardColors.SignalLime,
            bgAlpha = 0.10f,
            indicator = "✓",
            isOffPlan = false,
            severity = 0
        )
    }
}

private fun evaluateHrStatus(state: ActiveRunUiState): MetricEval {
    if (state.isHrStuck) {
        return MetricEval(
            color = WearGuardColors.Zone3,
            bgAlpha = 0.16f,
            indicator = "!",
            isOffPlan = false,
            severity = 1
        )
    }
    val hr = state.liveHrBpm
    val cap = state.targetHrCeilingBpm
    if (cap != null && hr != null) {
        return when {
            hr > cap -> MetricEval(
                color = WearGuardColors.Zone5,
                bgAlpha = 0.22f,
                indicator = "▲",
                isOffPlan = true,
                severity = 3
            )
            hr >= cap - 3 -> MetricEval(
                color = WearGuardColors.Zone3,
                bgAlpha = 0.16f,
                indicator = "!",
                isOffPlan = false,
                severity = 1
            )
            else -> MetricEval(
                color = WearGuardColors.SignalLime,
                bgAlpha = 0.10f,
                indicator = "✓",
                isOffPlan = false,
                severity = 0
            )
        }
    }
    val zoneColor = if (state.currentZone in 1..5) {
        WearGuardColors.zoneColor(state.currentZone)
    } else {
        WearGuardColors.TextPrimary
    }
    return MetricEval(
        color = zoneColor,
        bgAlpha = 0f,
        indicator = "",
        isOffPlan = false,
        severity = 0
    )
}

private fun resolvePlanRingColor(
    state: ActiveRunUiState,
    paceEval: MetricEval,
    hrEval: MetricEval
): Color {
    if (state.isPaused) return WearGuardColors.TextMuted

    val cadenceLow = state.targetCadenceFloorSpm != null &&
        state.liveCadenceSpm in AlertHysteresisEngine.MIN_PLAUSIBLE_RUNNING_CADENCE_SPM until state.targetCadenceFloorSpm

    return when {
        hrEval.severity == 3 -> WearGuardColors.Zone5
        paceEval.severity == 2 -> WearGuardColors.Zone4
        paceEval.severity == 1 || hrEval.severity == 1 || cadenceLow -> WearGuardColors.Zone3
        state.targetPaceWindow != null || state.targetHrCeilingBpm != null -> {
            val hasTelemetry = (state.targetPaceWindow != null && state.livePaceSecPerKm != null) ||
                (state.targetHrCeilingBpm != null && state.liveHrBpm != null)
            if (hasTelemetry) WearGuardColors.SignalLime
            else if (state.currentZone in 1..5) WearGuardColors.zoneColor(state.currentZone)
            else WearGuardColors.SignalLime
        }
        state.currentZone in 1..5 -> WearGuardColors.zoneColor(state.currentZone)
        else -> WearGuardColors.SignalLime
    }
}

@Composable
private fun TelemetryDetailPage(state: ActiveRunUiState) {
    val gpsText = when {
        !state.hasGpsPermission -> "NO PERM"
        state.isGpsLocked -> "±${state.gpsAccuracyMeters?.toInt() ?: 0}M"
        state.gpsAccuracyMeters != null -> "WEAK ±${state.gpsAccuracyMeters.toInt()}M"
        else -> "SEARCHING"
    }
    val gpsColor = when {
        !state.hasGpsPermission -> WearGuardColors.Zone5
        state.isGpsLocked -> WearGuardColors.SignalLime
        else -> WearGuardColors.Zone3
    }
    val cadenceText = if (state.liveCadenceSpm > 0) "${state.liveCadenceSpm} SPM" else "-- SPM"
    val cadenceColor = if (
        state.targetCadenceFloorSpm != null &&
        state.liveCadenceSpm in AlertHysteresisEngine.MIN_PLAUSIBLE_RUNNING_CADENCE_SPM until state.targetCadenceFloorSpm
    ) {
        WearGuardColors.Zone3
    } else {
        WearGuardColors.TextPrimary
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WearGuardColors.BlackCanvas)
            .padding(horizontal = 22.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "${state.runMode.name} // ${state.blockLabel.uppercase()}",
            style = WearGuardType.MetricHeader.copy(color = WearGuardColors.SignalLime),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            DetailMetric(
                label = "ELAPSED",
                value = RunningAnalyticsMath.formatDuration(state.totalElapsedSec)
            )
            DetailMetric(
                label = "CADENCE",
                value = cadenceText,
                valueColor = cadenceColor
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            DetailMetric(
                label = "AVG HR",
                value = "${state.avgHrBpm ?: "--"} BPM"
            )
            DetailMetric(
                label = "GPS",
                value = gpsText,
                valueColor = gpsColor
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "NEXT: ${state.nextBlockLabel?.uppercase() ?: "FINISH"}",
            style = WearGuardType.MetricHeader.copy(color = WearGuardColors.TextSecondary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DetailMetric(
    label: String,
    value: String,
    valueColor: Color = WearGuardColors.TextPrimary
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = WearGuardType.MetricHeader)
        Text(text = value, style = WearGuardType.CockpitSmall.copy(color = valueColor))
    }
}

@Composable
private fun ControlsPage(
    isPaused: Boolean,
    isVoiceMuted: Boolean,
    onPauseResume: () -> Unit,
    onSkip: () -> Unit,
    onToggleMute: () -> Unit,
    onEndRun: () -> Unit
) {
    var holdingEnd by remember { mutableStateOf(false) }
    var holdProgress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(holdingEnd) {
        if (holdingEnd) {
            val steps = 30
            val stepMs = 50L // 1.5 seconds total hold
            for (i in 1..steps) {
                delay(stepMs)
                holdProgress = i.toFloat() / steps.toFloat()
            }
            holdingEnd = false
            holdProgress = 0f
            onEndRun()
        } else {
            holdProgress = 0f
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WearGuardColors.BlackCanvas)
            .padding(horizontal = 20.dp, vertical = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically)
    ) {
        Button(
            onClick = onPauseResume,
            modifier = Modifier.fillMaxWidth().height(38.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isPaused) WearGuardColors.SignalLime else WearGuardColors.ElevatedSurface,
                contentColor = if (isPaused) WearGuardColors.SignalLimeInk else WearGuardColors.TextPrimary
            ),
            label = { Text(if (isPaused) "RESUME" else "PAUSE") }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledTonalButton(
                onClick = onSkip,
                modifier = Modifier.weight(1f).height(38.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = WearGuardColors.SurfaceCard,
                    contentColor = WearGuardColors.TextPrimary
                ),
                label = { Text("NEXT") }
            )
            FilledTonalButton(
                onClick = onToggleMute,
                modifier = Modifier.weight(1f).height(38.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = WearGuardColors.SurfaceCard,
                    contentColor = if (isVoiceMuted) WearGuardColors.Zone3 else WearGuardColors.TextPrimary
                ),
                label = { Text(if (isVoiceMuted) "MUTED" else "VOICE ON") }
            )
        }

        // Long-press-to-End safety button (prevents accidental sweaty tap ends)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .background(WearGuardColors.Zone5.copy(alpha = 0.16f), RoundedCornerShape(20.dp))
                .border(1.dp, WearGuardColors.Zone5, RoundedCornerShape(20.dp))
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        holdingEnd = true
                        waitForUpOrCancellation()
                        holdingEnd = false
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (holdProgress > 0f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawRect(
                        color = WearGuardColors.Zone5.copy(alpha = 0.5f),
                        size = Size(size.width * holdProgress, size.height)
                    )
                }
            }
            Text(
                text = if (holdingEnd) "HOLD TO END..." else "HOLD TO END RUN",
                style = WearGuardType.MetricHeader.copy(color = WearGuardColors.Zone5)
            )
        }
    }
}

@Composable
private fun AmbientCockpit(state: ActiveRunUiState) {
    // Low-power Always-On Display: pure black, thin hairline outline, omit seconds & animations
    val elapsedMins = state.totalElapsedSec / 60L
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            drawCircle(
                color = Color(0xFF444B55),
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = "${state.liveHrBpm ?: "--"} BPM  Z${state.currentZone}",
                style = WearGuardType.CockpitSmall.copy(color = Color(0xFFB0B7C0))
            )
            Text(
                text = RunningAnalyticsMath.formatPace(state.livePaceSecPerKm, state.distanceUnit),
                style = WearGuardType.CockpitPrimary.copy(color = Color(0xFFE2E6EC))
            )
            Text(
                text = "${elapsedMins}M  |  ${RunningAnalyticsMath.formatDistance(state.totalDistanceMeters, state.distanceUnit, decimals = 1)} ${RunningAnalyticsMath.unitLabel(state.distanceUnit)}",
                style = WearGuardType.MetricHeader.copy(color = Color(0xFF8E97A4))
            )
        }
    }
}

private data class TargetBandDisplay(
    val text: String,
    val color: Color
)

private fun buildTargetBand(state: ActiveRunUiState, unit: DistanceUnit): TargetBandDisplay? {
    val pw = state.targetPaceWindow
    val hrCap = state.targetHrCeilingBpm
    val pace = state.livePaceSecPerKm
    val hr = state.liveHrBpm

    if (pw != null) {
        val fastStr = RunningAnalyticsMath.formatPace(pw.minSecPerKm, unit)
        val slowStr = RunningAnalyticsMath.formatPace(pw.maxSecPerKm, unit)
        val color = when {
            hrCap != null && hr != null && hr > hrCap -> WearGuardColors.Zone5
            pace == null -> WearGuardColors.Zone2
            pace < pw.minSecPerKm -> WearGuardColors.Zone4
            pace > pw.maxSecPerKm -> WearGuardColors.Zone3
            else -> WearGuardColors.SignalLime
        }
        val prefix = when {
            hrCap != null && hr != null && hr > hrCap -> "HR HIGH • "
            pace != null && pace < pw.minSecPerKm -> "FAST • "
            pace != null && pace > pw.maxSecPerKm -> "SLOW • "
            else -> ""
        }
        return TargetBandDisplay("${prefix}TGT $fastStr–$slowStr", color)
    }

    if (hrCap != null) {
        val over = hr != null && hr > hrCap
        val zPrefix = state.targetZone?.let { "Z$it " } ?: ""
        return TargetBandDisplay(
            text = "${zPrefix}CAP $hrCap BPM",
            color = if (over) WearGuardColors.Zone5 else WearGuardColors.Zone2
        )
    }

    return null
}
