package dev.paceguard.app.wear.permissions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.content.ContextCompat

object WearPermissionProvider {

    const val PERM_READ_HEART_RATE_API36 = "android.permission.health.READ_HEART_RATE"
    const val PERM_READ_HEALTH_BG_API36 = "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"

    fun heartRatePermission(): String =
        if (Build.VERSION.SDK_INT >= 36) PERM_READ_HEART_RATE_API36
        else Manifest.permission.BODY_SENSORS

    fun backgroundHeartRatePermission(): String =
        if (Build.VERSION.SDK_INT >= 36) PERM_READ_HEALTH_BG_API36
        else Manifest.permission.BODY_SENSORS_BACKGROUND

    fun requiredForegroundPermissions(): Array<String> = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        add(heartRatePermission())
        add(Manifest.permission.ACTIVITY_RECOGNITION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS)
        }
    }.toTypedArray()

    fun backgroundPermissions(): Array<String> = arrayOf(
        Manifest.permission.ACCESS_BACKGROUND_LOCATION,
        backgroundHeartRatePermission()
    )

    fun hasPermission(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun hasFineLocation(context: Context): Boolean =
        hasPermission(context, Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasCoarseLocation(context: Context): Boolean =
        hasPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION)

    fun hasAnyLocation(context: Context): Boolean =
        hasFineLocation(context) || hasCoarseLocation(context)

    fun hasBackgroundLocation(context: Context): Boolean =
        hasPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION)

    fun hasHeartRate(context: Context): Boolean =
        hasPermission(context, heartRatePermission())

    fun hasBackgroundHeartRate(context: Context): Boolean =
        hasPermission(context, backgroundHeartRatePermission())

    fun hasActivityRecognition(context: Context): Boolean =
        hasPermission(context, Manifest.permission.ACTIVITY_RECOGNITION)

    fun hasNotifications(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        } else true

    fun isBatteryUnrestricted(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun hasCoreRunPermissions(context: Context): Boolean =
        hasFineLocation(context) && hasHeartRate(context)
}
