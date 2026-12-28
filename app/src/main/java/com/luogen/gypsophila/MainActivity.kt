package com.luogen.gypsophila

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.luogen.gypsophila.browser.BrowserController
import com.luogen.gypsophila.browser.WebNotifications
import com.luogen.gypsophila.ui.BrowserScreen
import com.luogen.gypsophila.ui.GypsophilaTheme
import com.luogen.gypsophila.ui.Ink

class MainActivity : ComponentActivity() {
    private lateinit var controller: BrowserController
    private var pendingFilePick: ((Array<Uri>?) -> Unit)? = null
    private var pendingPermissionRequest: Pair<Array<String>, (BooleanArray) -> Unit>? = null

    private val filePicker = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val callback = pendingFilePick
        pendingFilePick = null
        callback?.invoke(uris?.toTypedArray())
    }

    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val pending = pendingPermissionRequest
        pendingPermissionRequest = null
        if (pending != null) {
            pending.second(pending.first.map {
                grants[it] == true || ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
            }.toBooleanArray())
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(android.graphics.Color.parseColor("#071014")))

        controller = BrowserController(
            activity = this,
            pickFiles = { mimes, callback ->
                pendingFilePick = callback
                runOnUiThread {
                    filePicker.launch(mimes.ifEmpty { arrayOf("*/*") })
                }
            },
            requestPermissions = { permissions, callback ->
                runOnUiThread {
                    val missing = permissions.filter {
                        ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
                    }
                    if (missing.isEmpty()) {
                        callback(BooleanArray(permissions.size) { true })
                    } else {
                        pendingPermissionRequest = permissions to callback
                        permissionLauncher.launch(missing.toTypedArray())
                    }
                }
            }
        )
        controller.onFullscreenChange = { enabled ->
            runOnUiThread {
                val bars = WindowCompat.getInsetsController(window, window.decorView)
                bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (enabled) bars.hide(WindowInsetsCompat.Type.systemBars())
                else bars.show(WindowInsetsCompat.Type.systemBars())
            }
        }

        setContent {
            GypsophilaTheme {
                Box(Modifier.fillMaxSize().background(Ink.Night)) {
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
        intent?.getStringExtra("web_notification_tag")?.let { tag ->
            WebNotifications.click(this, tag)
            return
        }
        val url = intent?.dataString ?: return
        if (url.startsWith("http://") || url.startsWith("https://")) {
            controller.active?.load(url) ?: run { controller.newTab(url) }
        }
    }

    override fun onStart() {
        super.onStart()
        controller.onHostStart()
    }

    override fun onResume() {
        super.onResume()
        controller.onHostResume()
    }

    override fun onPause() {
        controller.onHostPause()
        super.onPause()
    }

    override fun onStop() {
        controller.onHostStop()
        super.onStop()
    }

    override fun onDestroy() {
        if (isFinishing) controller.tabs.forEach { it.close() }
        super.onDestroy()
    }
}
