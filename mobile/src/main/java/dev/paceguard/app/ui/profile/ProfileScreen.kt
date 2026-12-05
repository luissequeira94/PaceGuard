package dev.paceguard.app.ui.profile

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paceguard.app.data.prefs.IntervalsIcuConfig
import dev.paceguard.app.ui.theme.AdaptiveButtonPair
import dev.paceguard.app.ui.theme.InstrumentCard
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.ResponsiveGrid
import dev.paceguard.app.ui.theme.SectionHeader
import dev.paceguard.app.ui.theme.StatusPill
import dev.paceguard.app.ui.theme.TacticalOutlinedButton
import dev.paceguard.app.ui.theme.TacticalPrimaryButton
import dev.paceguard.app.ui.theme.ZoneBadge
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.model.DataSourceTag
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.TorsionalFeel
import dev.paceguard.shared.model.ZoneBound
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val SYNC_WINDOW_OPTIONS = listOf(7, 14, 21, 30)
private val SYNC_CADENCE_HOURS_OPTIONS = listOf(2, 3, 4, 6)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(viewModel: ProfileViewModel) {
    val context = LocalContext.current
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val zones by viewModel.zones.collectAsStateWithLifecycle()
    val rules by viewModel.alertRules.collectAsStateWithLifecycle()
    val intervalsConfig by viewModel.intervalsConfig.collectAsStateWithLifecycle()
    val isSyncingIntervals by viewModel.isSyncingIntervals.collectAsStateWithLifecycle()
    val intervalsStatusMsg by viewModel.intervalsStatusMessage.collectAsStateWithLifecycle()
    val shoes by viewModel.footwear.collectAsStateWithLifecycle()

    val unit = profile.distanceUnit
    val unitLabel = RunningAnalyticsMath.unitLabel(unit)
    val paceUnitLabel = RunningAnalyticsMath.paceUnitLabel(unit)

    var ageText by remember { mutableStateOf(profile.age.toString()) }
    var heightText by remember { mutableStateOf(profile.heightCm.toString()) }
    var weightText by remember { mutableStateOf("%.1f".format(profile.weightKg)) }
    var rhrText by remember { mutableStateOf(profile.restingHr.toString()) }
    var maxHrText by remember { mutableStateOf(profile.maxHr.toString()) }
    var lthrText by remember { mutableStateOf(profile.lthrBpm?.toString() ?: "") }
    var cadenceText by remember { mutableStateOf(profile.targetCadenceFloorSpm.toString()) }
    var strideText by remember { mutableStateOf("%.2f".format(profile.strideLengthCeilingMeters)) }
    var goalText by remember { mutableStateOf(profile.primaryGoal) }
    var footstrikeText by remember { mutableStateOf(profile.footstrikeNotes) }
    var injuryText by remember { mutableStateOf(profile.injuryNotes) }
    var selectedUnit by remember { mutableStateOf(profile.distanceUnit) }

    var breachSecText by remember { mutableStateOf(rules.breachDurationSec.toString()) }
    var cooldownSecText by remember { mutableStateOf(rules.cooldownSec.toString()) }
    var autoPauseEnabled by remember { mutableStateOf(rules.autoPauseEnabled) }

    LaunchedEffect(profile) {
        ageText = profile.age.toString()
        heightText = profile.heightCm.toString()
        weightText = "%.1f".format(profile.weightKg)
        rhrText = profile.restingHr.toString()
        maxHrText = profile.maxHr.toString()
        lthrText = profile.lthrBpm?.toString() ?: ""
        cadenceText = profile.targetCadenceFloorSpm.toString()
        strideText = "%.2f".format(profile.strideLengthCeilingMeters)
        goalText = profile.primaryGoal
        footstrikeText = profile.footstrikeNotes
        injuryText = profile.injuryNotes
        selectedUnit = profile.distanceUnit
    }

    LaunchedEffect(rules) {
        breachSecText = rules.breachDurationSec.toString()
        cooldownSecText = rules.cooldownSec.toString()
        autoPauseEnabled = rules.autoPauseEnabled
    }

    var showAthleteProfile by remember { mutableStateOf(false) }
    var showAddShoe by remember { mutableStateOf(false) }
    var showZoneEditor by remember { mutableStateOf(false) }
    var showIntervals by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PaceGuardColors.Canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeader(
                title = "ATHLETE PHYSIOLOGY",
                trailing = {
                    TacticalOutlinedButton(
                        text = if (showAthleteProfile) "HIDE" else "EDIT",
                        onClick = { showAthleteProfile = !showAthleteProfile }
                    )
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard(elevated = showAthleteProfile) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = "WT: ${profile.weightSource.name} // RHR: ${profile.restingHrSource.name}"
                    )
                    StatusPill(
                        text = "UNITS: $unitLabel",
                        color = PaceGuardColors.SignalLime
                    )
                    if (rules.autoPauseEnabled) {
                        StatusPill(text = "AUTO-PAUSE ON", color = PaceGuardColors.Zone2)
                    }
                    profile.thresholdPaceSecPerKm?.let { tp ->
                        StatusPill(
                            text = "THRESHOLD PACE: ${RunningAnalyticsMath.formatPace(tp, unit)} $paceUnitLabel",
                            color = PaceGuardColors.Zone2
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "AGE ${profile.age} • ${profile.heightCm} CM • ${"%.1f".format(profile.weightKg)} KG",
                    style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextPrimary)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "RHR ${profile.restingHr} • MAX ${profile.maxHr}${profile.lthrBpm?.let { " • LTHR $it" } ?: ""} BPM",
                    style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextPrimary)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "CADENCE ${profile.targetCadenceFloorSpm}+ SPM • STRIDE ≤ ${"%.2f".format(profile.strideLengthCeilingMeters)} M",
                    style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                )
                if (showAthleteProfile) {
                    Spacer(modifier = Modifier.height(12.dp))
                    ResponsiveGrid(
                        normalColumns = 3,
                        largeFontColumns = 2,
                        horizontalSpacing = 8.dp,
                        verticalSpacing = 8.dp,
                        items = listOf(
                            { mod ->
                                ProfileNumberField(
                                    value = ageText,
                                    onValueChange = { ageText = it.filter(Char::isDigit) },
                                    label = "AGE",
                                    modifier = mod
                                )
                            },
                            { mod ->
                                ProfileNumberField(
                                    value = heightText,
                                    onValueChange = { heightText = it.filter(Char::isDigit) },
                                    label = "HEIGHT (CM)",
                                    modifier = mod
                                )
                            },
                            { mod ->
                                ProfileNumberField(
                                    value = weightText,
                                    onValueChange = { weightText = it },
                                    label = "WEIGHT (KG)",
                                    modifier = mod,
                                    decimal = true
                                )
                            },
                            { mod ->
                                ProfileNumberField(
                                    value = rhrText,
                                    onValueChange = { rhrText = it.filter(Char::isDigit) },
                                    label = "RESTING HR",
                                    modifier = mod
                                )
                            },
                            { mod ->
                                ProfileNumberField(
                                    value = maxHrText,
                                    onValueChange = { maxHrText = it.filter(Char::isDigit) },
                                    label = "MAX HR",
                                    modifier = mod
                                )
                            },
                            { mod ->
                                ProfileNumberField(
                                    value = lthrText,
                                    onValueChange = { lthrText = it.filter(Char::isDigit) },
                                    label = "LTHR (OPT)",
                                    modifier = mod
                                )
                            }
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ResponsiveGrid(
                        normalColumns = 2,
                        largeFontColumns = 2,
                        horizontalSpacing = 8.dp,
                        verticalSpacing = 8.dp,
                        items = listOf(
                            { mod ->
                                ProfileNumberField(
                                    value = cadenceText,
                                    onValueChange = { cadenceText = it.filter(Char::isDigit) },
                                    label = "CADENCE FLOOR",
                                    modifier = mod
                                )
                            },
                            { mod ->
                                ProfileNumberField(
                                    value = strideText,
                                    onValueChange = { strideText = it },
                                    label = "STRIDE CAP (M)",
                                    modifier = mod,
                                    decimal = true
                                )
                            }
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ProfileTextField(value = goalText, onValueChange = { goalText = it }, label = "PRIMARY GOAL")
                    Spacer(modifier = Modifier.height(8.dp))
                    ProfileTextField(value = footstrikeText, onValueChange = { footstrikeText = it }, label = "FOOTSTRIKE NOTES")
                    Spacer(modifier = Modifier.height(8.dp))
                    ProfileTextField(value = injuryText, onValueChange = { injuryText = it }, label = "INJURY / TENDON NOTES")
                    Spacer(modifier = Modifier.height(10.dp))
                    ResponsiveGrid(
                        normalColumns = 2,
                        largeFontColumns = 2,
                        horizontalSpacing = 8.dp,
                        verticalSpacing = 8.dp,
                        items = listOf(
                            { mod ->
                                ProfileNumberField(
                                    value = breachSecText,
                                    onValueChange = { breachSecText = it.filter(Char::isDigit) },
                                    label = "ALERT BREACH (S)",
                                    modifier = mod
                                )
                            },
                            { mod ->
                                ProfileNumberField(
                                    value = cooldownSecText,
                                    onValueChange = { cooldownSecText = it.filter(Char::isDigit) },
                                    label = "COOLDOWN (S)",
                                    modifier = mod
                                )
                            }
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("DISTANCE UNIT", style = PaceGuardType.MetricHeader)
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DistanceUnit.entries.forEach { opt ->
                            val isSelected = selectedUnit == opt
                            Surface(
                                modifier = Modifier.clickable { selectedUnit = opt },
                                shape = RoundedCornerShape(4.dp),
                                color = if (isSelected) PaceGuardColors.SignalLime.copy(alpha = 0.16f) else PaceGuardColors.SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) PaceGuardColors.SignalLime else PaceGuardColors.HairlineBorder
                                )
                            ) {
                                Text(
                                    text = if (opt == DistanceUnit.KM) "KILOMETERS (KM)" else "MILES (MI)",
                                    style = PaceGuardType.MetricHeader.copy(
                                        color = if (isSelected) PaceGuardColors.SignalLime else PaceGuardColors.TextSecondary
                                    ),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "AUTO-PAUSE WATCH WHEN STOPPED",
                            style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary),
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = autoPauseEnabled,
                            onCheckedChange = { autoPauseEnabled = it }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    TacticalPrimaryButton(
                        text = "SAVE ATHLETE PROFILE",
                        onClick = {
                            val newWeight = weightText.toDoubleOrNull() ?: profile.weightKg
                            val newRhr = rhrText.toIntOrNull() ?: profile.restingHr
                            val updated = profile.copy(
                                age = ageText.toIntOrNull() ?: profile.age,
                                heightCm = heightText.toIntOrNull() ?: profile.heightCm,
                                weightKg = newWeight,
                                weightSource = if (newWeight != profile.weightKg) DataSourceTag.MANUAL else profile.weightSource,
                                restingHr = newRhr,
                                restingHrSource = if (newRhr != profile.restingHr) DataSourceTag.MANUAL else profile.restingHrSource,
                                maxHr = maxHrText.toIntOrNull() ?: profile.maxHr,
                                lthrBpm = lthrText.toIntOrNull(),
                                targetCadenceFloorSpm = cadenceText.toIntOrNull() ?: profile.targetCadenceFloorSpm,
                                strideLengthCeilingMeters = strideText.toDoubleOrNull() ?: profile.strideLengthCeilingMeters,
                                primaryGoal = goalText,
                                footstrikeNotes = footstrikeText,
                                injuryNotes = injuryText,
                                distanceUnit = selectedUnit
                            )
                            viewModel.saveProfile(updated)
                            viewModel.saveAlertRules(
                                rules.copy(
                                    breachDurationSec = (breachSecText.toIntOrNull() ?: 12).coerceIn(3, 60),
                                    cooldownSec = (cooldownSecText.toIntOrNull() ?: 45).coerceIn(10, 300),
                                    autoPauseEnabled = autoPauseEnabled
                                )
                            )
                            showAthleteProfile = false
                            Toast.makeText(context, "PROFILE SAVED", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Calibrated HR Zones
        item {
            val zoneSourceTag = zones.sourceLabel ?: if (zones.isManualOverride) "MANUAL" else "KARVONEN HRR"
            SectionHeader(
                title = "HR ZONES ($zoneSourceTag)",
                trailing = {
                    TacticalOutlinedButton(
                        text = if (showZoneEditor) "DONE" else "EDIT ZONES",
                        onClick = { showZoneEditor = !showZoneEditor }
                    )
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard {
                zones.asList().forEach { bound ->
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        ZoneBadge(
                            text = "Z${bound.zone} ${bound.label}",
                            color = PaceGuardColors.zoneColor(bound.zone)
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            text = "${bound.minBpm}–${bound.maxBpm} BPM",
                            style = PaceGuardType.NumericMedium
                        )
                    }
                }

                if (showZoneEditor) {
                    Spacer(modifier = Modifier.height(10.dp))
                    var z1Max by remember(zones) { mutableStateOf(zones.z1.maxBpm.toString()) }
                    var z2Max by remember(zones) { mutableStateOf(zones.z2.maxBpm.toString()) }
                    var z3Max by remember(zones) { mutableStateOf(zones.z3.maxBpm.toString()) }
                    var z4Max by remember(zones) { mutableStateOf(zones.z4.maxBpm.toString()) }
                    var z5Max by remember(zones) { mutableStateOf(zones.z5.maxBpm.toString()) }

                    ResponsiveGrid(
                        normalColumns = 2,
                        largeFontColumns = 2,
                        horizontalSpacing = 8.dp,
                        verticalSpacing = 8.dp,
                        items = listOf(
                            { mod -> ProfileNumberField(z1Max, { z1Max = it.filter(Char::isDigit) }, "Z1 MAX (BPM)", mod) },
                            { mod -> ProfileNumberField(z2Max, { z2Max = it.filter(Char::isDigit) }, "Z2 MAX (BPM)", mod) },
                            { mod -> ProfileNumberField(z3Max, { z3Max = it.filter(Char::isDigit) }, "Z3 MAX (BPM)", mod) },
                            { mod -> ProfileNumberField(z4Max, { z4Max = it.filter(Char::isDigit) }, "Z4 MAX (BPM)", mod) },
                            { mod -> ProfileNumberField(z5Max, { z5Max = it.filter(Char::isDigit) }, "Z5 MAX (BPM)", mod) }
                        )
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    AdaptiveButtonPair(
                        first = { mod ->
                            TacticalOutlinedButton(
                                text = "RESET KARVONEN",
                                onClick = { viewModel.resetZonesToKarvonen() },
                                modifier = mod
                            )
                        },
                        second = { mod ->
                            TacticalPrimaryButton(
                                text = "APPLY MANUAL",
                                onClick = {
                                    val c1 = z1Max.toIntOrNull() ?: zones.z1.maxBpm
                                    val c2 = (z2Max.toIntOrNull() ?: zones.z2.maxBpm).coerceAtLeast(c1 + 1)
                                    val c3 = (z3Max.toIntOrNull() ?: zones.z3.maxBpm).coerceAtLeast(c2 + 1)
                                    val c4 = (z4Max.toIntOrNull() ?: zones.z4.maxBpm).coerceAtLeast(c3 + 1)
                                    val c5 = (z5Max.toIntOrNull() ?: zones.z5.maxBpm).coerceAtLeast(c4 + 1)
                                    viewModel.saveZones(
                                        zones.copy(
                                            z1 = ZoneBound(1, "RECOVERY", zones.z1.minBpm, c1),
                                            z2 = ZoneBound(2, "AEROBIC BASE", c1 + 1, c2),
                                            z3 = ZoneBound(3, "TEMPO", c2 + 1, c3),
                                            z4 = ZoneBound(4, "THRESHOLD", c3 + 1, c4),
                                            z5 = ZoneBound(5, "ANAEROBIC", c4 + 1, c5),
                                            isManualOverride = true,
                                            sourceLabel = null
                                        )
                                    )
                                    showZoneEditor = false
                                },
                                modifier = mod
                            )
                        }
                    )
                }
            }
        }

        // Intervals.icu Training Sync
        item {
            val intervalsBadge = when {
                intervalsConfig.lastSyncError != null -> "SYNC ERROR"
                intervalsConfig.enabled && intervalsConfig.apiKey.isNotBlank() -> "CONNECTED"
                else -> "NOT CONFIGURED"
            }
            val intervalsBadgeColor = when {
                intervalsConfig.lastSyncError != null -> PaceGuardColors.Zone5
                intervalsConfig.enabled && intervalsConfig.apiKey.isNotBlank() -> PaceGuardColors.SignalLime
                else -> PaceGuardColors.TextSecondary
            }

            SectionHeader(
                title = "INTERVALS.ICU TRAINING SYNC",
                trailing = {
                    TacticalOutlinedButton(
                        text = if (showIntervals) "HIDE" else "CONFIGURE",
                        onClick = { showIntervals = !showIntervals },
                        borderColor = PaceGuardColors.Zone2,
                        contentColor = PaceGuardColors.Zone2
                    )
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard(elevated = showIntervals) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(text = intervalsBadge, color = intervalsBadgeColor)
                    if (intervalsConfig.enabled && intervalsConfig.apiKey.isNotBlank()) {
                        StatusPill(
                            text = "AUTO EVERY ${intervalsConfig.syncIntervalHours}H${if (intervalsConfig.autoPushToWatch) " • WATCH PUSH ON" else ""}",
                            color = PaceGuardColors.Zone2
                        )
                    }
                    if (intervalsConfig.lastSyncedEpochMs > 0L) {
                        val fmt = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
                        Text(
                            text = "LAST SYNC ${fmt.format(Date(intervalsConfig.lastSyncedEpochMs)).uppercase()}",
                            style = PaceGuardType.MetricHeader
                        )
                    }
                }
                val summaryLine = intervalsStatusMsg ?: intervalsConfig.lastSyncSummary
                if (!summaryLine.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = summaryLine,
                        style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.SignalLime)
                    )
                }
                if (!intervalsConfig.lastSyncError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = intervalsConfig.lastSyncError!!,
                        style = PaceGuardType.MaterialTypography.bodySmall.copy(color = PaceGuardColors.Zone5)
                    )
                }

                if (showIntervals) {
                    Spacer(modifier = Modifier.height(12.dp))
                    var icuEnabled by remember(intervalsConfig) { mutableStateOf(intervalsConfig.enabled) }
                    var icuAthleteId by remember(intervalsConfig) { mutableStateOf(intervalsConfig.athleteId) }
                    var icuApiKey by remember(intervalsConfig) { mutableStateOf(intervalsConfig.apiKey) }
                    var showApiKey by remember { mutableStateOf(false) }
                    var daysAhead by remember(intervalsConfig) { mutableIntStateOf(intervalsConfig.syncDaysAhead) }
                    var syncIntervalHours by remember(intervalsConfig) { mutableIntStateOf(intervalsConfig.syncIntervalHours) }
                    var syncProfileAndZones by remember(intervalsConfig) { mutableStateOf(intervalsConfig.syncProfileAndZones) }
                    var autoPushToWatch by remember(intervalsConfig) { mutableStateOf(intervalsConfig.autoPushToWatch) }

                    fun buildPendingConfig(): IntervalsIcuConfig = intervalsConfig.copy(
                        enabled = icuEnabled,
                        athleteId = icuAthleteId.trim().ifBlank { "0" },
                        apiKey = icuApiKey.trim(),
                        syncDaysAhead = daysAhead,
                        syncIntervalHours = syncIntervalHours,
                        syncProfileAndZones = syncProfileAndZones,
                        autoPushToWatch = autoPushToWatch
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "ENABLE AUTO BACKGROUND SYNC",
                            style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary),
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = icuEnabled, onCheckedChange = { icuEnabled = it })
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    ProfileTextField(
                        value = icuAthleteId,
                        onValueChange = { icuAthleteId = it },
                        label = "ATHLETE ID (DEFAULT: 0)"
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = icuApiKey,
                        onValueChange = { icuApiKey = it },
                        label = { Text("API KEY (ENCRYPTED ON DEVICE)", style = PaceGuardType.MetricHeader) },
                        visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = PaceGuardColors.SignalLime,
                            unfocusedBorderColor = PaceGuardColors.HairlineBorder,
                            focusedTextColor = PaceGuardColors.TextPrimary,
                            unfocusedTextColor = PaceGuardColors.TextPrimary
                        )
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    TacticalOutlinedButton(
                        text = if (showApiKey) "HIDE API KEY" else "SHOW API KEY",
                        onClick = { showApiKey = !showApiKey }
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Text("PLAN HORIZON (DAYS AHEAD)", style = PaceGuardType.MetricHeader)
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SYNC_WINDOW_OPTIONS.forEach { d ->
                            val selected = daysAhead == d
                            Surface(
                                modifier = Modifier.clickable { daysAhead = d },
                                shape = RoundedCornerShape(4.dp),
                                color = if (selected) PaceGuardColors.SignalLime.copy(alpha = 0.16f) else PaceGuardColors.SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) PaceGuardColors.SignalLime else PaceGuardColors.HairlineBorder
                                )
                            ) {
                                Text(
                                    text = "${d}D",
                                    style = PaceGuardType.MetricHeader.copy(
                                        color = if (selected) PaceGuardColors.SignalLime else PaceGuardColors.TextSecondary
                                    ),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Text("AUTO-SYNC EVERY", style = PaceGuardType.MetricHeader)
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SYNC_CADENCE_HOURS_OPTIONS.forEach { hrs ->
                            val selected = syncIntervalHours == hrs
                            Surface(
                                modifier = Modifier.clickable { syncIntervalHours = hrs },
                                shape = RoundedCornerShape(4.dp),
                                color = if (selected) PaceGuardColors.SignalLime.copy(alpha = 0.16f) else PaceGuardColors.SurfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) PaceGuardColors.SignalLime else PaceGuardColors.HairlineBorder
                                )
                            ) {
                                Text(
                                    text = "${hrs}H",
                                    style = PaceGuardType.MetricHeader.copy(
                                        color = if (selected) PaceGuardColors.SignalLime else PaceGuardColors.TextSecondary
                                    ),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "IMPORT RUN LTHR, ZONES & THRESHOLD PACE",
                            style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary),
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = syncProfileAndZones, onCheckedChange = { syncProfileAndZones = it })
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "AUTO-PUSH SYNCED PLAN TO WATCH",
                            style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary),
                            modifier = Modifier.weight(1f)
                        )
                        Switch(checked = autoPushToWatch, onCheckedChange = { autoPushToWatch = it })
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    AdaptiveButtonPair(
                        first = { mod ->
                            TacticalOutlinedButton(
                                text = "SAVE CONFIG",
                                onClick = {
                                    viewModel.saveIntervalsConfig(buildPendingConfig())
                                    Toast.makeText(context, "INTERVALS.ICU SAVED", Toast.LENGTH_SHORT).show()
                                },
                                modifier = mod
                            )
                        },
                        second = { mod ->
                            TacticalPrimaryButton(
                                text = if (isSyncingIntervals) "SYNCING..." else "SYNC NOW",
                                enabled = !isSyncingIntervals,
                                onClick = { viewModel.syncIntervalsNow(buildPendingConfig()) },
                                modifier = mod
                            )
                        }
                    )
                }
            }
        }

        // Shoe Rotation Manager
        item {
            SectionHeader(
                title = "SHOE ROTATION (${shoes.size})",
                trailing = {
                    TacticalOutlinedButton(
                        text = if (showAddShoe) "CLOSE" else "+ ADD SHOE",
                        onClick = { showAddShoe = !showAddShoe },
                        borderColor = PaceGuardColors.SignalLime,
                        contentColor = PaceGuardColors.SignalLime
                    )
                }
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (showAddShoe) {
                var model by remember { mutableStateOf("") }
                var stack by remember { mutableStateOf("36") }
                var drop by remember { mutableStateOf("8") }
                var initDist by remember { mutableStateOf("0") }
                var maxDist by remember(unit) {
                    mutableStateOf("%.0f".format(Locale.US, RunningAnalyticsMath.kmToUnit(600.0, unit)))
                }
                var feel by remember { mutableStateOf(TorsionalFeel.MODERATE) }

                InstrumentCard(elevated = true) {
                    ProfileTextField(value = model, onValueChange = { model = it }, label = "MODEL NAME")
                    Spacer(modifier = Modifier.height(8.dp))
                    ResponsiveGrid(
                        normalColumns = 2,
                        largeFontColumns = 2,
                        horizontalSpacing = 8.dp,
                        verticalSpacing = 8.dp,
                        items = listOf(
                            { mod -> ProfileNumberField(stack, { stack = it.filter(Char::isDigit) }, "STACK (MM)", mod) },
                            { mod -> ProfileNumberField(drop, { drop = it.filter(Char::isDigit) }, "DROP (MM)", mod) },
                            { mod -> ProfileNumberField(initDist, { initDist = it }, "PRIOR $unitLabel", mod, decimal = true) },
                            { mod -> ProfileNumberField(maxDist, { maxDist = it }, "MAX LIMIT ($unitLabel)", mod, decimal = true) }
                        )
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("TORSIONAL FEEL", style = PaceGuardType.MetricHeader)
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        TorsionalFeel.entries.forEach { f ->
                            Surface(
                                modifier = Modifier.clickable { feel = f },
                                shape = RoundedCornerShape(4.dp),
                                color = if (feel == f) PaceGuardColors.SignalLime.copy(alpha = 0.16f) else PaceGuardColors.SurfaceCard,
                                border = BorderStroke(1.dp, if (feel == f) PaceGuardColors.SignalLime else PaceGuardColors.HairlineBorder)
                            ) {
                                Text(
                                    text = f.name,
                                    style = PaceGuardType.MetricHeader.copy(
                                        color = if (feel == f) PaceGuardColors.SignalLime else PaceGuardColors.TextSecondary
                                    ),
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    TacticalPrimaryButton(
                        text = "ADD FOOTWEAR",
                        onClick = {
                            if (model.isNotBlank()) {
                                val priorKm = RunningAnalyticsMath.unitToKm(initDist.toDoubleOrNull() ?: 0.0, unit)
                                val limitKm = RunningAnalyticsMath.unitToKm(maxDist.toDoubleOrNull() ?: 600.0, unit)
                                viewModel.addOrUpdateShoe(
                                    modelName = model,
                                    stackHeightMm = stack.toIntOrNull() ?: 34,
                                    heelDropMm = drop.toIntOrNull() ?: 8,
                                    torsionalFeel = feel,
                                    initialKm = priorKm,
                                    maxKm = limitKm
                                )
                                showAddShoe = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shoes.forEach { shoe ->
                    val totalKm = shoe.initialKm + shoe.loggedKm
                    val safeMaxKm = shoe.maxKm.coerceAtLeast(100.0)
                    val wearRatio = (totalKm / safeMaxKm).toFloat().coerceIn(0f, 1f)
                    val wearPct = ((totalKm / safeMaxKm) * 100.0).toInt()
                    val wearColor = when {
                        shoe.isRetired -> PaceGuardColors.TextMuted
                        wearPct >= 100 -> PaceGuardColors.Zone5
                        wearPct >= 80 -> PaceGuardColors.Zone3
                        else -> PaceGuardColors.SignalLime
                    }
                    val totalDisplay = RunningAnalyticsMath.kmToUnit(totalKm, unit)
                    val maxDisplay = RunningAnalyticsMath.kmToUnit(safeMaxKm, unit)

                    InstrumentCard(
                        borderColor = if (!shoe.isRetired && wearPct >= 100) {
                            PaceGuardColors.Zone5.copy(alpha = 0.7f)
                        } else {
                            PaceGuardColors.HairlineBorder
                        }
                    ) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f, fill = true)) {
                                Text(
                                    text = shoe.modelName.uppercase(),
                                    style = PaceGuardType.MaterialTypography.titleMedium
                                )
                                Text(
                                    text = "${shoe.stackHeightMm}MM STACK / ${shoe.heelDropMm}MM DROP / ${shoe.torsionalFeel}",
                                    style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                                )
                            }
                            Text(
                                text = "${"%.1f".format(totalDisplay)} / ${"%.0f".format(maxDisplay)} $unitLabel",
                                style = PaceGuardType.NumericMedium.copy(color = wearColor)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(PaceGuardColors.ElevatedSurface)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(wearRatio)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp))
                                    .background(wearColor)
                            )
                        }
                        if (!shoe.isRetired && wearPct >= 80) {
                            Spacer(modifier = Modifier.height(6.dp))
                            StatusPill(
                                text = if (wearPct >= 100) "RETIRE SOON ($wearPct%)" else "NEAR LIMIT ($wearPct%)",
                                color = wearColor
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            TacticalOutlinedButton(
                                text = if (shoe.isRetired) "UNRETIRE" else "RETIRE",
                                onClick = { viewModel.toggleRetireShoe(shoe) }
                            )
                            TacticalOutlinedButton(
                                text = "DELETE",
                                onClick = { viewModel.deleteShoe(shoe.id) },
                                contentColor = PaceGuardColors.Zone5
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun ProfileNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    decimal: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = PaceGuardType.MetricHeader) },
        textStyle = PaceGuardType.NumericMedium,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number
        ),
        modifier = modifier,
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = PaceGuardColors.SignalLime,
            unfocusedBorderColor = PaceGuardColors.HairlineBorder,
            focusedTextColor = PaceGuardColors.TextPrimary,
            unfocusedTextColor = PaceGuardColors.TextPrimary
        )
    )
}

@Composable
private fun ProfileTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = PaceGuardType.MetricHeader) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = PaceGuardColors.SignalLime,
            unfocusedBorderColor = PaceGuardColors.HairlineBorder,
            focusedTextColor = PaceGuardColors.TextPrimary,
            unfocusedTextColor = PaceGuardColors.TextPrimary
        )
    )
}
