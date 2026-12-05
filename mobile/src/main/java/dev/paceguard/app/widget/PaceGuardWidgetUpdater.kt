package dev.paceguard.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import dev.paceguard.app.MainActivity
import dev.paceguard.app.R
import dev.paceguard.app.data.local.RunSessionDao
import dev.paceguard.app.data.local.WorkoutDao
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.shared.model.WorkoutPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

@EntryPoint
@InstallIn(SingletonComponent::class)
interface PaceGuardWidgetEntryPoint {
    fun workoutDao(): WorkoutDao
    fun runSessionDao(): RunSessionDao
    fun prefsRepo(): AthletePreferencesRepository
    fun json(): Json
}

object PaceGuardWidgetUpdater {

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun requestRefreshAsync(context: Context) {
        val appContext = context.applicationContext
        bgScope.launch {
            runCatching { updateAllWidgets(appContext) }
        }
    }

    suspend fun updateAllWidgets(context: Context) {
        updateTodayWorkoutWidgets(context)
        updateLastRunWidgets(context)
        updateWeeklySummaryWidgets(context)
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

        ids.forEach { widgetId ->
            val views = RemoteViews(appContext.packageName, R.layout.widget_today_workout).apply {
                setTextViewText(R.id.widget_today_badge, model.badgeText)
                setInt(
                    R.id.widget_today_badge,
                    "setBackgroundResource",
                    if (model.isTodayHighlighted) R.drawable.widget_pill_lime_bg else R.drawable.widget_pill_bg
                )
                setTextColor(
                    R.id.widget_today_badge,
                    appContext.getColor(
                        if (model.isTodayHighlighted) R.color.pg_signal_lime else R.color.pg_zone2
                    )
                )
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
        val unit = entry.prefsRepo().getProfile().distanceUnit
        val runs = entry.runSessionDao().getAll()
        val model = WidgetDataFormatter.formatLastRun(runs, distanceUnit = unit)
        val openRunsPi = launchTabPendingIntent(appContext, "runs", 201)

        ids.forEach { widgetId ->
            val views = RemoteViews(appContext.packageName, R.layout.widget_last_run).apply {
                setTextViewText(R.id.widget_last_meta_pill, model.metaPill)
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
        val unit = entry.prefsRepo().getProfile().distanceUnit
        val runs = entry.runSessionDao().getAll()
        val model = WidgetDataFormatter.formatWeeklySummary(runs, distanceUnit = unit)
        val openRunsPi = launchTabPendingIntent(appContext, "runs", 301)

        ids.forEach { widgetId ->
            val views = RemoteViews(appContext.packageName, R.layout.widget_weekly_summary).apply {
                setTextViewText(R.id.widget_week_count_pill, model.runCountPill)
                setTextViewText(R.id.widget_week_distance, model.totalDistanceText)
                setTextViewText(R.id.widget_week_time, model.totalTimeText)
                setTextViewText(R.id.widget_week_pace_hr, model.avgPaceHrText)
                setOnClickPendingIntent(R.id.widget_root, openRunsPi)
            }
            mgr.updateAppWidget(widgetId, views)
        }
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
