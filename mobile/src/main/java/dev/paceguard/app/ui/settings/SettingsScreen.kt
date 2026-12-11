package dev.paceguard.app.ui.settings

import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paceguard.app.R
import dev.paceguard.app.data.prefs.IntervalsIcuConfig
import dev.paceguard.app.ui.theme.AdaptiveButtonPair
import dev.paceguard.app.ui.theme.AppColorScheme
import dev.paceguard.app.ui.theme.AppThemeMode
import dev.paceguard.app.ui.theme.InstrumentCard
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardPalette
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.ResponsiveGrid
import dev.paceguard.app.ui.theme.SectionHeader
import dev.paceguard.app.ui.theme.StatusPill
import dev.paceguard.app.ui.theme.TacticalOutlinedButton
import dev.paceguard.app.ui.theme.TacticalPrimaryButton
import dev.paceguard.shared.model.DistanceUnit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val STEP_GOAL_PRESETS = listOf(6_000, 8_000, 10_000, 12_000, 15_000)
private val SYNC_WINDOW_OPTIONS = listOf(7, 14, 21, 30)
private val SYNC_CADENCE_HOURS_OPTIONS = listOf(2, 3, 4, 6)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val appearance by viewModel.appearance.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val rules by viewModel.alertRules.collectAsStateWithLifecycle()
    val intervalsConfig by viewModel.intervalsConfig.collectAsStateWithLifecycle()
    val isSyncingIntervals by viewModel.isSyncingIntervals.collectAsStateWithLifecycle()
    val intervalsStatusMsg by viewModel.intervalsStatusMessage.collectAsStateWithLifecycle()

    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when (appearance.themeMode) {
        AppThemeMode.SYSTEM -> systemDark
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
    }

    var stepGoalText by remember { mutableStateOf(profile.dailyStepGoal.toString()) }
    LaunchedEffect(profile.dailyStepGoal) {
        stepGoalText = profile.dailyStepGoal.toString()
    }

    var breachSecText by remember { mutableStateOf(rules.breachDurationSec.toString()) }
    var cooldownSecText by remember { mutableStateOf(rules.cooldownSec.toString()) }
    var voiceEnabled by remember { mutableStateOf(rules.voiceEnabled) }
    var hapticsEnabled by remember { mutableStateOf(rules.hapticsEnabled) }
    LaunchedEffect(rules) {
        breachSecText = rules.breachDurationSec.toString()
        cooldownSecText = rules.cooldownSec.toString()
        voiceEnabled = rules.voiceEnabled
        hapticsEnabled = rules.hapticsEnabled
    }

    var showIntervals by remember { mutableStateOf(false) }

    val appInfo = remember(context) {
        runCatching {
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            val versionName = pkgInfo.versionName ?: "1.0.0"
            val versionCode = PackageInfoCompat.getLongVersionCode(pkgInfo)
            versionName to versionCode
        }.getOrElse { "1.0.0" to 1L }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PaceGuardColors.Canvas),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Appearance (Theme Mode & Base Color Scheme)
        item {
            SectionHeader(title = "APPEARANCE")
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard {
                Text("THEME MODE", style = PaceGuardType.MetricHeader)
                Spacer(modifier = Modifier.height(6.dp))
                var themeMenuExpanded by remember { mutableStateOf(false) }
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { themeMenuExpanded = true },
                        shape = RoundedCornerShape(6.dp),
                        color = PaceGuardColors.ElevatedSurface,
                        border = BorderStroke(
                            1.dp,
                            if (themeMenuExpanded) PaceGuardColors.SignalLime else PaceGuardColors.HairlineBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = appearance.themeMode.displayName,
                                style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary),
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (themeMenuExpanded) {
                                    Icons.Default.KeyboardArrowUp
                                } else {
                                    Icons.Default.KeyboardArrowDown
                                },
                                contentDescription = "Select theme mode",
                                tint = PaceGuardColors.SignalLime
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = themeMenuExpanded,
                        onDismissRequest = { themeMenuExpanded = false },
                        containerColor = PaceGuardColors.SurfaceCard
                    ) {
                        AppThemeMode.entries.forEach { mode ->
                            val isSelected = appearance.themeMode == mode
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = mode.displayName,
                                        style = PaceGuardType.MetricHeader.copy(
                                            color = if (isSelected) PaceGuardColors.SignalLime else PaceGuardColors.TextPrimary
                                        )
                                    )
                                },
                                onClick = {
                                    viewModel.setThemeMode(mode)
                                    themeMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("BASE COLOR SCHEME", style = PaceGuardType.MetricHeader)
                Spacer(modifier = Modifier.height(6.dp))
                var schemeMenuExpanded by remember { mutableStateOf(false) }
                val selectedPreviewPalette = remember(effectiveDark, appearance.colorScheme) {
                    PaceGuardPalette.resolve(isDark = effectiveDark, scheme = appearance.colorScheme)
                }
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { schemeMenuExpanded = true },
                        shape = RoundedCornerShape(6.dp),
                        color = PaceGuardColors.ElevatedSurface,
                        border = BorderStroke(
                            1.dp,
                            if (schemeMenuExpanded) PaceGuardColors.SignalLime else PaceGuardColors.HairlineBorder
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ColorSchemeSwatch(selectedPreviewPalette)
                            Text(
                                text = appearance.colorScheme.displayName,
                                style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (schemeMenuExpanded) {
                                    Icons.Default.KeyboardArrowUp
                                } else {
                                    Icons.Default.KeyboardArrowDown
                                },
                                contentDescription = "Select base color scheme",
                                tint = PaceGuardColors.SignalLime
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = schemeMenuExpanded,
                        onDismissRequest = { schemeMenuExpanded = false },
                        containerColor = PaceGuardColors.SurfaceCard
                    ) {
                        AppColorScheme.entries.forEach { scheme ->
                            val isSelected = appearance.colorScheme == scheme
                            val previewPalette = remember(effectiveDark, scheme) {
                                PaceGuardPalette.resolve(isDark = effectiveDark, scheme = scheme)
                            }
                            DropdownMenuItem(
                                leadingIcon = {
                                    ColorSchemeSwatch(previewPalette)
                                },
                                text = {
                                    Text(
                                        text = scheme.displayName,
                                        style = PaceGuardType.MetricHeader.copy(
                                            color = if (isSelected) PaceGuardColors.SignalLime else PaceGuardColors.TextPrimary
                                        )
                                    )
                                },
                                onClick = {
                                    viewModel.setColorScheme(scheme)
                                    schemeMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        }

        // 2. Units & Daily Goals
        item {
            SectionHeader(title = "UNITS & DAILY GOALS")
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard {
                Text("DISTANCE UNIT", style = PaceGuardType.MetricHeader)
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DistanceUnit.entries.forEach { opt ->
                        val isSelected = profile.distanceUnit == opt
                        Surface(
                            modifier = Modifier.clickable { viewModel.setDistanceUnit(opt) },
                            shape = RoundedCornerShape(4.dp),
                            color = if (isSelected) PaceGuardColors.SignalLime.copy(alpha = 0.16f) else PaceGuardColors.ElevatedSurface,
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

                Spacer(modifier = Modifier.height(12.dp))
                SettingsNumberField(
                    value = stepGoalText,
                    onValueChange = { stepGoalText = it.filter(Char::isDigit) },
                    label = "DAILY STEP GOAL",
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    STEP_GOAL_PRESETS.forEach { preset ->
                        val isSelected = stepGoalText.toIntOrNull() == preset
                        Surface(
                            modifier = Modifier.clickable {
                                stepGoalText = preset.toString()
                                viewModel.setDailyStepGoal(preset)
                                Toast.makeText(context, "STEP GOAL SAVED", Toast.LENGTH_SHORT).show()
                            },
                            shape = RoundedCornerShape(4.dp),
                            color = if (isSelected) PaceGuardColors.SignalLime.copy(alpha = 0.16f) else PaceGuardColors.ElevatedSurface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) PaceGuardColors.SignalLime else PaceGuardColors.HairlineBorder
                            )
                        ) {
                            Text(
                                text = "${preset / 1000}K",
                                style = PaceGuardType.MetricHeader.copy(
                                    color = if (isSelected) PaceGuardColors.SignalLime else PaceGuardColors.TextSecondary
                                ),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                TacticalOutlinedButton(
                    text = "SAVE STEP GOAL",
                    onClick = {
                        val goal = (stepGoalText.toIntOrNull() ?: profile.dailyStepGoal).coerceIn(1_000, 100_000)
                        stepGoalText = goal.toString()
                        viewModel.setDailyStepGoal(goal)
                        Toast.makeText(context, "STEP GOAL SAVED", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = PaceGuardColors.SignalLime,
                    contentColor = PaceGuardColors.SignalLime
                )
            }
        }

        // 3. Run Coaching & Watch Guardrails
        item {
            SectionHeader(title = "RUN COACHING & WATCH GUARDRAILS")
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard {
                ResponsiveGrid(
                    normalColumns = 2,
                    largeFontColumns = 2,
                    horizontalSpacing = 8.dp,
                    verticalSpacing = 8.dp,
                    items = listOf(
                        { mod ->
                            SettingsNumberField(
                                value = breachSecText,
                                onValueChange = { breachSecText = it.filter(Char::isDigit) },
                                label = "ALERT BREACH (S)",
                                modifier = mod
                            )
                        },
                        { mod ->
                            SettingsNumberField(
                                value = cooldownSecText,
                                onValueChange = { cooldownSecText = it.filter(Char::isDigit) },
                                label = "COOLDOWN (S)",
                                modifier = mod
                            )
                        }
                    )
                )
                Spacer(modifier = Modifier.height(8.dp))
                SettingsSwitchRow(
                    label = "VOICE COACHING CUES",
                    checked = voiceEnabled,
                    onCheckedChange = { voiceEnabled = it }
                )
                SettingsSwitchRow(
                    label = "HAPTIC ALERTS",
                    checked = hapticsEnabled,
                    onCheckedChange = { hapticsEnabled = it }
                )
                Spacer(modifier = Modifier.height(10.dp))
                TacticalPrimaryButton(
                    text = "SAVE COACHING RULES",
                    onClick = {
                        viewModel.saveAlertRules(
                            rules.copy(
                                breachDurationSec = (breachSecText.toIntOrNull() ?: 12).coerceIn(3, 60),
                                cooldownSec = (cooldownSecText.toIntOrNull() ?: 45).coerceIn(10, 300),
                                voiceEnabled = voiceEnabled,
                                hapticsEnabled = hapticsEnabled
                            )
                        )
                        Toast.makeText(context, "COACHING RULES SAVED", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 4. Intervals.icu Training Sync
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
                    var syncLibraryWorkouts by remember(intervalsConfig) { mutableStateOf(intervalsConfig.syncLibraryWorkouts) }
                    var autoPushToWatch by remember(intervalsConfig) { mutableStateOf(intervalsConfig.autoPushToWatch) }

                    fun buildPendingConfig(): IntervalsIcuConfig = intervalsConfig.copy(
                        enabled = icuEnabled,
                        athleteId = icuAthleteId.trim().ifBlank { "0" },
                        apiKey = icuApiKey.trim(),
                        syncDaysAhead = daysAhead,
                        syncIntervalHours = syncIntervalHours,
                        syncProfileAndZones = syncProfileAndZones,
                        syncLibraryWorkouts = syncLibraryWorkouts,
                        autoPushToWatch = autoPushToWatch
                    )

                    SettingsSwitchRow(
                        label = "ENABLE AUTO BACKGROUND SYNC",
                        checked = icuEnabled,
                        onCheckedChange = { icuEnabled = it }
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsTextField(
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
                    SettingsSwitchRow(
                        label = "IMPORT RUN LTHR, ZONES & THRESHOLD PACE",
                        checked = syncProfileAndZones,
                        onCheckedChange = { syncProfileAndZones = it }
                    )
                    SettingsSwitchRow(
                        label = "IMPORT WORKOUT LIBRARY (UNSCHEDULED)",
                        checked = syncLibraryWorkouts,
                        onCheckedChange = { syncLibraryWorkouts = it }
                    )
                    SettingsSwitchRow(
                        label = "AUTO-PUSH SYNCED PLAN TO WATCH",
                        checked = autoPushToWatch,
                        onCheckedChange = { autoPushToWatch = it }
                    )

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

        // 5. About PaceGuard
        item {
            SectionHeader(title = "ABOUT PACEGUARD")
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, PaceGuardColors.HairlineBorder, RoundedCornerShape(12.dp))
                    ) {
                        Image(
                            painter = painterResource(R.drawable.ic_launcher_background),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize()
                        )
                        Image(
                            painter = painterResource(R.drawable.ic_launcher_foreground),
                            contentDescription = "PaceGuard icon",
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "PaceGuard",
                            style = PaceGuardType.MaterialTypography.titleMedium
                        )
                        Text(
                            text = "powered by NovaByte",
                            style = PaceGuardType.MaterialTypography.bodySmall
                        )
                    }
                    StatusPill(
                        text = "v${appInfo.first}",
                        color = PaceGuardColors.SignalLime
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Structured running coach & telemetry hub for Phone GPS, Wear OS, Health Connect, and Intervals.icu.",
                    style = PaceGuardType.MaterialTypography.bodySmall
                )

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = PaceGuardColors.HairlineBorder)
                Spacer(modifier = Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AboutInfoRow(
                        label = "VERSION",
                        value = "${appInfo.first} (BUILD ${appInfo.second})"
                    )
                    AboutInfoRow(
                        label = "PACKAGE",
                        value = context.packageName
                    )
                    AboutInfoRow(
                        label = "PLATFORM",
                        value = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
                    )
                    AboutInfoRow(
                        label = "LICENSE",
                        value = "Apache 2.0"
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(text = "HEALTH CONNECT", color = PaceGuardColors.Zone2)
                    StatusPill(text = "INTERVALS.ICU", color = PaceGuardColors.SignalLime)
                    StatusPill(text = "WEAR OS", color = PaceGuardColors.Zone3)
                    StatusPill(text = "PHONE GPS", color = PaceGuardColors.Zone2)
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary),
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsNumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, style = PaceGuardType.MetricHeader) },
        textStyle = PaceGuardType.NumericMedium,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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
private fun SettingsTextField(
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
private fun AboutInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = PaceGuardType.MetricHeader
        )
        Text(
            text = value,
            style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextPrimary),
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ColorSchemeSwatch(palette: PaceGuardPalette) {
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(palette.canvas)
            .border(2.dp, palette.accent, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(palette.accent)
        )
    }
}
