package dev.xarchives.manager

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import dev.xarchives.manager.core.ArchiveEngine
import dev.xarchives.manager.core.FileEngine
import dev.xarchives.manager.core.LocalAiEngine
import dev.xarchives.manager.data.SettingsStore
import dev.xarchives.manager.ui.XArchivesRootScreen

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )

        val store = SettingsStore(applicationContext)
        val initialSettings = store.load()
        applyPreferredRefreshRate(initialSettings.highRefresh120Hz)

        val fileEngine = FileEngine(applicationContext, store)
        val archiveEngine = ArchiveEngine()
        val aiEngine = LocalAiEngine(fileEngine, archiveEngine)

        setContent {
            MaterialTheme {
                XArchivesRootScreen(
                    store = store,
                    fileEngine = fileEngine,
                    archiveEngine = archiveEngine,
                    aiEngine = aiEngine,
                    onRefreshRateChanged = { enabled -> applyPreferredRefreshRate(enabled) }
                )
            }
        }
    }

    /**
     * Requests the highest available hardware refresh rate (120Hz / 144Hz / 90Hz)
     * matching the display's current physical resolution for buttery-smooth scrolling & animations.
     */
    private fun applyPreferredRefreshRate(enableHighRefresh: Boolean) {
        runCatching {
            val disp: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display
            else @Suppress("DEPRECATION") windowManager.defaultDisplay
            val currentMode = disp?.mode ?: return@runCatching
            val modes = disp.supportedModes ?: return@runCatching
            val sameRes = modes.filter {
                it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight
            }
            val chosen = if (enableHighRefresh) {
                sameRes.maxByOrNull { it.refreshRate }
            } else {
                sameRes.minByOrNull { kotlin.math.abs(it.refreshRate - 60f) }
            }
            if (chosen != null) {
                val attrs = window.attributes
                attrs.preferredDisplayModeId = chosen.modeId
                attrs.preferredRefreshRate = chosen.refreshRate
                window.attributes = attrs
            }
        }
    }
}
