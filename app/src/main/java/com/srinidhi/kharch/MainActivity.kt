package com.srinidhi.kharch

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.srinidhi.kharch.data.prefs.Settings
import com.srinidhi.kharch.data.prefs.SettingsStore
import com.srinidhi.kharch.data.prefs.ThemePreference
import com.srinidhi.kharch.sync.SyncCoordinator
import com.srinidhi.kharch.sync.SyncStateHolder
import com.srinidhi.kharch.sync.SyncTrigger
import com.srinidhi.kharch.ui.auth.SignInFlow
import com.srinidhi.kharch.ui.navigation.AppNavHost
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Single-Activity host. Edge-to-edge runs after super.onCreate() (AGENTS.md rule 2).
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var settingsStore: SettingsStore

    @Inject lateinit var syncTrigger: SyncTrigger

    @Inject lateinit var syncCoordinator: SyncCoordinator

    @Inject lateinit var syncStateHolder: SyncStateHolder

    @Inject lateinit var signInFlow: SignInFlow

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by settingsStore.settings.collectAsStateWithLifecycle(initialValue = Settings())
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (settings.theme) {
                ThemePreference.SYSTEM -> systemDark
                ThemePreference.DARK -> true
                ThemePreference.LIGHT -> false
            }

            DisposableEffect(darkTheme) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
                onDispose {}
            }

            LaunchedEffect(Unit) {
                syncTrigger.schedulePeriodicSync()
                if (settings.activeAuthUid == null) {
                    signInFlow.trySilentSignIn(this@MainActivity)
                }
            }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        syncTrigger.requestForegroundSync()
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            KharchRoot(
                settings = settings,
                nav = {
                    AppNavHost(
                        syncCoordinator = syncCoordinator,
                        syncStateHolder = syncStateHolder,
                        isSignedIn = settings.activeAuthUid != null,
                    )
                },
            )
        }
    }
}
