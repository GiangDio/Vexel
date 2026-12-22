package com.douyin.downloader.compose

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf

/**
 * Vexel Beta 1 (com.vexelbeta1.downloader) — 100% Unified Jetpack Compose UI,
 * ZERO legacy MainActivity.java / XML UI conflicts!
 */
class VexelComposeActivity : ComponentActivity() {
    private val openFeedbackTrigger = mutableIntStateOf(0)
    private val openHarmanTrigger = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        VexelI18n.init(applicationContext)
        VexelErrorReporter.install(applicationContext)
        if (intent?.getBooleanExtra("open_feedback", false) == true) {
            openFeedbackTrigger.intValue += 1
        }
        if (intent?.getBooleanExtra("open_harman", false) == true) {
            openHarmanTrigger.intValue += 1
        }
        val sharedText = if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            intent.getStringExtra(Intent.EXTRA_TEXT)
        } else null

        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                window.decorView.isForceDarkAllowed = false
            } catch (_: Throwable) {}
        }
        setContent {
            val activeLang by VexelI18n.activeLang.collectAsState()
            CompositionLocalProvider(LocalVexelLang provides activeLang) {
                VexelAppRoot(
                    initialSharedText = sharedText,
                    openFeedbackTrigger = openFeedbackTrigger.intValue,
                    openHarmanTrigger = openHarmanTrigger.intValue,
                    onDarkModeChanged = { isDark ->
                        enableEdgeToEdge(
                            statusBarStyle = if (isDark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                            navigationBarStyle = if (isDark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                        )
                    }
                )
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        VexelI18n.onConfigurationChanged(applicationContext, newConfig)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("open_feedback", false)) {
            openFeedbackTrigger.intValue += 1
        }
        if (intent.getBooleanExtra("open_harman", false)) {
            openHarmanTrigger.intValue += 1
        }
    }
}
