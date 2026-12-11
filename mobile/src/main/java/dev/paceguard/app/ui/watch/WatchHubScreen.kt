package dev.paceguard.app.ui.watch

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paceguard.app.ui.theme.AdaptiveButtonPair
import dev.paceguard.app.ui.theme.InstrumentCard
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.SectionHeader
import dev.paceguard.app.ui.theme.StatusPill
import dev.paceguard.app.ui.theme.TacticalOutlinedButton
import dev.paceguard.app.ui.theme.TacticalPrimaryButton
import dev.paceguard.app.ui.theme.isExtraLargeFontScale
import dev.paceguard.app.wearsync.SyncedWearRunLog
import dev.paceguard.shared.engine.RunningAnalyticsMath
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WatchHubScreen(viewModel: WatchHubViewModel) {
    val context = LocalContext.current
    val watchStatus by viewModel.watchStatus.collectAsStateWithLifecycle()
    val readiness by viewModel.readiness.collectAsStateWithLifecycle()
    val statusMsg by viewModel.statusMsg.collectAsStateWithLifecycle()
    val runLogs by viewModel.runLogs.collectAsStateWithLifecycle()
    val distanceUnit by viewModel.distanceUnit.collectAsStateWithLifecycle()

    var viewingLog by remember { mutableStateOf<Pair<SyncedWearRunLog, String>?>(null) }

    fun copyToClipboard(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "LOG COPIED TO CLIPBOARD", Toast.LENGTH_SHORT).show()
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
                title = "WEAR OS DATA LAYER",
                trailing = {
                    StatusPill(
                        text = watchStatus.badgeText,
                        color = if (watchStatus.isConnected) PaceGuardColors.SignalLime else PaceGuardColors.Zone3
                    )
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard(elevated = true) {
                Text(
                    text = watchStatus.connectedNodeName?.uppercase() ?: "NO WATCH NODE DETECTED",
                    style = PaceGuardType.MaterialTypography.titleMedium
                )
                Spacer(modifier = Modifier.height(10.dp))
                AdaptiveButtonPair(
                    first = { btnMod ->
                        TacticalPrimaryButton(
                            text = "PUSH PROFILE + WORKOUTS",
                            onClick = { viewModel.pushAllToWatch() },
                            modifier = btnMod
                        )
                    },
                    second = { btnMod ->
                        TacticalOutlinedButton(
                            text = "PING WATCH",
                            onClick = { viewModel.pingWatch() },
                            modifier = btnMod
                        )
                    }
                )
                if (statusMsg != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = statusMsg!!,
                        style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.SignalLime)
                    )
                }
            }
        }

        item {
            SectionHeader(
                title = "PHONE COMPANION READINESS",
                trailing = { TacticalOutlinedButton(text = "RECHECK", onClick = { viewModel.refreshAll() }) }
            )
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard {
                ReadinessRow("HEALTH CONNECT PROVIDER", readiness.hcAvailable)
                ReadinessRow("HEALTH CONNECT READ SCOPES", readiness.hcReadGranted)
                ReadinessRow("HEALTH CONNECT BACKGROUND SYNC", readiness.hcBackgroundGranted)
                ReadinessRow("HEALTH CONNECT WRITE SCOPES", readiness.hcWriteGranted)
                ReadinessRow("PHONE BATTERY UNRESTRICTED", readiness.batteryUnrestricted)
                if (!readiness.batteryUnrestricted) {
                    Spacer(modifier = Modifier.height(8.dp))
                    TacticalOutlinedButton(
                        text = "OPEN PHONE BATTERY SETTINGS",
                        onClick = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        item {
            SectionHeader(
                title = "WATCH RUN LOGS (${runLogs.size})",
                trailing = {
                    TacticalOutlinedButton(
                        text = "PULL LOGS",
                        onClick = { viewModel.pullWatchLogs() }
                    )
                }
            )
            if (runLogs.isEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                InstrumentCard {
                    Text(
                        text = "No watch diagnostic run logs synced yet. Logs recorded on the watch transfer automatically on sync and are removed from the watch once received.",
                        style = PaceGuardType.MaterialTypography.bodySmall
                    )
                }
            }
        }

        items(runLogs, key = { it.meta.sessionId }) { item ->
            val meta = item.meta
            val fmt = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
            val unitLabel = RunningAnalyticsMath.unitLabel(distanceUnit)
            val distStr = RunningAnalyticsMath.formatDistance(meta.totalDistanceMeters, distanceUnit)
            val durStr = RunningAnalyticsMath.formatDuration(meta.durationSec)
            val kbStr = "%.1f KB".format(Locale.US, item.sizeBytes / 1024.0)

            InstrumentCard {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    StatusPill(text = meta.runMode, color = PaceGuardColors.Zone2)
                    StatusPill(
                        text = "GPS RX ${meta.rawFixesReceived} / ACC ${meta.acceptedFixes}",
                        color = if (meta.acceptedFixes > 0) PaceGuardColors.SignalLime else PaceGuardColors.Zone3
                    )
                    Text(
                        text = fmt.format(Date(meta.startedAtEpochMs)).uppercase(),
                        style = PaceGuardType.MetricHeader
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = meta.workoutName.uppercase(),
                    style = PaceGuardType.MaterialTypography.titleMedium
                )
                Text(
                    text = "$distStr $unitLabel • $durStr • REJ ${meta.rejectedFixes} • $kbStr",
                    style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.TextSecondary)
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TacticalPrimaryButton(
                        text = "VIEW",
                        onClick = {
                            viewModel.loadLogText(meta.sessionId) { content ->
                                viewingLog = item to content
                            }
                        }
                    )
                    TacticalOutlinedButton(
                        text = "COPY",
                        onClick = {
                            viewModel.loadLogText(meta.sessionId) { content ->
                                copyToClipboard(meta.workoutName, content)
                            }
                        }
                    )
                    TacticalOutlinedButton(
                        text = "DELETE",
                        onClick = { viewModel.deleteRunLog(meta.sessionId) },
                        contentColor = PaceGuardColors.Zone5
                    )
                }
            }
        }
    }

    viewingLog?.let { (item, logContent) ->
        AlertDialog(
            onDismissRequest = { viewingLog = null },
            containerColor = PaceGuardColors.SurfaceCard,
            titleContentColor = PaceGuardColors.TextPrimary,
            textContentColor = PaceGuardColors.TextPrimary,
            title = {
                Text(
                    text = item.meta.workoutName.uppercase(),
                    style = PaceGuardType.MaterialTypography.titleMedium
                )
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                        .background(PaceGuardColors.ElevatedSurface)
                        .padding(8.dp)
                        .verticalScroll(rememberScrollState())
                        .horizontalScroll(rememberScrollState())
                ) {
                    Text(
                        text = logContent,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = PaceGuardColors.TextPrimary
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { copyToClipboard(item.meta.workoutName, logContent) }) {
                    Text("COPY", color = PaceGuardColors.SignalLime)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewingLog = null }) {
                    Text("CLOSE", color = PaceGuardColors.TextSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadinessRow(label: String, ok: Boolean) {
    if (isExtraLargeFontScale()) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary),
                modifier = Modifier.fillMaxWidth()
            )
            StatusPill(
                text = if (ok) "PASS" else "ACTION NEEDED",
                color = if (ok) PaceGuardColors.SignalLime else PaceGuardColors.Zone3
            )
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary),
                modifier = Modifier.weight(1f)
            )
            StatusPill(
                text = if (ok) "PASS" else "ACTION NEEDED",
                color = if (ok) PaceGuardColors.SignalLime else PaceGuardColors.Zone3
            )
        }
    }
}
