package dev.paceguard.app

import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.AndroidEntryPoint
import dev.paceguard.app.data.prefs.AthletePreferencesRepository
import dev.paceguard.app.ui.AppLoadingOverlay
import dev.paceguard.app.ui.PaceGuardNavHost
import dev.paceguard.app.ui.theme.AppAppearanceConfig
import dev.paceguard.app.ui.theme.AppThemeMode
import dev.paceguard.app.ui.theme.PaceGuardTheme
import dev.paceguard.app.widget.PaceGuardWidgetUpdater
import kotlinx.coroutines.delay
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var prefsRepo: AthletePreferencesRepository

    private var requestedTab by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestedTab = intent?.getStringExtra(EXTRA_START_TAB)
        PaceGuardWidgetUpdater.requestRefreshAsync(applicationContext)
        setContent {
            val appearance by prefsRepo.appearanceFlow.collectAsStateWithLifecycle(
                initialValue = AppAppearanceConfig()
            )
            val systemDark = isSystemInDarkTheme()
            val isDark = when (appearance.themeMode) {
                AppThemeMode.SYSTEM -> systemDark
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
            }

            LaunchedEffect(isDark) {
                if (isDark) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(
                            AndroidColor.TRANSPARENT,
                            AndroidColor.TRANSPARENT
                        ),
                        navigationBarStyle = SystemBarStyle.light(
                            AndroidColor.TRANSPARENT,
                            AndroidColor.TRANSPARENT
                        )
                    )
                }
            }

            PaceGuardTheme(
                themeMode = appearance.themeMode,
                colorScheme = appearance.colorScheme
            ) {
                var showLoading by rememberSaveable { mutableStateOf(true) }
                LaunchedEffect(showLoading) {
                    if (showLoading) {
                        delay(1300L)
                        showLoading = false
                    }
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    PaceGuardNavHost(
                        requestedTab = requestedTab,
                        onRequestedTabConsumed = { requestedTab = null }
                    )
                    AppLoadingOverlay(visible = showLoading)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_START_TAB)?.let { tab ->
            requestedTab = tab
        }
    }

    companion object {
        const val EXTRA_START_TAB = "extra_start_tab"
    }
}
