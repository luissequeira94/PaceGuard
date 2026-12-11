package dev.paceguard.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.paceguard.app.MainActivity
import dev.paceguard.app.R
import dev.paceguard.app.data.local.RunSessionDao
import dev.paceguard.app.data.local.WorkoutDao
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.health.HealthConnectManager
import dev.paceguard.app.health.HealthConnectStatsSnapshot
import dev.paceguard.app.ui.theme.AppThemeMode
import dev.paceguard.app.ui.theme.PaceGuardPalette
import dev.paceguard.shared.model.WorkoutPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PaceGuardWidgetEntryPoint {
    fun workoutDao(): WorkoutDao
    fun runSessionDao(): RunSessionDao
    fun prefsRepo(): AthletePreferencesRepository
    fun healthConnectManager(): HealthConnectManager
    fun json(): Json
}

object PaceGuardWidgetUpdater {

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var refreshDebounceJob: Job? = null

    fun requestRefreshAsync(context: Context) {
        val appContext = context.applicationContext
        refreshDebounceJob?.cancel()
        refreshDebounceJob = bgScope.launch {
            delay(300L)
            runCatching { updateAllWidgets(appContext) }
        }
    }

    suspend fun updateAllWidgets(context: Context) {
        updateTodayWorkoutWidgets(context)
        updateLastRunWidgets(context)
        updateWeeklySummaryWidgets(context)
        updateHcRecoveryWidgets(context)
        updateHcDailyActivityWidgets(context)
        updateHcSleepWidgets(context)
        updateHcHubWidgets(context)
    }

    suspend fun refreshAllHcStatsWidgets(context: Context, forceSync: Boolean = true) {
        updateHcRecoveryWidgets(context, forceSync = forceSync)
        updateHcDailyActivityWidgets(context, forceSync = false)
        updateHcSleepWidgets(context, forceSync = false)
        updateHcHubWidgets(context, forceSync = false)
    }

    suspend fun updateTodayWorkoutWidgets(
        context: Context,
        specificIds: IntArray? = null
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appContext)
        val ids = specificIds ?: mgr.getAppWidgetIds(
            ComponentName(appContext, TodayWorkoutWidgetProvider::class.java)
        )
        if (ids.isEmpty()) return@withContext

        val entry = entryPoint(appContext)
        val palette = resolveWidgetPalette(appContext, entry)
        val unit = entry.prefsRepo().getProfile().distanceUnit
        val workouts = entry.workoutDao().getAll().mapNotNull { entity ->
            runCatching { entry.json().decodeFromString<WorkoutPlan>(entity.planJson) }.getOrNull()
        }
        val model = WidgetDataFormatter.formatTodayWorkout(workouts, distanceUnit = unit)

        val openWorkoutsPi = launchTabPendingIntent(appContext, "workouts", 101)
        val refreshIntent = Intent(appContext, TodayWorkoutWidgetProvider::class.java).apply {
            action = TodayWorkoutWidgetProvider.ACTION_REFRESH
        }
        val refreshPi = PendingIntent.getBroadcast(
            appContext,
            102,
            refreshIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val badgeTone = if (model.isTodayHighlighted) WidgetTone.LIME else WidgetTone.CYAN

        ids.forEach { widgetId ->
            val views = RemoteViews(appContext.packageName, R.layout.widget_today_workout).apply {
                applyCardTheme(this, palette)
                applyTextColors(
                    this,
                    palette.textSecondary,
                    R.id.widget_today_header,
                    R.id.widget_today_details
                )
                setTextColor(R.id.widget_today_title, palette.textPrimary.toArgb())
                setTextColor(R.id.widget_today_next, palette.zone2.toArgb())
                applyIconTint(this, R.id.widget_today_refresh, palette.textSecondary)

                setTextViewText(R.id.widget_today_badge, model.badgeText)
                applyPillTheme(this, R.id.widget_today_badge, badgeTone, palette)
                setTextViewText(R.id.widget_today_title, model.title)
                setTextViewText(R.id.widget_today_details, model.details)
                if (!model.nextUpLine.isNullOrBlank()) {
                    setTextViewText(R.id.widget_today_next, model.nextUpLine)
                    setViewVisibility(R.id.widget_today_next, View.VISIBLE)
                } else {
                    setViewVisibility(R.id.widget_today_next, View.GONE)
                }
                setOnClickPendingIntent(R.id.widget_root, openWorkoutsPi)
                setOnClickPendingIntent(R.id.widget_today_refresh, refreshPi)
            }
            mgr.updateAppWidget(widgetId, views)
        }
    }

