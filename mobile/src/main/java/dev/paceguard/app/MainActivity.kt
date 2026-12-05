package dev.paceguard.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import dagger.hilt.android.AndroidEntryPoint
import dev.paceguard.app.health.HealthConnectSyncWorker
import dev.paceguard.app.intervals.IntervalsIcuSyncWorker
import dev.paceguard.app.ui.AppLoadingOverlay
import dev.paceguard.app.ui.PaceGuardNavHost
import dev.paceguard.app.ui.theme.PaceGuardTheme
import kotlinx.coroutines.delay

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        HealthConnectSyncWorker.schedulePeriodic(applicationContext)
        IntervalsIcuSyncWorker.schedulePeriodic(applicationContext)
        setContent {
            PaceGuardTheme {
                var showLoading by rememberSaveable { mutableStateOf(true) }
                LaunchedEffect(showLoading) {
                    if (showLoading) {
                        delay(1300L)
                        showLoading = false
                    }
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    PaceGuardNavHost()
                    AppLoadingOverlay(visible = showLoading)
                }
            }
        }
    }
}
