package dev.xarchives.manager

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.Display
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.xarchives.manager.core.ArchiveEngine
import dev.xarchives.manager.core.FileEngine
import dev.xarchives.manager.core.LocalAiEngine
import dev.xarchives.manager.core.MusicServiceBridge
import dev.xarchives.manager.data.SettingsStore
import dev.xarchives.manager.ui.XArchivesRootScreen

class MainActivity : ComponentActivity() {

    private var inPipMode by mutableStateOf(false)
    private var openMusicSignal by mutableStateOf(0)
    private var videoPipActive = false
    private var videoPipAspect = Rational(16, 9)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )

        if (intent?.getBooleanExtra(MusicServiceBridge.EXTRA_OPEN_MUSIC, false) == true) {
            openMusicSignal++
        }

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
                    onRefreshRateChanged = { enabled -> applyPreferredRefreshRate(enabled) },
                    isInPipMode = inPipMode,
                    openMusicSignal = openMusicSignal,
                    onVideoPipState = { active, w, h ->
                        videoPipActive = active
                        if (w > 0 && h > 0) {
                            val clamped = (w.toFloat() / h.toFloat()).coerceIn(0.45f, 2.35f)
                            videoPipAspect = Rational((clamped * 100).toInt(), 100)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            runCatching {
                                setPictureInPictureParams(
                                    PictureInPictureParams.Builder()
                                        .setAspectRatio(videoPipAspect)
                                        .setAutoEnterEnabled(active)
                                        .build()
                                )
                            }
                        }
                    },
                    onEnterPip = { enterVideoPip() }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(MusicServiceBridge.EXTRA_OPEN_MUSIC, false)) {
            openMusicSignal++
        }
    }

    fun enterVideoPip() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val builder = PictureInPictureParams.Builder().setAspectRatio(videoPipAspect)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    builder.setAutoEnterEnabled(true)
                }
                enterPictureInPictureMode(builder.build())
            }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (videoPipActive && !isInPictureInPictureMode) {
            enterVideoPip()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode = isInPictureInPictureMode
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
