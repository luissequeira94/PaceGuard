package dev.paceguard.app.wear.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.OutlinedButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import dev.paceguard.app.wear.permissions.WearPermissionProvider
import dev.paceguard.app.wear.ui.theme.WearGuardColors
import dev.paceguard.app.wear.ui.theme.WearGuardType

@Composable
fun ReadinessScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var recheckTrigger by remember { mutableIntStateOf(0) }

    val fgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        recheckTrigger++
    }

    val bgLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        recheckTrigger++
    }

    // Recompute live checks whenever recheckTrigger changes
    val fineLoc = remember(recheckTrigger) { WearPermissionProvider.hasFineLocation(context) }
    val bgLoc = remember(recheckTrigger) { WearPermissionProvider.hasBackgroundLocation(context) }
    val hrPerm = remember(recheckTrigger) { WearPermissionProvider.hasHeartRate(context) }
    val bgHrPerm = remember(recheckTrigger) { WearPermissionProvider.hasBackgroundHeartRate(context) }
    val actRec = remember(recheckTrigger) { WearPermissionProvider.hasActivityRecognition(context) }
    val notif = remember(recheckTrigger) { WearPermissionProvider.hasNotifications(context) }
    val batteryUnrestricted = remember(recheckTrigger) { WearPermissionProvider.isBatteryUnrestricted(context) }

    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    fun openAppSettings() {
        context.startActivity(
            Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    ScreenScaffold(scrollState = listState) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding
        ) {
            item {
                ListHeader(
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec)
                ) {
                    Text(
                        text = "READINESS (API ${Build.VERSION.SDK_INT})",
                        style = WearGuardType.MetricHeader.copy(color = WearGuardColors.SignalLime)
                    )
                }
            }

            item {
                ChecklistRowButton(
                    title = "LOCATION ALWAYS",
                    passed = fineLoc && bgLoc,
                    subtitle = if (fineLoc && bgLoc) "GRANTED" else if (fineLoc) "NEED BACKGROUND" else "TAP TO GRANT",
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    onClick = {
                        if (!fineLoc) fgLauncher.launch(WearPermissionProvider.requiredForegroundPermissions())
                        else bgLauncher.launch(WearPermissionProvider.backgroundPermissions())
                    }
                )
            }

            item {
                val hrLabel = if (Build.VERSION.SDK_INT >= 36) "HR (HEALTH API 36)" else "BODY SENSORS (API 35)"
                ChecklistRowButton(
                    title = hrLabel,
                    passed = hrPerm && bgHrPerm,
                    subtitle = if (hrPerm && bgHrPerm) "GRANTED" else "TAP TO GRANT",
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    onClick = {
                        if (!hrPerm) fgLauncher.launch(WearPermissionProvider.requiredForegroundPermissions())
                        else bgLauncher.launch(WearPermissionProvider.backgroundPermissions())
                    }
                )
            }

            item {
                ChecklistRowButton(
                    title = "STEP + NOTIFS",
                    passed = actRec && notif,
                    subtitle = if (actRec && notif) "GRANTED" else "TAP TO GRANT",
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    onClick = { fgLauncher.launch(WearPermissionProvider.requiredForegroundPermissions()) }
                )
            }

            item {
                ChecklistRowButton(
                    title = "BATTERY UNRESTRICTED",
                    passed = batteryUnrestricted,
                    subtitle = if (batteryUnrestricted) "UNRESTRICTED" else "OPEN SETTINGS",
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    onClick = { openAppSettings() }
                )
            }

            item {
                FilledTonalButton(
                    onClick = { recheckTrigger++ },
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = WearGuardColors.SurfaceCard,
                        contentColor = WearGuardColors.TextSecondary
                    ),
                    label = { Text("MEDIA AUTO-LAUNCH TIP") },
                    secondaryLabel = {
                        Text(
                            text = "DISABLE IN WEAR SETTINGS SO SPOTIFY DOES NOT STEAL FOCUS",
                            style = WearGuardType.MetricHeader
                        )
                    }
                )
            }

            item {
                OutlinedButton(
                    onClick = onBack,
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    label = { Text("DONE") }
                )
            }
        }
    }
}

@Composable
private fun ChecklistRowButton(
    title: String,
    passed: Boolean,
    subtitle: String,
    modifier: Modifier,
    transformation: SurfaceTransformation,
    onClick: () -> Unit
) {
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier,
        transformation = transformation,
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = WearGuardColors.SurfaceCard,
            contentColor = if (passed) WearGuardColors.SignalLime else WearGuardColors.Zone3
        ),
        label = { Text(title, maxLines = 1) },
        secondaryLabel = { Text(subtitle, style = WearGuardType.MetricHeader) }
    )
}
