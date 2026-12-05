package dev.paceguard.app.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import dev.paceguard.app.intervals.IntervalsIcuSyncWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TodayWorkoutWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                PaceGuardWidgetUpdater.updateTodayWorkoutWidgets(context, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            val pending = goAsync()
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                try {
                    val cfg = runCatching {
                        PaceGuardWidgetUpdater.entryPoint(context).prefsRepo().getIntervalsIcuConfig()
                    }.getOrNull()
                    if (cfg != null && cfg.apiKey.isNotBlank()) {
                        IntervalsIcuSyncWorker.triggerNow(context)
                    }
                    PaceGuardWidgetUpdater.updateTodayWorkoutWidgets(context)
                } finally {
                    pending.finish()
                }
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "dev.paceguard.app.widget.ACTION_REFRESH_TODAY_WORKOUT"
    }
}
