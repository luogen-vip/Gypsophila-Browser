package com.luogen.xinggui.browser

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.URLUtil
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import java.io.File
import java.nio.charset.StandardCharsets

object Engine {
    private var runtime: GeckoRuntime? = null

    @Synchronized
    fun get(context: Context, prefs: Prefs): GeckoRuntime {
        runtime?.let { return it }
        val app = context.applicationContext
        val builder = GeckoRuntimeSettings.Builder()
        runCatching { builder.configFilePath(writePrefs(app)) }
        builder.javaScriptEnabled(prefs.javascript)
        builder.webFontsEnabled(true)
        builder.loginAutofillEnabled(true)
        builder.fontSizeFactor(1.0f)
        builder.preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_DARK)
        val r = runCatching { GeckoRuntime.create(app, builder.build()) }
            .getOrElse { GeckoRuntime.getDefault(app) }
        runtime = r
        return r
    }

    private fun writePrefs(ctx: Context): String {
        val file = File(ctx.filesDir, "xinggui-gecko.yaml")
        val text = """
            prefs:
              xpinstall.signatures.required: false
              extensions.autoDisableScopes: 0
              extensions.enabledScopes: 15
              extensions.installDistroAddons: true
              dom.webgpu.enabled: true
              dom.payments.request.enabled: true
              dom.payments.request.supportedRegions: "US,CA,GB,AU,CN,DE,FR,JP,KR,SG"
              dom.ipc.processCount: 8
              network.http.http3.enable: true
              network.http.rcwn.enabled: true
              network.http.max-connections: 900
              network.http.max-connections-per-server: 24
              network.http.max-persistent-connections-per-server: 12
              network.http.speculative-parallel-limit: 16
              network.predictor.enabled: true
              network.dns.disablePrefetch: false
              network.prefetch-next: true
              browser.cache.memory.capacity: 262144
        """.trimIndent()
        file.writeText(text, StandardCharsets.UTF_8)
        return file.absolutePath
    }
}

class BrowserTab(
    val id: Long,
    private val context: Context,
    private val prefs: Prefs,
    val session: GeckoSession,
    private val onChanged: () -> Unit,
) {
    var title by mutableStateOf("新标签页")
        private set
    var url by mutableStateOf("")
        private set
    var progress by mutableIntStateOf(0)
        private set
    var loading by mutableStateOf(false)
        private set
    var canBack by mutableStateOf(false)
        private set
    var canForward by mutableStateOf(false)
        private set
    var hasPage by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    init {
        session.settings.useTrackingProtection = true
        session.settings.userAgentMode = if (prefs.desktopMode) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        session.settings.viewportMode = if (prefs.desktopMode) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        session.open(Engine.get(context, prefs))
        GeckoSessionAdapters.install(session, object : GeckoSessionAdapters.Callbacks {
            override fun onLocation(url: String) {
                this@BrowserTab.url = url
                hasPage = true
                onChanged()
            }
            override fun onCanGoBack(value: Boolean) { canBack = value; onChanged() }
            override fun onCanGoForward(value: Boolean) { canForward = value; onChanged() }
            override fun onLoadError(code: Int) {
                error = "网页加载失败（$code）"
                loading = false
                onChanged()
            }
            override fun onPageStart(url: String) {
                loading = true; error = null; progress = 3; hasPage = true
                if (url.isNotBlank()) this@BrowserTab.url = url
                onChanged()
            }
            override fun onProgress(percent: Int) { progress = percent; onChanged() }
            override fun onPageStop(success: Boolean) {
                loading = false
                progress = if (success) 100 else 0
                onChanged()
            }
            override fun onTitle(title: String) {
                this@BrowserTab.title = title
                onChanged()
            }
            override fun onExternalResponse(response: WebResponse) { download(response) }
            override fun onCrash() {
                error = "渲染进程崩溃，点刷新重试"
                loading = false
                onChanged()
            }
            override fun onAlert(message: String) {
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            }
        })
    }

    fun load(input: String) {
        val target = prefs.normalize(input)
        error = null
        loading = true
        progress = 3
        hasPage = true
        session.loadUri(target)
        onChanged()
    }

    fun reload() { error = null; progress = 3; loading = true; session.reload(); onChanged() }
    fun stop() { session.stop(); loading = false; onChanged() }
    fun back() { session.goBack(); onChanged() }
    fun forward() { session.goForward(); onChanged() }
    fun setDesktop(enabled: Boolean) {
        session.settings.userAgentMode = if (enabled) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        session.settings.viewportMode = if (enabled) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        session.reload()
        onChanged()
    }
    fun close() { runCatching { session.close() } }

    private fun download(response: WebResponse) {
        runCatching {
            val uri = Uri.parse(response.uri)
            val mime = response.headers?.get("Content-Type")
            val name = URLUtil.guessFileName(response.uri, response.headers?.get("Content-Disposition"), mime)
            val request = DownloadManager.Request(uri)
            request.setMimeType(mime)
            request.setTitle(name)
            request.setDescription("星轨浏览器下载")
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            } else {
                request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, name)
            }
            response.headers?.forEach { (k, v) -> runCatching { request.addRequestHeader(k, v) } }
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            Toast.makeText(context, "已加入下载：$name", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, "下载失败：${it.message}", Toast.LENGTH_LONG).show()
        }
    }
}

class BrowserController(private val context: Context) {
    val prefs = Prefs(context)
    val tabs = mutableStateListOf<BrowserTab>()
    var activeId by mutableStateOf<Long?>(null)
        private set
    private var nextId = 1L

    val active: BrowserTab? get() = tabs.firstOrNull { it.id == activeId }

    init { newTab(null) }

    fun newTab(url: String? = null): BrowserTab {
        val id = nextId++
        val tab = BrowserTab(id, context, prefs, GeckoSession(), ::notifyChanged)
        tabs.add(tab)
        activeId = id
        if (!url.isNullOrBlank()) tab.load(url)
        return tab
    }

    fun select(tab: BrowserTab) { activeId = tab.id; notifyChanged() }
    fun close(tab: BrowserTab) {
        tab.close()
        tabs.remove(tab)
        if (tabs.isEmpty()) newTab(null)
        if (activeId == tab.id) activeId = tabs.lastOrNull()?.id
        notifyChanged()
    }

    fun setJavascript(enabled: Boolean) {
        prefs.javascript = enabled
        Engine.get(context, prefs).settings.setJavaScriptEnabled(enabled)
        notifyChanged()
    }

    fun setDarkPages(enabled: Boolean) {
        prefs.darkPages = enabled
        Engine.get(context, prefs).settings.setPreferredColorScheme(
            if (enabled) GeckoRuntimeSettings.COLOR_SCHEME_DARK else GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
        )
        notifyChanged()
    }

    private fun notifyChanged() { /* Compose reads mutable state directly. */ }
}
