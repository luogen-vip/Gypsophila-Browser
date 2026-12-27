package com.luogen.xinggui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import com.luogen.xinggui.browser.BrowserController
import com.luogen.xinggui.ui.BrowserScreen
import com.luogen.xinggui.ui.Ink
import com.luogen.xinggui.ui.XingGuiTheme
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {
    private lateinit var controller: BrowserController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.parseColor("#071014")))

        controller = BrowserController(this)
        setContent {
            XingGuiTheme {
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(Ink.Night)) {
                    BrowserScreen(controller = controller, onExit = { finish() })
                }
            }
        }
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val url = intent?.dataString ?: return
        if (url.startsWith("http://") || url.startsWith("https://")) {
            controller.active?.load(url) ?: run { controller.newTab(url) }
        }
    }

    override fun onDestroy() {
        if (isFinishing) controller.tabs.forEach { it.close() }
        super.onDestroy()
    }
}
