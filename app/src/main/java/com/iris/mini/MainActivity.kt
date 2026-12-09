package com.iris.mini

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.iris.mini.data.CrashReporter
import com.iris.mini.data.Memory
import com.iris.mini.data.Prefs
import com.iris.mini.data.TranscriptStore
import com.iris.mini.tools.ToolRegistry
import com.iris.mini.ui.IrisBackground
import com.iris.mini.ui.IrisTheme
import com.iris.mini.ui.VoiceScreen
import com.iris.mini.voice.GeminiLiveClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashReporter.install(applicationContext)

        lifecycleScope.launch(Dispatchers.IO) {
            val prefs = Prefs(applicationContext)
            // Warm in-memory caches and DNS/TLS before the user taps mic or types.
            val hasCreds = prefs.hasCredentials()
            ToolRegistry.warmDeclarations()
            Memory.load(applicationContext)
            if (hasCreds) {
                GeminiLiveClient.prewarmEndpoint(prefs.serverUrl)
            }
            TranscriptStore.prune(applicationContext, prefs.transcriptRetentionDays)
            CrashReporter.uploadIfConfigured(applicationContext)
        }

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            IrisTheme {
                Surface(color = IrisBackground, modifier = Modifier.fillMaxSize()) {
                    VoiceScreen()
                }
            }
        }
    }
}
