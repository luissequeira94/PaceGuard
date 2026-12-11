package dev.paceguard.app.ui.profile

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paceguard.app.data.local.FootwearEntity
import dev.paceguard.app.health.HcAvailability
import dev.paceguard.app.health.HealthConnectManager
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
import dev.paceguard.app.widget.WidgetDataFormatter
import dev.paceguard.app.widget.WidgetTone
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.model.DataSourceTag
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.TorsionalFeel
import dev.paceguard.shared.model.ZoneBound
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(viewModel: ProfileViewModel) {
    val context = LocalContext.current
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val zones by viewModel.zones.collectAsStateWithLifecycle()
    val shoes by viewModel.footwear.collectAsStateWithLifecycle()
    val hcStats by viewModel.hcStats.collectAsStateWithLifecycle()
    val isSyncingHealth by viewModel.isSyncingHealth.collectAsStateWithLifecycle()

    val hcPermissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) {
        viewModel.refreshHealthStats(force = true)
    }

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
    }

    var showAthleteProfile by remember { mutableStateOf(false) }
    var showAddShoe by remember { mutableStateOf(false) }
    var editingShoeId by remember { mutableStateOf<String?>(null) }
    var showZoneEditor by remember { mutableStateOf(false) }

    val recoveryModel = remember(hcStats) { WidgetDataFormatter.formatHcRecovery(hcStats) }
    val activityModel = remember(hcStats, profile.dailyStepGoal, unit) {
        WidgetDataFormatter.formatHcDailyActivity(
            snapshot = hcStats,
            stepGoal = profile.dailyStepGoal,
            distanceUnit = unit
        )
    }
    val sleepModel = remember(hcStats) { WidgetDataFormatter.formatHcSleep(hcStats) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PaceGuardColors.Canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Daily Health & Recovery (Health Connect)
        item {
            SectionHeader(
                title = "DAILY HEALTH & RECOVERY",
                trailing = {
                    TacticalOutlinedButton(
                        text = if (isSyncingHealth) "SYNCING..." else "SYNC",
                        enabled = !isSyncingHealth,
                        onClick = { viewModel.refreshHealthStats(force = true) }
                    )
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard(elevated = true) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(
                        text = "READINESS: ${recoveryModel.statusPill}",
                        color = widgetToneColor(recoveryModel.statusTone)
                    )
                    StatusPill(
                        text = "STEPS: ${activityModel.goalPill}",
                        color = widgetToneColor(activityModel.goalTone)
                    )
                    val syncedMs = hcStats?.syncedAtEpochMs ?: 0L
                    if (syncedMs > 0L) {
                        val fmt = SimpleDateFormat("HH:mm", Locale.getDefault())
                        Text(
                            text = "SYNC ${fmt.format(Date(syncedMs))}",
                            style = PaceGuardType.MetricHeader
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                val safeStepGoal = profile.dailyStepGoal.coerceAtLeast(1_000)
                val stepProgress = ((hcStats?.todaySteps ?: 0L).toFloat() / safeStepGoal.toFloat()).coerceIn(0f, 1f)
                val stepAccent = widgetToneColor(
                    if (activityModel.goalTone == WidgetTone.MUTED) WidgetTone.PRIMARY else activityModel.goalTone
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Column {
                        Text(
                            text = "TODAY'S STEPS",
                            style = PaceGuardType.MetricHeader
                        )
                        Text(
                            text = activityModel.stepsText,
                            style = PaceGuardType.NumericLarge.copy(color = stepAccent)
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "GOAL %,d".format(Locale.US, safeStepGoal),
                            style = PaceGuardType.MetricHeader
                        )
                        hcStats?.sevenDayAvgSteps?.let { avgSteps ->
                            Text(
                                text = "7D AVG %,d".format(Locale.US, avgSteps),
                                style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(PaceGuardColors.ElevatedSurface)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(stepProgress)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(widgetToneColor(activityModel.goalTone))
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                val hasPerm = hcStats?.hasAnyHealthPermission == true
                val distValue = if (hasPerm && hcStats?.todayDistanceMeters != null) {
                    "${RunningAnalyticsMath.formatDistance(hcStats!!.todayDistanceMeters!!, unit)} $unitLabel"
                } else {
                    "-- $unitLabel"
                }
                val activeKcalValue = hcStats?.todayActiveKcal?.takeIf { hasPerm && it >= 1.0 }
                    ?.let { "${it.roundToInt()} KCAL" } ?: "-- KCAL"
                val hrRangeValue = if (hasPerm && hcStats?.todayMinHrBpm != null && hcStats?.todayMaxHrBpm != null) {
                    "${hcStats!!.todayMinHrBpm}–${hcStats!!.todayMaxHrBpm}"
                } else {
                    "--"
                }
                val sleepSubtext = when {
                    sleepModel.pillText.contains("–") -> sleepModel.pillText
                    hcStats?.sevenDayAvgSleepMinutes != null ->
                        "7D AVG ${WidgetDataFormatter.formatMinutesCompact(hcStats!!.sevenDayAvgSleepMinutes!!)}"
                    else -> "LAST NIGHT"
                }
                val rhrSubtext = hcStats?.sevenDayAvgRhrBpm?.let { "7D AVG $it" } ?: "LATEST"
                val thirdSubtext = if (recoveryModel.thirdLabel == "HRV" && hcStats?.sevenDayAvgHrvRmssdMs != null) {
                    "7D AVG ${hcStats!!.sevenDayAvgHrvRmssdMs!!.roundToInt()} MS"
                } else {
                    "HEALTH CONNECT"
                }

                ResponsiveGrid(
                    normalColumns = 3,
                    largeFontColumns = 2,
                    horizontalSpacing = 8.dp,
                    verticalSpacing = 8.dp,
                    items = listOf(
                        { mod ->
                            HealthStatTile(
                                label = "DISTANCE",
                                value = distValue,
                                subtext = "TODAY",
                                valueColor = PaceGuardColors.TextPrimary,
                                modifier = mod
                            )
                        },
                        { mod ->
                            HealthStatTile(
                                label = "ACTIVE",
                                value = activeKcalValue,
                                subtext = "BURNED",
                                valueColor = PaceGuardColors.Zone2,
                                modifier = mod
                            )
                        },
                        { mod ->
                            HealthStatTile(
                                label = "HR RANGE",
                                value = hrRangeValue,
                                subtext = "TODAY BPM",
                                valueColor = PaceGuardColors.TextPrimary,
                                modifier = mod
                            )
                        },
                        { mod ->
                            HealthStatTile(
                                label = "SLEEP",
                                value = recoveryModel.sleepText,
                                subtext = sleepSubtext,
                                valueColor = widgetToneColor(recoveryModel.sleepTone),
                                modifier = mod
                            )
                        },
                        { mod ->
                            HealthStatTile(
                                label = "RESTING HR",
                                value = recoveryModel.rhrText,
                                subtext = rhrSubtext,
                                valueColor = widgetToneColor(recoveryModel.rhrTone),
                                modifier = mod
                            )
                        },
                        { mod ->
                            HealthStatTile(
                                label = recoveryModel.thirdLabel,
                                value = recoveryModel.thirdText,
                                subtext = thirdSubtext,
                                valueColor = widgetToneColor(recoveryModel.thirdTone),
                                modifier = mod
                            )
                        }
                    )
                )

                val deepMin = hcStats?.lastSleepDeepMinutes
                val remMin = hcStats?.lastSleepRemMinutes
                val lightMin = hcStats?.lastSleepLightMinutes
                val avgSleepMin = hcStats?.sevenDayAvgSleepMinutes
                if (hasPerm && (deepMin != null || remMin != null || lightMin != null || avgSleepMin != null)) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = PaceGuardColors.ElevatedSurface,
                        border = BorderStroke(1.dp, PaceGuardColors.HairlineBorder)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                            Text(
                                text = "SLEEP BREAKDOWN",
                                style = PaceGuardType.MetricHeader
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                deepMin?.let {
                                    Text(
                                        text = "DEEP ${WidgetDataFormatter.formatMinutesCompact(it)}",
                                        style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.Zone2)
                                    )
                                }
                                remMin?.let {
                                    Text(
                                        text = "REM ${WidgetDataFormatter.formatMinutesCompact(it)}",
                                        style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.SignalLime)
                                    )
                                }
                                lightMin?.let {
                                    Text(
                                        text = "LIGHT ${WidgetDataFormatter.formatMinutesCompact(it)}",
                                        style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                                    )
                                }
                                avgSleepMin?.let {
                                    Text(
                                        text = "7D AVG ${WidgetDataFormatter.formatMinutesCompact(it)}",
                                        style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                                    )
                                }
                            }
                        }
                    }
                }

                if (!hasPerm) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Grant Health Connect read permissions to display daily steps, sleep stages, resting HR, HRV, and active calories.",
                        style = PaceGuardType.MaterialTypography.bodySmall
                    )
                    if (viewModel.hcAvailability == HcAvailability.AVAILABLE) {
                        Spacer(modifier = Modifier.height(8.dp))
                        TacticalPrimaryButton(
                            text = "GRANT HEALTH CONNECT",
                            onClick = {
                                hcPermissionLauncher.launch(HealthConnectManager.ALL_REQUESTABLE_PERMISSIONS)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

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
                                injuryNotes = injuryText
                            )
                            viewModel.saveProfile(updated)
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

        // Shoe Rotation Manager
        item {
            SectionHeader(
                title = "SHOE ROTATION (${shoes.size})",
                trailing = {
                    TacticalOutlinedButton(
                        text = if (showAddShoe) "CLOSE" else "+ ADD SHOE",
                        onClick = {
                            showAddShoe = !showAddShoe
                            if (showAddShoe) editingShoeId = null
                        },
                        borderColor = PaceGuardColors.SignalLime,
                        contentColor = PaceGuardColors.SignalLime
                    )
                }
            )
            Spacer(modifier = Modifier.height(8.dp))

            if (showAddShoe) {
                ShoeEditorCard(
                    existingShoe = null,
                    unit = unit,
                    unitLabel = unitLabel,
                    onCancel = { showAddShoe = false },
                    onSave = { modelName, stackMm, dropMm, feel, priorKm, maxKm ->
                        viewModel.addOrUpdateShoe(
                            modelName = modelName,
                            stackHeightMm = stackMm,
                            heelDropMm = dropMm,
                            torsionalFeel = feel,
                            initialKm = priorKm,
                            maxKm = maxKm
                        )
                        showAddShoe = false
                        Toast.makeText(context, "SHOE ADDED", Toast.LENGTH_SHORT).show()
                    }
                )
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
                    val priorDisplay = RunningAnalyticsMath.kmToUnit(shoe.initialKm, unit)
                    val loggedDisplay = RunningAnalyticsMath.kmToUnit(shoe.loggedKm, unit)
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
                                if (shoe.initialKm > 0.0) {
                                    Text(
                                        text = "PRIOR ${"%.1f".format(priorDisplay)} + APP ${"%.1f".format(loggedDisplay)} $unitLabel",
                                        style = PaceGuardType.MetricHeader
                                    )
                                }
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
                                text = if (editingShoeId == shoe.id) "CANCEL EDIT" else "EDIT",
                                onClick = {
                                    editingShoeId = if (editingShoeId == shoe.id) null else shoe.id
                                    showAddShoe = false
                                },
                                borderColor = PaceGuardColors.Zone2,
                                contentColor = PaceGuardColors.Zone2
                            )
                            TacticalOutlinedButton(
                                text = if (shoe.isRetired) "UNRETIRE" else "RETIRE",
                                onClick = { viewModel.toggleRetireShoe(shoe) }
                            )
                            TacticalOutlinedButton(
                                text = "DELETE",
                                onClick = {
                                    if (editingShoeId == shoe.id) editingShoeId = null
                                    viewModel.deleteShoe(shoe.id)
                                },
                                contentColor = PaceGuardColors.Zone5
                            )
                        }
                    }

                    if (editingShoeId == shoe.id) {
                        ShoeEditorCard(
                            existingShoe = shoe,
                            unit = unit,
                            unitLabel = unitLabel,
                            onCancel = { editingShoeId = null },
                            onSave = { modelName, stackMm, dropMm, feel, priorKm, maxKm ->
                                viewModel.addOrUpdateShoe(
                                    existingId = shoe.id,
                                    modelName = modelName,
                                    stackHeightMm = stackMm,
                                    heelDropMm = dropMm,
                                    torsionalFeel = feel,
                                    initialKm = priorKm,
                                    maxKm = maxKm
                                )
                                editingShoeId = null
                                Toast.makeText(context, "SHOE UPDATED", Toast.LENGTH_SHORT).show()
                            }
                        )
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

@Composable
private fun widgetToneColor(tone: WidgetTone): Color = when (tone) {
    WidgetTone.LIME -> PaceGuardColors.SignalLime
    WidgetTone.CYAN -> PaceGuardColors.Zone2
    WidgetTone.AMBER -> PaceGuardColors.Zone3
    WidgetTone.PRIMARY -> PaceGuardColors.TextPrimary
    WidgetTone.MUTED -> PaceGuardColors.TextSecondary
}

@Composable
private fun HealthStatTile(
    label: String,
    value: String,
    subtext: String?,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = PaceGuardColors.ElevatedSurface,
        border = BorderStroke(1.dp, PaceGuardColors.HairlineBorder)
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = PaceGuardType.MetricHeader,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = PaceGuardType.NumericMedium.copy(color = valueColor),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtext.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtext,
                    style = PaceGuardType.MaterialTypography.labelSmall.copy(
                        color = PaceGuardColors.TextSecondary
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShoeEditorCard(
    existingShoe: FootwearEntity?,
    unit: DistanceUnit,
    unitLabel: String,
    onCancel: () -> Unit,
    onSave: (modelName: String, stackMm: Int, dropMm: Int, feel: TorsionalFeel, priorKm: Double, maxKm: Double) -> Unit
) {
    var model by remember(existingShoe?.id) { mutableStateOf(existingShoe?.modelName ?: "") }
    var stack by remember(existingShoe?.id) { mutableStateOf((existingShoe?.stackHeightMm ?: 36).toString()) }
    var drop by remember(existingShoe?.id) { mutableStateOf((existingShoe?.heelDropMm ?: 8).toString()) }
    var priorDist by remember(existingShoe?.id, unit) {
        mutableStateOf(
            existingShoe?.let {
                "%.1f".format(Locale.US, RunningAnalyticsMath.kmToUnit(it.initialKm, unit))
            } ?: "0"
        )
    }
    var maxDist by remember(existingShoe?.id, unit) {
        mutableStateOf(
            "%.0f".format(Locale.US, RunningAnalyticsMath.kmToUnit(existingShoe?.maxKm ?: 600.0, unit))
        )
    }
    var feel by remember(existingShoe?.id) {
        mutableStateOf(
            existingShoe?.torsionalFeel?.let { raw ->
                runCatching { TorsionalFeel.valueOf(raw) }.getOrNull()
            } ?: TorsionalFeel.MODERATE
        )
    }

    InstrumentCard(elevated = true) {
        Text(
            text = if (existingShoe == null) "ADD NEW SHOE" else "EDIT ${existingShoe.modelName.uppercase()}",
            style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.SignalLime)
        )
        Spacer(modifier = Modifier.height(8.dp))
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
                { mod -> ProfileNumberField(priorDist, { priorDist = it }, "PRIOR MILEAGE ($unitLabel)", mod, decimal = true) },
                { mod -> ProfileNumberField(maxDist, { maxDist = it }, "MAX LIMIT ($unitLabel)", mod, decimal = true) }
            )
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (existingShoe == null) {
                "Enter any distance already logged on these shoes before adding them."
            } else {
                val appLogged = "%.1f".format(Locale.US, RunningAnalyticsMath.kmToUnit(existingShoe.loggedKm, unit))
                "App-logged: $appLogged $unitLabel • Total = Prior + App-logged"
            },
            style = PaceGuardType.MaterialTypography.bodySmall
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
        AdaptiveButtonPair(
            first = { mod ->
                TacticalOutlinedButton(
                    text = "CANCEL",
                    onClick = onCancel,
                    modifier = mod
                )
            },
            second = { mod ->
                TacticalPrimaryButton(
                    text = if (existingShoe == null) "ADD FOOTWEAR" else "SAVE CHANGES",
                    enabled = model.isNotBlank(),
                    onClick = {
                        val parsedPrior = priorDist.trim().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                        val parsedMax = maxDist.trim().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(50.0)
                            ?: RunningAnalyticsMath.kmToUnit(600.0, unit)
                        onSave(
                            model.trim(),
                            stack.toIntOrNull() ?: 34,
                            drop.toIntOrNull() ?: 8,
                            feel,
                            RunningAnalyticsMath.unitToKm(parsedPrior, unit),
                            RunningAnalyticsMath.unitToKm(parsedMax, unit).coerceAtLeast(100.0)
                        )
                    },
                    modifier = mod
                )
            }
        )
    }
}
