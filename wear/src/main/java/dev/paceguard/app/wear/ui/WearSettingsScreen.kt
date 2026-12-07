package dev.paceguard.app.wear.ui

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Card
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import dev.paceguard.app.wear.R
import dev.paceguard.app.wear.ui.theme.WearGuardColors
import dev.paceguard.app.wear.ui.theme.WearGuardType
import dev.paceguard.shared.model.DistanceUnit
import dev.paceguard.shared.model.RunMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WearSettingsScreen(
    viewModel: WearViewModel,
    onOpenReadiness: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val mode by viewModel.selectedMode.collectAsStateWithLifecycle()
    val distanceUnit by viewModel.distanceUnit.collectAsStateWithLifecycle()
    val alertRules by viewModel.alertRules.collectAsStateWithLifecycle()
    val pendingUploads by viewModel.pendingUploadsCount.collectAsStateWithLifecycle()
    val lastPhoneSyncMs by viewModel.lastPhoneSyncMs.collectAsStateWithLifecycle()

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

    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding
        ) {
            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec)
                ) {
                    Text(
                        text = "SETTINGS",
                        style = WearGuardType.MetricHeader.copy(color = WearGuardColors.SignalLime)
                    )
                }
            }

            item {
                FilledTonalButton(
                    onClick = { viewModel.toggleRunMode() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = WearGuardColors.ElevatedSurface,
                        contentColor = if (mode == RunMode.SIDECAR) WearGuardColors.Zone2 else WearGuardColors.SignalLime
                    ),
                    label = {
                        Text(
                            text = "MODE: ${mode.name}",
                            style = WearGuardType.CockpitSmall,
                            maxLines = 1
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = if (mode == RunMode.SIDECAR) "COEXISTS WITH OHEALTH" else "WRITES HEALTH CONNECT",
                            style = WearGuardType.MetricHeader,
                            maxLines = 1
                        )
                    }
                )
            }

            item {
                FilledTonalButton(
                    onClick = { viewModel.toggleDistanceUnit() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = WearGuardColors.SurfaceCard,
                        contentColor = WearGuardColors.TextPrimary
                    ),
                    label = {
                        Text(
                            text = if (distanceUnit == DistanceUnit.KM) "UNITS: KILOMETERS (KM)" else "UNITS: MILES (MI)",
                            maxLines = 1
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = "TAP TO SWITCH",
                            style = WearGuardType.MetricHeader,
                            maxLines = 1
                        )
                    }
                )
            }

            item {
                FilledTonalButton(
                    onClick = { viewModel.toggleVoiceEnabled() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = WearGuardColors.SurfaceCard,
                        contentColor = if (alertRules.voiceEnabled) WearGuardColors.SignalLime else WearGuardColors.TextSecondary
                    ),
                    label = {
                        Text(
                            text = "VOICE CUES: ${if (alertRules.voiceEnabled) "ON" else "OFF"}",
                            maxLines = 1
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = "SPOKEN INTERVAL & GUARDRAIL CUES",
                            style = WearGuardType.MetricHeader,
                            maxLines = 1
                        )
                    }
                )
            }

            item {
                FilledTonalButton(
                    onClick = { viewModel.toggleHapticsEnabled() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = WearGuardColors.SurfaceCard,
                        contentColor = if (alertRules.hapticsEnabled) WearGuardColors.SignalLime else WearGuardColors.TextSecondary
                    ),
                    label = {
                        Text(
                            text = "HAPTIC ALERTS: ${if (alertRules.hapticsEnabled) "ON" else "OFF"}",
                            maxLines = 1
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = "VIBRATION WAVEFORMS",
                            style = WearGuardType.MetricHeader,
                            maxLines = 1
                        )
                    }
                )
            }

            item {
                FilledTonalButton(
                    onClick = onOpenReadiness,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = WearGuardColors.SurfaceCard,
                        contentColor = WearGuardColors.Zone2
                    ),
                    label = {
                        Text(
                            text = "WATCH READINESS",
                            maxLines = 1
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = "PERMISSIONS & BATTERY",
                            style = WearGuardType.MetricHeader,
                            maxLines = 1
                        )
                    }
                )
            }

            item {
                val syncSecondary = if (lastPhoneSyncMs > 0L) {
                    val fmt = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault())
                    "LAST ${fmt.format(Date(lastPhoneSyncMs)).uppercase()}"
                } else {
                    "NOT SYNCED YET"
                }
                FilledTonalButton(
                    onClick = { viewModel.retryUploads() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = WearGuardColors.SurfaceCard,
                        contentColor = if (pendingUploads > 0) WearGuardColors.Zone3 else WearGuardColors.TextPrimary
                    ),
                    label = {
                        Text(
                            text = if (pendingUploads > 0) "SYNC $pendingUploads PENDING" else "PHONE SYNC",
                            maxLines = 1
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = syncSecondary,
                            style = WearGuardType.MetricHeader,
                            maxLines = 1
                        )
                    }
                )
            }

            item {
                ListHeader(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec)
                ) {
                    Text(
                        text = "ABOUT PACEGUARD",
                        style = WearGuardType.MetricHeader.copy(color = WearGuardColors.SignalLime)
                    )
                }
            }

            item {
                Card(
                    onClick = {},
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = CardDefaults.cardColors(
                        containerColor = WearGuardColors.SurfaceCard
                    )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(1.dp, WearGuardColors.HairlineBorder, RoundedCornerShape(8.dp))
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
                                style = WearGuardType.WearTypography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "powered by NovaByte",
                                style = WearGuardType.MetricHeader,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "v${appInfo.first}",
                            style = WearGuardType.MetricHeader.copy(color = WearGuardColors.SignalLime),
                            maxLines = 1
                        )
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Structured running coach for Wear OS.",
                        style = WearGuardType.WearTypography.bodyMedium.copy(color = WearGuardColors.TextSecondary)
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        WearAboutRow("VERSION", "${appInfo.first} (BUILD ${appInfo.second})")
                        WearAboutRow("PACKAGE", context.packageName)
                        WearAboutRow("PLATFORM", "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                        WearAboutRow("LICENSE", "Apache 2.0")
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    label = { Text("DONE") }
                )
            }
        }
    }
}

@Composable
private fun WearAboutRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = WearGuardType.MetricHeader
        )
        Text(
            text = value,
            style = WearGuardType.MetricHeader.copy(color = WearGuardColors.TextPrimary),
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
    }
}
