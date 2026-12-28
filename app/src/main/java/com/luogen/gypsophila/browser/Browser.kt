package com.luogen.gypsophila.browser

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.content.Intent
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
        val file = File(ctx.filesDir, "gypsophila-gecko.yaml")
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
              media.autoplay.default: 0
              media.autoplay.blocking_policy: 0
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
              browser.cache.disk.enable: true
              browser.cache.disk.capacity: 524288
              toolkit.scrollbox.verticalScrollDistance: 6
        """.trimIndent()
        file.writeText(text, StandardCharsets.UTF_8)
        return file.absolutePath
    }
}

typealias PermissionRequest = (Array<String>, (BooleanArray) -> Unit) -> Unit
typealias FilePickRequest = (Array<String>, (Array<Uri>?) -> Unit) -> Unit

class BrowserTab(
    val id: Long,
    private val context: Context,
    private val prefs: Prefs,
    val session: GeckoSession,
    private val onChanged: () -> Unit,
    private val requestPermissions: PermissionRequest,
    private val pickFiles: FilePickRequest,
    private val newSession: (String) -> GeckoSession,
    private val onVisited: (String, String) -> Unit,
    private val onFullscreenChanged: (Boolean) -> Unit,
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
    var bookmarked by mutableStateOf(false)
        private set
    var fullscreen by mutableStateOf(false)
        private set
    var contextLink by mutableStateOf<String?>(null)
        private set
    var contextText by mutableStateOf<String?>(null)
        private set

    init {
        session.settings.useTrackingProtection = prefs.trackingProtection
        session.settings.userAgentMode = if (prefs.desktopMode) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        session.settings.viewportMode = if (prefs.desktopMode) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        session.open(Engine.get(context, prefs))
        GeckoSessionAdapters.install(session, object : GeckoSessionAdapters.Callbacks {
            override fun onLocation(url: String) {
                this@BrowserTab.url = url
                hasPage = true
                bookmarked = prefs.isBookmarked(url)
                onChanged()
            }
            override fun onCanGoBack(value: Boolean) { canBack = value; onChanged() }
            override fun onCanGoForward(value: Boolean) { canForward = value; onChanged() }
            override fun onLoadError(code: Int) {
                error = when (code) {
                    51 -> "连接超时（错误 51）"
                    37 -> "找不到服务器（错误 37）"
                    35 -> "连接被中断（错误 35）"
                    67 -> "连接被拒绝（错误 67）"
                    115 -> "设备当前没有网络（错误 115）"
                    else -> "网页加载失败（$code）"
                }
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
                if (success) {
                    onVisited(this@BrowserTab.url, this@BrowserTab.title)
                    bookmarked = prefs.isBookmarked(this@BrowserTab.url)
                }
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
            override fun onFullScreen(enabled: Boolean) {
                fullscreen = enabled
                onFullscreenChanged(enabled)
                onChanged()
            }
            override fun onContextMenu(linkUri: String?, linkText: String?) {
                contextLink = linkUri
                contextText = linkText
                onChanged()
            }
            override fun onAndroidPermissionsRequest(
                permissions: Array<String>,
                callback: GeckoSession.PermissionDelegate.Callback
            ) {
                requestPermissions(permissions) { granted ->
                    if (granted.all { it }) callback.grant() else callback.reject()
                }
            }
            override fun onMediaPermissionRequest(
                uri: String,
                videoSources: Array<GeckoSession.PermissionDelegate.MediaSource>?,
                audioSources: Array<GeckoSession.PermissionDelegate.MediaSource>?,
                callback: GeckoSession.PermissionDelegate.MediaCallback
            ) {
                val video = videoSources?.firstOrNull()
                val audio = audioSources?.firstOrNull()
                val needed = buildList {
                    if (video != null) add(Manifest.permission.CAMERA)
                    if (audio != null) add(Manifest.permission.RECORD_AUDIO)
                }.toTypedArray()
                requestPermissions(needed) { granted ->
                    if (granted.all { it }) callback.grant(video, audio) else callback.reject()
                }
            }

            override fun onContentPermissionRequest(
                permission: GeckoSession.PermissionDelegate.ContentPermission
            ): GeckoResult<Int> {
                val result = GeckoResult<Int>()
                when (permission.permission) {
                    GeckoSession.PermissionDelegate.PERMISSION_GEOLOCATION -> {
                        requestPermissions(arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION
                        )) { granted ->
                            result.complete(
                                if (granted.any { it }) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                                else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                            )
                        }
                    }
                    GeckoSession.PermissionDelegate.PERMISSION_DESKTOP_NOTIFICATION -> {
                        if (android.os.Build.VERSION.SDK_INT < 33) {
                            result.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW)
                        } else {
                            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) { granted ->
                                result.complete(
                                    if (granted.all { it }) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                                    else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY
                                )
                            }
                        }
                    }
                    GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE -> {
                        result.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW)
                    }
                    else -> result.complete(GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY)
                }
                return result
            }

            override fun onFilePrompt(prompt: GeckoSession.PromptDelegate.FilePrompt): GeckoResult<GeckoSession.PromptDelegate.PromptResponse> {
                val result = GeckoResult<GeckoSession.PromptDelegate.PromptResponse>()
                val mimes = prompt.mimeTypes ?: emptyArray()
                pickFiles(mimes) { uris ->
                    val response = if (uris.isNullOrEmpty()) prompt.dismiss()
                    else prompt.confirm(context, uris)
                    result.complete(response)
                }
                return result
            }

            override fun onNewSession(uri: String): GeckoResult<GeckoSession> =
                GeckoResult.fromValue(newSession(uri))
        })
    }

    fun load(input: String) {
        val target = prefs.normalize(input)
        error = null
        if (target == "about:blank") {
            url = "about:blank"
            title = "新标签页"
            loading = false
            progress = 0
            hasPage = false
        } else {
            // 先把地址栏和首页遮罩切走，再交给 Gecko 发起请求。
            // 否则搜索页在收到 onLocation 回调前，首页会一直盖在 GeckoView 上面。
            url = target
            title = "正在加载…"
            loading = true
            progress = 3
            hasPage = true
        }
        session.loadUri(target)
        onChanged()
    }

    fun hasRequestedPage(): Boolean = url.isNotBlank() && url != "about:blank"

    fun reload() { error = null; progress = 3; loading = true; session.reload(); onChanged() }
    fun stop() { session.stop(); loading = false; onChanged() }
    fun back() { session.goBack(); onChanged() }
    fun forward() { session.goForward(); onChanged() }
    fun exitFullscreen() {
        fullscreen = false
        runCatching { session.exitFullScreen() }
        onFullscreenChanged(false)
        onChanged()
    }
    fun toggleBookmark(): Boolean {
        val added = prefs.toggleBookmark(url, title)
        bookmarked = added
        onChanged()
        return added
    }
    fun clearContextMenu() { contextLink = null; contextText = null; onChanged() }
    fun setDesktop(enabled: Boolean) {
        session.settings.userAgentMode = if (enabled) GeckoSessionSettings.USER_AGENT_MODE_DESKTOP else GeckoSessionSettings.USER_AGENT_MODE_MOBILE
        session.settings.viewportMode = if (enabled) GeckoSessionSettings.VIEWPORT_MODE_DESKTOP else GeckoSessionSettings.VIEWPORT_MODE_MOBILE
        session.reload()
        onChanged()
    }
    fun setTrackingProtection(enabled: Boolean) {
        session.settings.useTrackingProtection = enabled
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
            request.setDescription("满天星浏览器下载")
            request.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            } else {
                request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, name)
            }
            response.headers?.forEach { (k, v) -> runCatching { request.addRequestHeader(k, v) } }
            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val id = dm.enqueue(request)
            prefs.addDownload(id, name, response.uri)
            Toast.makeText(context, "已加入下载：$name", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(context, "下载失败：${it.message}", Toast.LENGTH_LONG).show()
        }
    }
}

class BrowserController(
    private val activity: Activity,
    private val pickFiles: FilePickRequest,
    private val requestPermissions: PermissionRequest,
) {
    val prefs = Prefs(activity)
    val tabs = mutableStateListOf<BrowserTab>()
    var activeId by mutableStateOf<Long?>(null)
        private set
    var revision by mutableIntStateOf(0)
        private set
    var onFullscreenChange: ((Boolean) -> Unit)? = null
    private var nextId = 1L

    val active: BrowserTab? get() = tabs.firstOrNull { it.id == activeId }

    init { newTab(null) }

    fun newTab(url: String? = null): BrowserTab {
        val id = nextId++
        val tab = BrowserTab(
            id = id,
            context = activity,
            prefs = prefs,
            session = GeckoSession(),
            onChanged = ::notifyChanged,
            requestPermissions = requestPermissions,
            pickFiles = pickFiles,
            newSession = { uri -> newTab(uri).session },
            onVisited = { pageUrl, title -> prefs.addHistory(pageUrl, title) },
            onFullscreenChanged = { enabled -> onFullscreenChange?.invoke(enabled) },
        )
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
        Engine.get(activity, prefs).settings.setJavaScriptEnabled(enabled)
        notifyChanged()
    }

    fun setDarkPages(enabled: Boolean) {
        prefs.darkPages = enabled
        Engine.get(activity, prefs).settings.setPreferredColorScheme(
            if (enabled) GeckoRuntimeSettings.COLOR_SCHEME_DARK else GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
        )
        notifyChanged()
    }

    fun setTrackingProtection(enabled: Boolean) {
        prefs.trackingProtection = enabled
        tabs.forEach { it.setTrackingProtection(enabled) }
        notifyChanged()
    }

    fun toggleBookmark(tab: BrowserTab?): Boolean {
        if (tab == null || tab.url.isBlank() || tab.url == "about:blank") return false
        return tab.toggleBookmark()
    }

    fun clearHistory() {
        prefs.clearHistory()
        notifyChanged()
    }

    fun removeBookmark(entry: PageEntry) {
        prefs.toggleBookmark(entry.url, entry.title)
        notifyChanged()
    }

    fun openDownload(entry: DownloadEntry) {
        runCatching {
            val dm = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val cursor = dm.query(DownloadManager.Query().setFilterById(entry.id))
            cursor.use {
                if (!it.moveToFirst()) {
                    Toast.makeText(activity, "下载记录不存在", Toast.LENGTH_SHORT).show()
                    return
                }
                val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                if (status != DownloadManager.STATUS_SUCCESSFUL) {
                    Toast.makeText(activity, "文件还没有下载完成", Toast.LENGTH_SHORT).show()
                    return
                }
                val uri = dm.getUriForDownloadedFile(entry.id)
                if (uri == null) {
                    Toast.makeText(activity, "无法打开文件", Toast.LENGTH_SHORT).show()
                    return
                }
                val mime = if (entry.name.endsWith(".apk", ignoreCase = true)) {
                    "application/vnd.android.package-archive"
                } else {
                    it.getString(it.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE)).orEmpty().ifBlank { "*/*" }
                }
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                activity.startActivity(intent)
            }
        }.onFailure { Toast.makeText(activity, "无法打开：${it.message}", Toast.LENGTH_LONG).show() }
    }

    fun removeDownload(entry: DownloadEntry) {
        runCatching {
            val dm = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.remove(entry.id)
        }
        prefs.removeDownload(entry.id)
        notifyChanged()
    }

    private fun notifyChanged() { revision++ }
}
