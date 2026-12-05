package dev.paceguard.app.ui.runs

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paceguard.app.data.local.RunSessionEntity
import dev.paceguard.app.health.HcAvailability
import dev.paceguard.app.health.HealthConnectManager
import dev.paceguard.app.ui.charts.HrZoneDistributionBar
import dev.paceguard.app.ui.theme.AdaptiveButtonPair
import dev.paceguard.app.ui.theme.InstrumentCard
import dev.paceguard.app.ui.theme.MetricCell
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.ResponsiveGrid
import dev.paceguard.app.ui.theme.SectionHeader
import dev.paceguard.app.ui.theme.StatusPill
import dev.paceguard.app.ui.theme.TacticalOutlinedButton
import dev.paceguard.app.ui.theme.TacticalPrimaryButton
import dev.paceguard.shared.engine.RunningAnalyticsMath
import dev.paceguard.shared.model.DistanceUnit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RunsScreen(
    viewModel: RunsViewModel,
    onRunClick: (String) -> Unit
) {
    val context = LocalContext.current
    val runs by viewModel.runs.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lastHcSyncMs by viewModel.lastHcSyncMs.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) {
        viewModel.refreshHealthConnectStatus()
        viewModel.syncNow()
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
                title = "PACEGUARD HUB",
                trailing = {
                    StatusPill(
                        text = uiState.syncMessage,
                        color = if (uiState.hcAvailability == HcAvailability.AVAILABLE) {
                            PaceGuardColors.SignalLime
                        } else {
                            PaceGuardColors.Zone3
                        }
                    )
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard(elevated = true) {
                when (uiState.hcAvailability) {
                    HcAvailability.UNAVAILABLE, HcAvailability.UPDATE_REQUIRED -> {
                        Text(
                            text = if (uiState.hcAvailability == HcAvailability.UPDATE_REQUIRED) {
                                "HEALTH CONNECT UPDATE REQUIRED"
                            } else {
                                "HEALTH CONNECT NOT INSTALLED"
                            },
                            style = PaceGuardType.SectionHeader.copy(color = PaceGuardColors.Zone3)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Install or update Google Health Connect to ingest OHealth, Strava, or Fitbit sessions.",
                            style = PaceGuardType.MaterialTypography.bodySmall
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        TacticalPrimaryButton(
                            text = "OPEN PLAY STORE",
                            onClick = { context.startActivity(viewModel.buildInstallIntent()) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    HcAvailability.AVAILABLE -> {
                        val coreReadMissing = HealthConnectManager.CORE_READ_PERMISSIONS
                            .any { it !in uiState.grantedPermissions }
                        val writeMissing = HealthConnectManager.WRITE_PERMISSIONS
                            .any { it !in uiState.grantedPermissions }
                        val bgReadMissing = HealthConnectManager.BACKGROUND_READ_PERMISSION !in uiState.grantedPermissions

                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = when {
                                    coreReadMissing -> "PERMISSIONS INCOMPLETE"
                                    bgReadMissing -> "FOREGROUND ONLY // GRANT BACKGROUND SYNC"
                                    !writeMissing -> "AUTO-SYNC EVERY 3H // READ + WRITE ACTIVE"
                                    else -> "AUTO-SYNC EVERY 3H // READ ACTIVE"
                                },
                                style = PaceGuardType.MetricHeader.copy(
                                    color = if (!coreReadMissing && !bgReadMissing) {
                                        PaceGuardColors.SignalLime
                                    } else {
                                        PaceGuardColors.Zone3
                                    }
                                )
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val lastSyncSuffix = if (lastHcSyncMs > 0L) {
                                val fmt = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
                                " • LAST ${fmt.format(Date(lastHcSyncMs)).uppercase()}"
                            } else {
                                ""
                            }
                            Text(
                                text = "${uiState.grantedPermissions.size} / ${HealthConnectManager.ALL_REQUESTABLE_PERMISSIONS.size} SCOPES GRANTED$lastSyncSuffix",
                                style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            AdaptiveButtonPair(
                                first = { btnMod ->
                                    if (coreReadMissing || writeMissing || bgReadMissing) {
                                        TacticalOutlinedButton(
                                            text = "GRANT",
                                            onClick = {
                                                permissionLauncher.launch(HealthConnectManager.ALL_REQUESTABLE_PERMISSIONS)
                                            },
                                            modifier = btnMod,
                                            borderColor = PaceGuardColors.SignalLime,
                                            contentColor = PaceGuardColors.SignalLime
                                        )
                                    } else {
                                        TacticalOutlinedButton(
                                            text = "RE-SYNC",
                                            enabled = !uiState.isSyncing,
                                            onClick = { viewModel.syncNow(forceFullResync = true) },
                                            modifier = btnMod
                                        )
                                    }
                                },
                                second = { btnMod ->
                                    TacticalPrimaryButton(
                                        text = if (uiState.isSyncing) "SYNC..." else "SYNC",
                                        enabled = !uiState.isSyncing,
                                        onClick = { viewModel.syncNow() },
                                        modifier = btnMod
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            SectionHeader(
                title = "RECORDED RUNS (${runs.size})"
            )
        }

        if (runs.isEmpty()) {
            item {
                InstrumentCard {
                    Text(
                        text = "NO SESSIONS INGESTED",
                        style = PaceGuardType.SectionHeader
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Complete a Sidecar or Standalone run on Watch, or tap SYNC after OHealth posts to Health Connect.",
                        style = PaceGuardType.MaterialTypography.bodySmall
                    )
                }
            }
        } else {
            items(runs, key = { it.id }) { run ->
                RunFeedCard(
                    run = run,
                    slices = viewModel.decodeSlices(run.zoneSlicesJson),
                    distanceUnit = profile.distanceUnit,
                    onClick = { onRunClick(run.id) }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RunFeedCard(
    run: RunSessionEntity,
    slices: List<dev.paceguard.shared.engine.ZoneTimeSlice>,
    distanceUnit: DistanceUnit,
    onClick: () -> Unit
) {
    val dateFmt = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
    val durSec = if (run.activeDurationSec > 0L) {
        run.activeDurationSec
    } else {
        ((run.endEpochMs - run.startEpochMs) / 1000L).coerceAtLeast(0L)
    }
    val dominantZone = slices.maxByOrNull { it.durationSec }?.takeIf { it.durationSec > 0L }?.zone ?: 2

    InstrumentCard(
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        // Row 1: Timestamp + Source / Merge badges (wraps cleanly at large font sizes)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = dateFmt.format(Date(run.startEpochMs)).uppercase(),
                style = PaceGuardType.MetricHeader,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = true)
            )
            StatusPill(
                text = run.sourceAppLabel,
                color = if (run.sourceAppLabel.contains("PaceGuard")) {
                    PaceGuardColors.SignalLime
                } else {
                    PaceGuardColors.TextSecondary
                }
            )
            if (run.sidecarSessionId != null && !run.sourceAppLabel.contains("PaceGuard")) {
                StatusPill(text = "MERGED", color = PaceGuardColors.Zone2)
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Row 2: Full-width workout name
        Text(
            text = run.workoutName.uppercase(),
            style = PaceGuardType.MaterialTypography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(thickness = 1.dp, color = PaceGuardColors.HairlineBorder)
        Spacer(modifier = Modifier.height(10.dp))

        // Row 3 & 4: Responsive metric grid (2 columns normally, 1 column at extra-large font)
        ResponsiveGrid(
            normalColumns = 2,
            largeFontColumns = 2,
            horizontalSpacing = 12.dp,
            verticalSpacing = 10.dp,
            items = listOf(
                { cellMod ->
                    MetricCell(
                        label = "DISTANCE",
                        value = RunningAnalyticsMath.formatDistance(run.distanceMeters, distanceUnit),
                        unit = RunningAnalyticsMath.unitLabel(distanceUnit),
                        valueStyle = PaceGuardType.NumericCard,
                        modifier = cellMod
                    )
                },
                { cellMod ->
                    MetricCell(
                        label = "ACTIVE TIME",
                        value = RunningAnalyticsMath.formatDuration(durSec),
                        valueStyle = PaceGuardType.NumericCard,
                        modifier = cellMod
                    )
                },
                { cellMod ->
                    MetricCell(
                        label = "AVG PACE",
                        value = RunningAnalyticsMath.formatPace(run.avgPaceSecPerKm, distanceUnit),
                        unit = RunningAnalyticsMath.paceUnitLabel(distanceUnit),
                        valueStyle = PaceGuardType.NumericCard,
                        modifier = cellMod
                    )
                },
                { cellMod ->
                    MetricCell(
                        label = "AVG HR",
                        value = run.avgHrBpm?.toString() ?: "--",
                        unit = "BPM",
                        valueColor = PaceGuardColors.zoneColor(dominantZone),
                        valueStyle = PaceGuardType.NumericCard,
                        modifier = cellMod
                    )
                }
            )
        )

        if (run.avgCadenceSpm != null || run.efficiencyFactor != null) {
            Spacer(modifier = Modifier.height(8.dp))
            val metaParts = buildList {
                run.avgCadenceSpm?.let { add("$it SPM") }
                run.efficiencyFactor?.let { add("EF %.2f".format(it)) }
                run.cardiacDriftPct?.let { add("DRIFT %+.1f%%".format(it)) }
            }
            Text(
                text = metaParts.joinToString("  //  "),
                style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (slices.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            HrZoneDistributionBar(slices = slices, compact = true)
        }
    }
}
