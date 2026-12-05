package dev.paceguard.app.ui.watch

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
