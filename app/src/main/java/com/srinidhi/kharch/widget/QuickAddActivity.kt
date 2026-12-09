package com.srinidhi.kharch.widget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.srinidhi.kharch.KharchRoot
import com.srinidhi.kharch.data.prefs.Settings
import com.srinidhi.kharch.data.prefs.SettingsStore
import com.srinidhi.kharch.ui.addedit.AddEditMode
import com.srinidhi.kharch.ui.addedit.AddEditRoute
import com.srinidhi.kharch.ui.glass.FrostedBackdrop
import com.srinidhi.kharch.ui.theme.currentGlassTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Lightweight quick-add activity launched directly from the Kharch Glance home-screen widget.
 * Keeps standard launchMode and non-exported manifest configuration (AGENTS.md rule 7).
 */
@AndroidEntryPoint
class QuickAddActivity : ComponentActivity() {

    @Inject lateinit var settingsStore: SettingsStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings by settingsStore.settings.collectAsStateWithLifecycle(initialValue = Settings())
            KharchRoot(
                settings = settings,
                nav = {
                    val glass = currentGlassTheme()
                    FrostedBackdrop(
                        modifier = Modifier.fillMaxSize(),
                        overlay = glass.colors.backdropOverlay,
                    ) {
                        Box(modifier = Modifier.fillMaxSize().systemBarsPadding()) {
                            AddEditRoute(
                                mode = AddEditMode.ADD,
                                expenseId = null,
                                dateEpochDay = 0L,
                                quickAdd = true,
                                onDismiss = { finish() },
                                onManageCategories = { finish() },
                            )
                        }
                    }
                },
            )
        }
    }
}
