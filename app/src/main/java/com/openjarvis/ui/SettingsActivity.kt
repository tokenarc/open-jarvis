package com.openjarvis.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import com.openjarvis.graphify.GraphifyRepository
import com.openjarvis.llm.UniversalAdapter
import com.openjarvis.ui.settings.SettingsScreen
import com.openjarvis.ui.theme.OpenJarvisTheme
import com.openjarvis.util.LocaleHelper
import com.openjarvis.voice.VoiceManager

class SettingsActivity : ComponentActivity() {

    private lateinit var universalAdapter: UniversalAdapter
    private lateinit var voiceManager: VoiceManager
    private lateinit var graphifyRepo: GraphifyRepository

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        universalAdapter = UniversalAdapter(this)
        voiceManager = VoiceManager(this).apply { initialize() }
        graphifyRepo = GraphifyRepository(this)

        val isRtl = LocaleHelper.isRtl(this)

        setContent {
            OpenJarvisTheme(isRtl = isRtl) {
                SettingsScreen(
                    universalAdapter = universalAdapter,
                    voiceManager = voiceManager,
                    graphifyRepo = graphifyRepo,
                    onNavigateBack = { finish() },
                    onLanguageChanged = { recreate() },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        voiceManager.release()
    }
}