    suspend fun updateLastRunWidgets(
        context: Context,
        specificIds: IntArray? = null
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appContext)
        val ids = specificIds ?: mgr.getAppWidgetIds(
            ComponentName(appContext, LastRunWidgetProvider::class.java)
        )
        if (ids.isEmpty()) return@withContext

        val entry = entryPoint(appContext)
        val palette = resolveWidgetPalette(appContext, entry)
        val unit = entry.prefsRepo().getProfile().distanceUnit
        val runs = entry.runSessionDao().getAll()
        val model = WidgetDataFormatter.formatLastRun(runs, distanceUnit = unit)
        val openRunsPi = launchTabPendingIntent(appContext, "runs", 201)

        ids.forEach { widgetId ->
            val views = RemoteViews(appContext.packageName, R.layout.widget_last_run).apply {
                applyCardTheme(this, palette)
                applyTileTheme(
                    this,
                    palette,
                    R.id.widget_last_tile_dist,
                    R.id.widget_last_tile_pace,
                    R.id.widget_last_tile_hr
                )
                applyTextColors(
                    this,
                    palette.textSecondary,
                    R.id.widget_last_header,
                    R.id.widget_last_dist_label,
                    R.id.widget_last_pace_label,
                    R.id.widget_last_hr_label,
                    R.id.widget_last_footer
                )
                setTextColor(R.id.widget_last_title, palette.textPrimary.toArgb())
                setTextColor(R.id.widget_last_dist, palette.accent.toArgb())
                setTextColor(R.id.widget_last_pace, palette.textPrimary.toArgb())
                setTextColor(R.id.widget_last_hr, palette.zone2.toArgb())

                setTextViewText(R.id.widget_last_meta_pill, model.metaPill)
                applyPillTheme(this, R.id.widget_last_meta_pill, WidgetTone.MUTED, palette)
                setTextViewText(R.id.widget_last_title, model.title)
                setTextViewText(R.id.widget_last_dist, model.distanceText)
                setTextViewText(R.id.widget_last_pace, model.paceText)
                setTextViewText(R.id.widget_last_hr, model.hrText)
                setTextViewText(R.id.widget_last_footer, model.footerText)
                setOnClickPendingIntent(R.id.widget_root, openRunsPi)
            }
            mgr.updateAppWidget(widgetId, views)
        }
    }

    suspend fun updateWeeklySummaryWidgets(
        context: Context,
        specificIds: IntArray? = null
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appContext)
        val ids = specificIds ?: mgr.getAppWidgetIds(
            ComponentName(appContext, WeeklySummaryWidgetProvider::class.java)
        )
        if (ids.isEmpty()) return@withContext

        val entry = entryPoint(appContext)
        val palette = resolveWidgetPalette(appContext, entry)
        val unit = entry.prefsRepo().getProfile().distanceUnit
        val runs = entry.runSessionDao().getAll()
        val model = WidgetDataFormatter.formatWeeklySummary(runs, distanceUnit = unit)
        val openRunsPi = launchTabPendingIntent(appContext, "runs", 301)

        ids.forEach { widgetId ->
            val views = RemoteViews(appContext.packageName, R.layout.widget_weekly_summary).apply {
                applyCardTheme(this, palette)
                applyTextColors(
                    this,
                    palette.textSecondary,
                    R.id.widget_week_header,
                    R.id.widget_week_pace_hr
                )
                setTextColor(R.id.widget_week_distance, palette.accent.toArgb())
                setTextColor(R.id.widget_week_time, palette.textPrimary.toArgb())

                setTextViewText(R.id.widget_week_count_pill, model.runCountPill)
                applyPillTheme(this, R.id.widget_week_count_pill, WidgetTone.CYAN, palette)
                setTextViewText(R.id.widget_week_distance, model.totalDistanceText)
                setTextViewText(R.id.widget_week_time, model.totalTimeText)
                setTextViewText(R.id.widget_week_pace_hr, model.avgPaceHrText)
                setOnClickPendingIntent(R.id.widget_root, openRunsPi)
            }
            mgr.updateAppWidget(widgetId, views)
        }
    }

    suspend fun updateHcRecoveryWidgets(
        context: Context,
        specificIds: IntArray? = null,
        forceSync: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appContext)
        val ids = specificIds ?: mgr.getAppWidgetIds(
            ComponentName(appContext, HcRecoveryWidgetProvider::class.java)
        )
        if (ids.isEmpty()) return@withContext

        val entry = entryPoint(appContext)
        val palette = resolveWidgetPalette(appContext, entry)
        val snapshot = resolveHcStatsSnapshot(entry, forceSync)
        val model = WidgetDataFormatter.formatHcRecovery(snapshot)
        val openRunsPi = launchTabPendingIntent(appContext, "runs", 401)
        val refreshPi = broadcastPendingIntent(
            appContext,
            HcRecoveryWidgetProvider::class.java,
            HcRecoveryWidgetProvider.ACTION_REFRESH,
            402
        )

        ids.forEach { widgetId ->
            val views = RemoteViews(appContext.packageName, R.layout.widget_hc_recovery).apply {
                applyCardTheme(this, palette)
                applyTileTheme(
                    this,
                    palette,
                    R.id.widget_hc_rec_tile_sleep,
                    R.id.widget_hc_rec_tile_rhr,
                    R.id.widget_hc_rec_tile_third
                )
                applyTextColors(
                    this,
                    palette.textSecondary,
                    R.id.widget_hc_rec_header,
                    R.id.widget_hc_rec_sleep_label,
                    R.id.widget_hc_rec_rhr_label,
                    R.id.widget_hc_rec_third_label,
                    R.id.widget_hc_rec_footer
                )
                applyIconTint(this, R.id.widget_hc_rec_refresh, palette.textSecondary)

                setTextViewText(R.id.widget_hc_rec_status_pill, model.statusPill)
                applyPillTheme(this, R.id.widget_hc_rec_status_pill, model.statusTone, palette)
                setTextViewText(R.id.widget_hc_rec_sleep, model.sleepText)
                setTextColor(R.id.widget_hc_rec_sleep, colorForTone(model.sleepTone, palette))
                setTextViewText(R.id.widget_hc_rec_rhr, model.rhrText)
                setTextColor(R.id.widget_hc_rec_rhr, colorForTone(model.rhrTone, palette))
                setTextViewText(R.id.widget_hc_rec_third_label, model.thirdLabel)
                setTextViewText(R.id.widget_hc_rec_third_val, model.thirdText)
                setTextColor(R.id.widget_hc_rec_third_val, colorForTone(model.thirdTone, palette))
                setTextViewText(R.id.widget_hc_rec_footer, model.footerText)
                setOnClickPendingIntent(R.id.widget_root, openRunsPi)
                setOnClickPendingIntent(R.id.widget_hc_rec_refresh, refreshPi)
            }
            mgr.updateAppWidget(widgetId, views)
        }
    }

    suspend fun updateHcDailyActivityWidgets(
        context: Context,
        specificIds: IntArray? = null,
        forceSync: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appContext)
        val ids = specificIds ?: mgr.getAppWidgetIds(
            ComponentName(appContext, HcDailyActivityWidgetProvider::class.java)
        )
        if (ids.isEmpty()) return@withContext

        val entry = entryPoint(appContext)
        val palette = resolveWidgetPalette(appContext, entry)
        val profile = entry.prefsRepo().getProfile()
        val snapshot = resolveHcStatsSnapshot(entry, forceSync)
        val model = WidgetDataFormatter.formatHcDailyActivity(
            snapshot = snapshot,
            stepGoal = profile.dailyStepGoal,
            distanceUnit = profile.distanceUnit
        )
        val openRunsPi = launchTabPendingIntent(appContext, "runs", 501)
        val refreshPi = broadcastPendingIntent(
            appContext,
            HcDailyActivityWidgetProvider::class.java,
            HcDailyActivityWidgetProvider.ACTION_REFRESH,
            502
        )

        ids.forEach { widgetId ->
            val views = RemoteViews(appContext.packageName, R.layout.widget_hc_daily_activity).apply {
                applyCardTheme(this, palette)
                applyTextColors(
                    this,
                    palette.textSecondary,
                    R.id.widget_hc_act_header,
                    R.id.widget_hc_act_footer
                )
                setTextColor(R.id.widget_hc_act_steps, palette.accent.toArgb())
                setTextColor(R.id.widget_hc_act_secondary, palette.textPrimary.toArgb())
                applyIconTint(this, R.id.widget_hc_act_refresh, palette.textSecondary)

                setTextViewText(R.id.widget_hc_act_goal_pill, model.goalPill)
                applyPillTheme(this, R.id.widget_hc_act_goal_pill, model.goalTone, palette)
                setTextViewText(R.id.widget_hc_act_steps, model.stepsText)
                setTextViewText(R.id.widget_hc_act_secondary, model.secondaryLine)
                setTextViewText(R.id.widget_hc_act_footer, model.footerText)
                setOnClickPendingIntent(R.id.widget_root, openRunsPi)
                setOnClickPendingIntent(R.id.widget_hc_act_refresh, refreshPi)
            }
            mgr.updateAppWidget(widgetId, views)
        }
    }

    suspend fun updateHcSleepWidgets(
        context: Context,
        specificIds: IntArray? = null,
        forceSync: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appContext)
        val ids = specificIds ?: mgr.getAppWidgetIds(
            ComponentName(appContext, HcSleepWidgetProvider::class.java)
        )
        if (ids.isEmpty()) return@withContext

        val entry = entryPoint(appContext)
        val palette = resolveWidgetPalette(appContext, entry)
        val snapshot = resolveHcStatsSnapshot(entry, forceSync)
        val model = WidgetDataFormatter.formatHcSleep(snapshot)
        val openRunsPi = launchTabPendingIntent(appContext, "runs", 601)
        val refreshPi = broadcastPendingIntent(
            appContext,
            HcSleepWidgetProvider::class.java,
            HcSleepWidgetProvider.ACTION_REFRESH,
            602
        )

        ids.forEach { widgetId ->
            val views = RemoteViews(appContext.packageName, R.layout.widget_hc_sleep).apply {
                applyCardTheme(this, palette)
                applyTextColors(
                    this,
                    palette.textSecondary,
                    R.id.widget_hc_sleep_header,
                    R.id.widget_hc_sleep_footer
                )
                setTextColor(R.id.widget_hc_sleep_duration, colorForTone(model.pillTone, palette))
                setTextColor(R.id.widget_hc_sleep_stages, palette.textPrimary.toArgb())
                applyIconTint(this, R.id.widget_hc_sleep_refresh, palette.textSecondary)

                setTextViewText(R.id.widget_hc_sleep_pill, model.pillText)
                applyPillTheme(this, R.id.widget_hc_sleep_pill, model.pillTone, palette)
                setTextViewText(R.id.widget_hc_sleep_duration, model.durationText)
                setTextViewText(R.id.widget_hc_sleep_stages, model.stagesOrAvgText)
                setTextViewText(R.id.widget_hc_sleep_footer, model.footerText)
                setOnClickPendingIntent(R.id.widget_root, openRunsPi)
                setOnClickPendingIntent(R.id.widget_hc_sleep_refresh, refreshPi)
            }
            mgr.updateAppWidget(widgetId, views)
        }
    }

    suspend fun updateHcHubWidgets(
        context: Context,
        specificIds: IntArray? = null,
        forceSync: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val mgr = AppWidgetManager.getInstance(appContext)
        val ids = specificIds ?: mgr.getAppWidgetIds(
            ComponentName(appContext, HcHubWidgetProvider::class.java)
        )
        if (ids.isEmpty()) return@withContext

        val entry = entryPoint(appContext)
        val palette = resolveWidgetPalette(appContext, entry)
        val profile = entry.prefsRepo().getProfile()
        val snapshot = resolveHcStatsSnapshot(entry, forceSync)
        val workouts = entry.workoutDao().getAll().mapNotNull { entity ->
            runCatching { entry.json().decodeFromString<WorkoutPlan>(entity.planJson) }.getOrNull()
        }
        val runs = entry.runSessionDao().getAll()
        val model = WidgetDataFormatter.formatHcHub(
            snapshot = snapshot,
            workouts = workouts,
            runs = runs,
            stepGoal = profile.dailyStepGoal,
            distanceUnit = profile.distanceUnit
        )

        val openWorkoutsPi = launchTabPendingIntent(appContext, "workouts", 701)
        val openRunsPi = launchTabPendingIntent(appContext, "runs", 702)
        val refreshPi = broadcastPendingIntent(
            appContext,
            HcHubWidgetProvider::class.java,
            HcHubWidgetProvider.ACTION_REFRESH,
            703
        )

        ids.forEach { widgetId ->
            val views = RemoteViews(appContext.packageName, R.layout.widget_hc_hub).apply {
                applyCardTheme(this, palette)
                applyTileTheme(
                    this,
                    palette,
                    R.id.widget_hub_tile_steps,
                    R.id.widget_hub_tile_dist,
                    R.id.widget_hub_tile_act_third,
                    R.id.widget_hub_tile_sleep,
                    R.id.widget_hub_tile_rhr,
                    R.id.widget_hub_tile_rec_third,
                    R.id.widget_hub_workout_card,
                    R.id.widget_hub_week_card
                )
                applyTextColors(
                    this,
                    palette.textSecondary,
                    R.id.widget_hub_header,
                    R.id.widget_hub_steps_label,
                    R.id.widget_hub_dist_label,
                    R.id.widget_hub_act_third_label,
                    R.id.widget_hub_sleep_label,
                    R.id.widget_hub_rhr_label,
                    R.id.widget_hub_rec_third_label,
                    R.id.widget_hub_workout_details,
                    R.id.widget_hub_week_sub,
                    R.id.widget_hub_footer
                )
                applyTextColors(
                    this,
                    palette.textPrimary,
                    R.id.widget_hub_dist_val,
                    R.id.widget_hub_workout_title
                )
                setTextColor(R.id.widget_hub_act_third_val, palette.zone2.toArgb())
                setTextColor(R.id.widget_hub_week_header, palette.zone2.toArgb())
                setTextColor(R.id.widget_hub_week_dist, palette.accent.toArgb())
                applyIconTint(this, R.id.widget_hub_refresh, palette.textSecondary)

                setTextViewText(R.id.widget_hub_status_pill, model.statusPill)
                applyPillTheme(this, R.id.widget_hub_status_pill, model.statusTone, palette)

                setTextViewText(R.id.widget_hub_steps_label, model.stepsLabel)
                setTextViewText(R.id.widget_hub_steps_val, model.stepsText)
                setTextColor(R.id.widget_hub_steps_val, colorForTone(model.stepsTone, palette))
                setTextViewText(R.id.widget_hub_dist_val, model.todayDistText)
                setTextViewText(R.id.widget_hub_act_third_label, model.activityThirdLabel)
                setTextViewText(R.id.widget_hub_act_third_val, model.activityThirdText)

                setTextViewText(R.id.widget_hub_sleep_val, model.sleepText)
                setTextColor(R.id.widget_hub_sleep_val, colorForTone(model.sleepTone, palette))
                setTextViewText(R.id.widget_hub_rhr_val, model.rhrText)
                setTextColor(R.id.widget_hub_rhr_val, colorForTone(model.rhrTone, palette))
                setTextViewText(R.id.widget_hub_rec_third_label, model.recoveryThirdLabel)
                setTextViewText(R.id.widget_hub_rec_third_val, model.recoveryThirdText)
                setTextColor(R.id.widget_hub_rec_third_val, colorForTone(model.recoveryThirdTone, palette))

                setTextViewText(R.id.widget_hub_workout_header, model.workoutHeader)
                setTextColor(R.id.widget_hub_workout_header, colorForTone(model.workoutHeaderTone, palette))
                setTextViewText(R.id.widget_hub_workout_title, model.workoutTitle)
                setTextViewText(R.id.widget_hub_workout_details, model.workoutDetails)

                setTextViewText(R.id.widget_hub_week_header, model.weekHeader)
                setTextViewText(R.id.widget_hub_week_dist, model.weekDistanceText)
                setTextViewText(R.id.widget_hub_week_sub, model.weekPaceHrText)

                setTextViewText(R.id.widget_hub_footer, model.footerText)

                setOnClickPendingIntent(R.id.widget_root, openRunsPi)
                setOnClickPendingIntent(R.id.widget_hub_workout_card, openWorkoutsPi)
                setOnClickPendingIntent(R.id.widget_hub_week_card, openRunsPi)
                setOnClickPendingIntent(R.id.widget_hub_refresh, refreshPi)
            }
            mgr.updateAppWidget(widgetId, views)
        }
    }

    private suspend fun resolveWidgetPalette(
        context: Context,
        entry: PaceGuardWidgetEntryPoint
    ): PaceGuardPalette {
        val appearance = entry.prefsRepo().getAppearance()
        val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val isDark = when (appearance.themeMode) {
            AppThemeMode.SYSTEM -> nightMask == Configuration.UI_MODE_NIGHT_YES
            AppThemeMode.DARK -> true
            AppThemeMode.LIGHT -> false
        }
        return PaceGuardPalette.resolve(isDark = isDark, scheme = appearance.colorScheme)
    }

    private fun applyCardTheme(views: RemoteViews, palette: PaceGuardPalette) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            views.setInt(R.id.widget_border, "setBackgroundResource", R.drawable.widget_card_border_tintable)
            views.setColorStateList(
                R.id.widget_border,
                "setBackgroundTintList",
                ColorStateList.valueOf(palette.hairlineBorder.toArgb())
            )
            views.setInt(R.id.widget_root, "setBackgroundResource", R.drawable.widget_card_surface_tintable)
            views.setColorStateList(
                R.id.widget_root,
                "setBackgroundTintList",
                ColorStateList.valueOf(palette.surfaceCard.toArgb())
            )
        } else {
            val bgRes = if (palette.isDark) R.drawable.widget_card_bg else R.drawable.widget_card_bg_light
            views.setInt(R.id.widget_root, "setBackgroundResource", bgRes)
        }
    }

    private fun applyTileTheme(
        views: RemoteViews,
        palette: PaceGuardPalette,
        vararg tileIds: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val tint = ColorStateList.valueOf(palette.elevatedSurface.toArgb())
            tileIds.forEach { id ->
                views.setInt(id, "setBackgroundResource", R.drawable.widget_metric_bg_tintable)
                views.setColorStateList(id, "setBackgroundTintList", tint)
            }
        } else {
            val bgRes = if (palette.isDark) R.drawable.widget_metric_bg else R.drawable.widget_metric_bg_light
            tileIds.forEach { id ->
                views.setInt(id, "setBackgroundResource", bgRes)
            }
        }
    }

    private fun applyPillTheme(
        views: RemoteViews,
        pillId: Int,
        tone: WidgetTone,
        palette: PaceGuardPalette
    ) {
        views.setTextColor(pillId, colorForTone(tone, palette))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val bgColor = when (tone) {
                WidgetTone.LIME -> palette.accent.copy(alpha = 0.16f)
                WidgetTone.AMBER -> palette.zone3.copy(alpha = 0.16f)
                WidgetTone.CYAN, WidgetTone.PRIMARY, WidgetTone.MUTED -> palette.elevatedSurface
            }
            views.setInt(pillId, "setBackgroundResource", R.drawable.widget_pill_bg_tintable)
            views.setColorStateList(pillId, "setBackgroundTintList", ColorStateList.valueOf(bgColor.toArgb()))
        } else {
            val bgRes = when (tone) {
                WidgetTone.LIME -> R.drawable.widget_pill_lime_bg
                WidgetTone.AMBER -> R.drawable.widget_pill_amber_bg
                WidgetTone.CYAN, WidgetTone.PRIMARY, WidgetTone.MUTED ->
                    if (palette.isDark) R.drawable.widget_pill_bg else R.drawable.widget_pill_bg_light
            }
            views.setInt(pillId, "setBackgroundResource", bgRes)
        }
    }

    private fun applyTextColors(views: RemoteViews, color: Color, vararg viewIds: Int) {
        val argb = color.toArgb()
        viewIds.forEach { id -> views.setTextColor(id, argb) }
    }

    private fun applyIconTint(views: RemoteViews, iconId: Int, color: Color) {
        views.setInt(iconId, "setColorFilter", color.toArgb())
    }

    private fun colorForTone(tone: WidgetTone, palette: PaceGuardPalette): Int = when (tone) {
        WidgetTone.LIME -> palette.accent
        WidgetTone.CYAN -> palette.zone2
        WidgetTone.AMBER -> palette.zone3
        WidgetTone.PRIMARY -> palette.textPrimary
        WidgetTone.MUTED -> palette.textSecondary
    }.toArgb()

    private suspend fun resolveHcStatsSnapshot(
        entry: PaceGuardWidgetEntryPoint,
        forceSync: Boolean
    ): HealthConnectStatsSnapshot? {
        val cached = entry.prefsRepo().getHcStatsSnapshot()
        val staleMs = 30 * 60 * 1000L
        val isStale = cached == null || (System.currentTimeMillis() - cached.syncedAtEpochMs) > staleMs
        return if (forceSync || isStale) {
            runCatching { entry.healthConnectManager().syncDailyHealthStats() }.getOrNull() ?: cached
        } else {
            cached
        }
    }

    private fun broadcastPendingIntent(
        context: Context,
        providerClass: Class<*>,
        action: String,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, providerClass).apply {
            this.action = action
        }
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun entryPoint(context: Context): PaceGuardWidgetEntryPoint {
        return EntryPointAccessors.fromApplication(
            context.applicationContext,
            PaceGuardWidgetEntryPoint::class.java
        )
    }

    private fun launchTabPendingIntent(context: Context, tab: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_START_TAB, tab)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
