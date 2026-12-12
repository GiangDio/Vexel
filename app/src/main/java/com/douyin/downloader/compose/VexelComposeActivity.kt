package com.douyin.downloader.compose

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableIntStateOf

/**
 * Vexel Beta 1 (com.vexelbeta1.downloader) — 100% Unified Jetpack Compose UI,
 * ZERO legacy MainActivity.java / XML UI conflicts!
 */
class VexelComposeActivity : ComponentActivity() {
    private val openFeedbackTrigger = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        VexelErrorReporter.install(applicationContext)
        if (intent?.getBooleanExtra("open_feedback", false) == true) {
            openFeedbackTrigger.intValue += 1
        }
        val sharedText = if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)
        } else null

        enableEdgeToEdge()
        setContent {
            VexelAppRoot(
                initialSharedText = sharedText,
                openFeedbackTrigger = openFeedbackTrigger.intValue,
                onDarkModeChanged = { isDark ->
                    enableEdgeToEdge(
                        statusBarStyle = if (isDark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                        navigationBarStyle = if (isDark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    )
                }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("open_feedback", false)) {
            openFeedbackTrigger.intValue += 1
        }
    }
}
