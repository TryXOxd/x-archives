package dev.xarchives.manager

import android.graphics.Color
import android.os.Bundle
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
        val fileEngine = FileEngine(applicationContext, store)
        val archiveEngine = ArchiveEngine()
        val aiEngine = LocalAiEngine(fileEngine, archiveEngine)

        setContent {
            MaterialTheme {
                XArchivesRootScreen(
                    store = store,
                    fileEngine = fileEngine,
                    archiveEngine = archiveEngine,
                    aiEngine = aiEngine
                )
            }
        }
    }
}
