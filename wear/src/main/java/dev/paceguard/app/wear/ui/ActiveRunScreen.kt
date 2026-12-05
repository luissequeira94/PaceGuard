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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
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
import dev.paceguard.shared.engine.RunningAnalyticsMath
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
        HorizontalPager(state = pagerState) { page ->
            ScreenScaffold {
                when (page) {
                    0 -> PrimaryCockpitPage(state = state)
                    1 -> TelemetryDetailPage(state = state)
                    else -> ControlsPage(
                        state = state,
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
    val zoneColor = if (state.currentZone in 1..5) {
        WearGuardColors.zoneColor(state.currentZone)
    } else {
        WearGuardColors.SignalLime
    }

    val centerMetric = if (state.isTimedBlock && state.blockRemainingSec != null) {
        RunningAnalyticsMath.formatDuration(state.blockRemainingSec)
    } else {
        RunningAnalyticsMath.formatPace(state.livePaceSecPerKm)
    }

    val centerUnit = if (state.isTimedBlock && state.blockRemainingSec != null) {
        state.blockLabel.uppercase()
    } else {
        "/KM  //  ${state.blockLabel.uppercase()}"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(WearGuardColors.BlackCanvas),
        contentAlignment = Alignment.Center
    ) {
        // Outer circular bezel progress arc (functional block progress + zone status color)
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
                color = if (state.isPaused) WearGuardColors.TextMuted else zoneColor,
                startAngle = -90f,
                sweepAngle = 360f * state.blockProgressFraction.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokeW, cap = StrokeCap.Butt)
            )
        }

        // Max 3 Metrics: HR + Zone (top), Pace or Countdown (center), Cadence/Dist (bottom)
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .background(zoneColor.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
                    .border(1.dp, zoneColor.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${state.liveHrBpm ?: "--"} BPM  Z${state.currentZone}",
                    style = WearGuardType.CockpitSmall.copy(color = zoneColor)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = if (state.isPaused) "PAUSED" else centerMetric,
                style = WearGuardType.CockpitPrimary
            )
            Text(
                text = centerUnit,
                style = WearGuardType.MetricHeader,
                maxLines = 1
            )

            Spacer(modifier = Modifier.height(6.dp))

            val bottomText = if (state.liveCadenceSpm > 0) {
                "${state.liveCadenceSpm} SPM"
            } else {
                "${"%.2f".format(state.totalDistanceMeters / 1000.0)} KM"
            }
            Text(
                text = bottomText,
                style = WearGuardType.CockpitSecondary.copy(color = WearGuardColors.TextSecondary)
            )

            if (state.activeAlertBanner != null) {
                Spacer(modifier = Modifier.height(4.dp))
                val alertColor = WearGuardColors.zoneColor(state.activeAlertZoneColor)
                Box(
                    modifier = Modifier
                        .background(alertColor, RoundedCornerShape(4.dp))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = state.activeAlertBanner,
                        style = WearGuardType.MetricHeader.copy(color = WearGuardColors.BlackCanvas),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun TelemetryDetailPage(state: ActiveRunUiState) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WearGuardColors.BlackCanvas)
            .padding(horizontal = 22.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "${state.runMode.name} // ${state.blockLabel.uppercase()}",
            style = WearGuardType.MetricHeader.copy(color = WearGuardColors.SignalLime),
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            DetailMetric("ELAPSED", RunningAnalyticsMath.formatDuration(state.totalElapsedSec))
            DetailMetric("DIST", "%.2f KM".format(state.totalDistanceMeters / 1000.0))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            DetailMetric("PACE", RunningAnalyticsMath.formatPace(state.livePaceSecPerKm))
            DetailMetric("AVG HR", "${state.avgHrBpm ?: "--"} BPM")
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "NEXT: ${state.nextBlockLabel?.uppercase() ?: "FINISH"}",
            style = WearGuardType.MetricHeader.copy(color = WearGuardColors.TextSecondary),
            maxLines = 1
        )
    }
}

@Composable
private fun DetailMetric(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = WearGuardType.MetricHeader)
        Text(text = value, style = WearGuardType.CockpitSmall)
    }
}

@Composable
private fun ControlsPage(
    state: ActiveRunUiState,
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
                containerColor = if (state.isPaused) WearGuardColors.SignalLime else WearGuardColors.ElevatedSurface,
                contentColor = if (state.isPaused) WearGuardColors.SignalLimeInk else WearGuardColors.TextPrimary
            ),
            label = { Text(if (state.isPaused) "RESUME" else "PAUSE") }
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
                    contentColor = if (state.isVoiceMuted) WearGuardColors.Zone3 else WearGuardColors.TextPrimary
                ),
                label = { Text(if (state.isVoiceMuted) "MUTED" else "VOICE ON") }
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
                text = RunningAnalyticsMath.formatPace(state.livePaceSecPerKm),
                style = WearGuardType.CockpitPrimary.copy(color = Color(0xFFE2E6EC))
            )
            Text(
                text = "${elapsedMins}M  |  ${"%.1f".format(state.totalDistanceMeters / 1000.0)} KM",
                style = WearGuardType.MetricHeader.copy(color = Color(0xFF8E97A4))
            )
        }
    }
}
