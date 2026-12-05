package dev.paceguard.app.wear

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.wear.ambient.AmbientLifecycleObserver
import dagger.hilt.android.AndroidEntryPoint
import dev.paceguard.app.wear.ui.LocalAmbientMode
import dev.paceguard.app.wear.ui.WearNavGraph
import dev.paceguard.app.wear.ui.theme.PaceGuardWearTheme

@AndroidEntryPoint
class WearMainActivity : ComponentActivity(), AmbientLifecycleObserver.AmbientLifecycleCallback {

    private lateinit var ambientObserver: AmbientLifecycleObserver
    private var isAmbient by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ambientObserver = AmbientLifecycleObserver(this, this)
        lifecycle.addObserver(ambientObserver)

        setContent {
            PaceGuardWearTheme {
                CompositionLocalProvider(LocalAmbientMode provides isAmbient) {
                    WearNavGraph()
                }
            }
        }
    }

    override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
        isAmbient = true
    }

    override fun onExitAmbient() {
        isAmbient = false
    }

    override fun onUpdateAmbient() = Unit
}
