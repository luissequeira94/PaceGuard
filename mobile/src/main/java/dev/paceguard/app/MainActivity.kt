package dev.paceguard.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dagger.hilt.android.AndroidEntryPoint
import dev.paceguard.app.health.HealthConnectSyncWorker
import dev.paceguard.app.ui.PaceGuardNavHost
import dev.paceguard.app.ui.theme.PaceGuardTheme

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        HealthConnectSyncWorker.schedulePeriodic(applicationContext)
        setContent {
            PaceGuardTheme {
                PaceGuardNavHost()
            }
        }
    }
}
