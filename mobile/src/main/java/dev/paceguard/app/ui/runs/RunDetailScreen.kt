package dev.paceguard.app.ui.runs

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paceguard.app.ui.charts.HrZoneDistributionBar
import dev.paceguard.app.ui.charts.IntervalSplitBarChart
import dev.paceguard.app.ui.charts.PaceHrDualSparkline
import dev.paceguard.app.ui.theme.InstrumentCard
import dev.paceguard.app.ui.theme.MetricCell
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.ResponsiveGrid
import dev.paceguard.app.ui.theme.SectionHeader
import dev.paceguard.app.ui.theme.StatusPill
import dev.paceguard.app.ui.theme.TacticalOutlinedButton
import dev.paceguard.app.ui.theme.TacticalPrimaryButton
import dev.paceguard.app.ui.theme.ZoneBadge
import dev.paceguard.shared.engine.RunningAnalyticsMath

private val PAIN_AREAS = listOf("NONE", "CALVES", "OUTER ANKLE", "ACHILLES", "KNEES", "BREATHING")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RunDetailScreen(
    runId: String,
    viewModel: RunsViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val run by viewModel.observeRun(runId).collectAsStateWithLifecycle(initialValue = null)
    val shoes by viewModel.footwear.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()

    val currentRun = run
    if (currentRun == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(PaceGuardColors.Canvas)
                .padding(16.dp)
        ) {
            TacticalOutlinedButton(text = "BACK", onClick = onBack)
            Spacer(modifier = Modifier.height(16.dp))
            Text(text = "SESSION NOT FOUND", style = PaceGuardType.SectionHeader)
        }
        return
    }

    val selectedPain = remember(currentRun.id) {
        mutableStateListOf<String>().apply {
            val initial = currentRun.painTagsCsv.split(",").filter { it.isNotBlank() }
            if (initial.isEmpty()) add("NONE") else addAll(initial)
        }
    }
    var selectedRpe by remember(currentRun.id) { mutableStateOf(currentRun.rpe) }
    var selectedFootwearId by remember(currentRun.id) { mutableStateOf(currentRun.footwearId) }
    var notes by remember(currentRun.id) { mutableStateOf(currentRun.notes) }

    LaunchedEffect(currentRun.painTagsCsv, currentRun.rpe, currentRun.footwearId, currentRun.notes) {
        selectedRpe = currentRun.rpe
        selectedFootwearId = currentRun.footwearId
        notes = currentRun.notes
    }

    val slices = remember(currentRun.zoneSlicesJson) { viewModel.decodeSlices(currentRun.zoneSlicesJson) }
    val hrSeries = remember(currentRun.hrSeriesJson) { viewModel.decodeHrSeries(currentRun.hrSeriesJson) }
    val speedSeries = remember(currentRun.speedSeriesJson) { viewModel.decodeSpeedSeries(currentRun.speedSeriesJson) }
    val splits = remember(currentRun.splitsJson) { viewModel.decodeSplits(currentRun.splitsJson) }
    val alerts = remember(currentRun.alertsJson) { viewModel.decodeAlerts(currentRun.alertsJson) }

    val durSec = if (currentRun.activeDurationSec > 0L) {
        currentRun.activeDurationSec
    } else {
        ((currentRun.endEpochMs - currentRun.startEpochMs) / 1000L).coerceAtLeast(0L)
    }
    val overstriding = RunningAnalyticsMath.isOverstriding(
        currentRun.estimatedStrideMeters,
        profile.strideLengthCeilingMeters
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PaceGuardColors.Canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                TacticalOutlinedButton(text = "BACK", onClick = onBack)
                Spacer(modifier = Modifier.weight(1f))
                StatusPill(text = currentRun.sourceAppLabel, color = PaceGuardColors.SignalLime)
                StatusPill(text = currentRun.runMode, color = PaceGuardColors.TextSecondary)
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = currentRun.workoutName.uppercase(),
                style = PaceGuardType.MaterialTypography.headlineMedium
            )
        }

        // Core Telemetry Grid
        item {
            InstrumentCard {
                ResponsiveGrid(
                    normalColumns = 3,
                    largeFontColumns = 2,
                    horizontalSpacing = 10.dp,
                    verticalSpacing = 12.dp,
                    items = listOf(
                        { cellMod ->
                            MetricCell(
                                label = "DISTANCE",
                                value = RunningAnalyticsMath.formatDistance(currentRun.distanceMeters, profile.distanceUnit),
                                unit = RunningAnalyticsMath.unitLabel(profile.distanceUnit),
                                valueStyle = PaceGuardType.NumericCard,
                                modifier = cellMod
                            )
                        },
                        { cellMod ->
                            MetricCell(
                                label = "DURATION",
                                value = RunningAnalyticsMath.formatDuration(durSec),
                                valueStyle = PaceGuardType.NumericCard,
                                modifier = cellMod
                            )
                        },
                        { cellMod ->
                            MetricCell(
                                label = "AVG PACE",
                                value = RunningAnalyticsMath.formatPace(currentRun.avgPaceSecPerKm, profile.distanceUnit),
                                unit = RunningAnalyticsMath.paceUnitLabel(profile.distanceUnit),
                                valueStyle = PaceGuardType.NumericCard,
                                modifier = cellMod
                            )
                        },
                        { cellMod ->
                            MetricCell(
                                label = "AVG HR",
                                value = currentRun.avgHrBpm?.toString() ?: "--",
                                unit = "BPM",
                                valueColor = PaceGuardColors.Zone2,
                                valueStyle = PaceGuardType.NumericCard,
                                modifier = cellMod
                            )
                        },
                        { cellMod ->
                            MetricCell(
                                label = "MAX HR",
                                value = currentRun.maxHrBpm?.toString() ?: "--",
                                unit = "BPM",
                                valueStyle = PaceGuardType.NumericCard,
                                modifier = cellMod
                            )
                        },
                        { cellMod ->
                            MetricCell(
                                label = "CADENCE",
                                value = currentRun.avgCadenceSpm?.toString() ?: "--",
                                unit = "SPM",
                                valueStyle = PaceGuardType.NumericCard,
                                modifier = cellMod
                            )
                        }
                    )
                )
            }
        }

        // Efficiency & Biomechanics
        item {
            InstrumentCard {
                SectionHeader(
                    title = "AEROBIC EFFICIENCY & STRIDE",
                    trailing = {
                        if (overstriding) {
                            ZoneBadge(text = "OVERSTRIDE FLAG", color = PaceGuardColors.Zone4)
                        }
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
                ResponsiveGrid(
                    normalColumns = 3,
                    largeFontColumns = 2,
                    horizontalSpacing = 10.dp,
                    verticalSpacing = 12.dp,
                    items = listOf(
                        { cellMod ->
                            MetricCell(
                                label = "EFFICIENCY (EF)",
                                value = currentRun.efficiencyFactor?.let { "%.2f".format(it) } ?: "--",
                                valueStyle = PaceGuardType.NumericCard,
                                modifier = cellMod
                            )
                        },
                        { cellMod ->
                            MetricCell(
                                label = "CARDIAC DRIFT",
                                value = currentRun.cardiacDriftPct?.let { "%+.1f%%".format(it) } ?: "--",
                                valueColor = if ((currentRun.cardiacDriftPct ?: 0.0) > 5.0) {
                                    PaceGuardColors.Zone3
                                } else {
                                    PaceGuardColors.TextPrimary
                                },
                                valueStyle = PaceGuardType.NumericCard,
                                modifier = cellMod
                            )
                        },
                        { cellMod ->
                            MetricCell(
                                label = "EST. STRIDE",
                                value = currentRun.estimatedStrideMeters?.let { "%.2f".format(it) } ?: "--",
                                unit = "M",
                                valueColor = if (overstriding) PaceGuardColors.Zone4 else PaceGuardColors.TextPrimary,
                                valueStyle = PaceGuardType.NumericCard,
                                modifier = cellMod
                            )
                        }
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "CONFIGURED STRIDE CEILING ${"%.2f".format(profile.strideLengthCeilingMeters)} M",
                    style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextMuted)
                )
            }
        }

        // HR Zones
        item {
            InstrumentCard {
                SectionHeader(title = "HR ZONE DISTRIBUTION")
                Spacer(modifier = Modifier.height(10.dp))
                HrZoneDistributionBar(slices = slices, compact = false)
            }
        }

        // Pace vs HR Sparkline
        if (hrSeries.size >= 2 || speedSeries.size >= 2) {
            item {
                InstrumentCard {
                    PaceHrDualSparkline(hrSeries = hrSeries, speedSeries = speedSeries)
                }
            }
        }

        // Interval Splits
        if (splits.isNotEmpty()) {
            item {
                InstrumentCard {
                    SectionHeader(title = "STRUCTURED INTERVAL SPLITS (${splits.size})")
                    Spacer(modifier = Modifier.height(10.dp))
                    IntervalSplitBarChart(splits = splits, distanceUnit = profile.distanceUnit)
                }
            }
        }

        // Guardrail Alerts Summary
        if (alerts.isNotEmpty()) {
            item {
                InstrumentCard {
                    SectionHeader(title = "GUARDRAIL ALERTS (${alerts.size})")
                    Spacer(modifier = Modifier.height(8.dp))
                    alerts.take(8).forEach { alert ->
                        Text(
                            text = "[${alert.type}] ${alert.message}",
                            style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                        )
                    }
                }
            }
        }

        // Subjective Log + Footwear
        item {
            InstrumentCard {
                SectionHeader(title = "POST-RUN SUBJECTIVE LOG")
                Spacer(modifier = Modifier.height(10.dp))

                Text(text = "PAIN / SORENESS", style = PaceGuardType.MetricHeader)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PAIN_AREAS.forEach { area ->
                        val active = area in selectedPain
                        SelectableChip(
                            label = area,
                            selected = active,
                            onClick = {
                                if (area == "NONE") {
                                    selectedPain.clear()
                                    selectedPain.add("NONE")
                                } else {
                                    selectedPain.remove("NONE")
                                    if (active) selectedPain.remove(area) else selectedPain.add(area)
                                    if (selectedPain.isEmpty()) selectedPain.add("NONE")
                                }
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(text = "RPE (1–10)", style = PaceGuardType.MetricHeader)
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..10).chunked(5).forEach { rowValues ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            rowValues.forEach { value ->
                                val active = selectedRpe == value
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { selectedRpe = if (active) null else value },
                                    shape = RoundedCornerShape(4.dp),
                                    color = if (active) PaceGuardColors.SignalLime else PaceGuardColors.ElevatedSurface,
                                    border = BorderStroke(1.dp, PaceGuardColors.HairlineBorder)
                                ) {
                                    Box(
                                        modifier = Modifier.padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = value.toString(),
                                            maxLines = 1,
                                            style = PaceGuardType.NumericSmall.copy(
                                                color = if (active) PaceGuardColors.SignalLimeInk else PaceGuardColors.TextPrimary
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (shoes.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = "FOOTWEAR", style = PaceGuardType.MetricHeader)
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        shoes.filter { !it.isRetired || it.id == selectedFootwearId }.forEach { shoe ->
                            val shoeDist = RunningAnalyticsMath.kmToUnit(shoe.initialKm + shoe.loggedKm, profile.distanceUnit)
                            val unitLbl = RunningAnalyticsMath.unitLabel(profile.distanceUnit)
                            SelectableChip(
                                label = "${shoe.modelName} (${"%.0f".format(shoeDist)} $unitLbl)",
                                selected = selectedFootwearId == shoe.id,
                                onClick = {
                                    selectedFootwearId = if (selectedFootwearId == shoe.id) null else shoe.id
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("RUN NOTES", style = PaceGuardType.MetricHeader) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = PaceGuardColors.SignalLime,
                        unfocusedBorderColor = PaceGuardColors.HairlineBorder,
                        focusedTextColor = PaceGuardColors.TextPrimary,
                        unfocusedTextColor = PaceGuardColors.TextPrimary
                    ),
                    minLines = 2
                )

                Spacer(modifier = Modifier.height(12.dp))
                TacticalOutlinedButton(
                    text = "SAVE SUBJECTIVE LOG",
                    onClick = {
                        viewModel.updateSubjectiveLog(
                            run = currentRun,
                            painTags = selectedPain.toList(),
                            rpe = selectedRpe,
                            footwearId = selectedFootwearId,
                            notes = notes
                        )
                        Toast.makeText(context, "LOG SAVED", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = PaceGuardColors.SignalLime,
                    contentColor = PaceGuardColors.SignalLime
                )
            }
        }

        // AI Coach Export
        item {
            TacticalPrimaryButton(
                text = "COPY TELEMETRY PROMPT",
                onClick = {
                    val savedRun = currentRun.copy(
                        painTagsCsv = selectedPain.joinToString(","),
                        rpe = selectedRpe,
                        footwearId = selectedFootwearId,
                        notes = notes
                    )
                    val prompt = viewModel.generateCoachPrompt(savedRun)
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("PaceGuard Coaching Telemetry", prompt))
                    Toast.makeText(context, "COPIED TO CLIPBOARD", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(4.dp),
        color = if (selected) PaceGuardColors.SignalLime.copy(alpha = 0.16f) else PaceGuardColors.ElevatedSurface,
        border = BorderStroke(
            1.dp,
            if (selected) PaceGuardColors.SignalLime else PaceGuardColors.HairlineBorder
        )
    ) {
        Text(
            text = label.uppercase(),
            style = PaceGuardType.MetricHeader.copy(
                color = if (selected) PaceGuardColors.SignalLime else PaceGuardColors.TextSecondary
            ),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}
