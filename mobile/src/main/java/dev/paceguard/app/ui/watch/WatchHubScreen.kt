package dev.paceguard.app.ui.watch

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.paceguard.app.ui.theme.InstrumentCard
import dev.paceguard.app.ui.theme.PaceGuardColors
import dev.paceguard.app.ui.theme.PaceGuardType
import dev.paceguard.app.ui.theme.SectionHeader
import dev.paceguard.app.ui.theme.StatusPill
import dev.paceguard.app.ui.theme.TacticalOutlinedButton
import dev.paceguard.app.ui.theme.TacticalPrimaryButton

@Composable
fun WatchHubScreen(viewModel: WatchHubViewModel) {
    val context = LocalContext.current
    val watchStatus by viewModel.watchStatus.collectAsStateWithLifecycle()
    val readiness by viewModel.readiness.collectAsStateWithLifecycle()
    val statusMsg by viewModel.statusMsg.collectAsStateWithLifecycle()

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    TacticalPrimaryButton(
                        text = "PUSH PROFILE + WORKOUTS",
                        onClick = { viewModel.pushAllToWatch() },
                        modifier = Modifier.weight(1f)
                    )
                    TacticalOutlinedButton(
                        text = "PING",
                        onClick = { viewModel.pingWatch() }
                    )
                }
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
            SectionHeader(title = "SIDECAR & ONEPLUS WATCH 3 CHECKLIST")
            Spacer(modifier = Modifier.height(8.dp))
            InstrumentCard {
                ChecklistBullet("01", "ON WATCH: SET PACEGUARD LOCATION PERMISSION TO ALLOW ALL THE TIME.")
                ChecklistBullet("02", "ON WATCH: ALLOW BODY SENSORS / HEART RATE ACCESS.")
                ChecklistBullet("03", "ON WATCH: SET BATTERY OPTIMIZATION TO UNRESTRICTED.")
                ChecklistBullet("04", "ON WATCH: DISABLE AUTO-LAUNCH MEDIA CONTROLS SO SPOTIFY DUCKING NEVER COVERS PACEGUARD.")
                ChecklistBullet("05", "IN OHEALTH PHONE APP: ENABLE GOOGLE HEALTH CONNECT SYNC.")
                ChecklistBullet("06", "RUN FLOW: START OHEALTH OUTDOOR RUN FIRST -> OPEN PACEGUARD IN SIDECAR MODE.")
            }
        }
    }
}

@Composable
private fun ReadinessRow(label: String, ok: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = PaceGuardType.MetricHeader.copy(color = PaceGuardColors.TextPrimary)
        )
        StatusPill(
            text = if (ok) "PASS" else "ACTION NEEDED",
            color = if (ok) PaceGuardColors.SignalLime else PaceGuardColors.Zone3
        )
    }
}

@Composable
private fun ChecklistBullet(index: String, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = index,
            style = PaceGuardType.NumericSmall.copy(color = PaceGuardColors.SignalLime)
        )
        Text(
            text = text,
            style = PaceGuardType.MaterialTypography.bodySmall.copy(color = PaceGuardColors.TextPrimary)
        )
    }
}
