package com.luogen.gypsophila.browser

import android.Manifest
import android.app.Activity
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.MediaStore
import android.webkit.URLUtil
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoViewPrintDocumentAdapter
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebNotification
import org.mozilla.geckoview.WebNotificationDelegate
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
        builder.globalPrivacyControlEnabled(prefs.globalPrivacy)
        builder.doubleTapZoomingEnabled(prefs.doubleTapZoom)
        builder.automaticFontSizeAdjustment(prefs.autoFontSize)
        builder.allowInsecureConnections(
            if (prefs.httpsOnly) GeckoRuntimeSettings.HTTPS_ONLY
            else GeckoRuntimeSettings.ALLOW_ALL
        )
        val blocking = ContentBlocking.Settings.Builder()
            .cookieBehavior(
                if (prefs.cookiesAllowed) ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
                else ContentBlocking.CookieBehavior.ACCEPT_NONE
            )
            .cookieBehaviorPrivateMode(ContentBlocking.CookieBehavior.ACCEPT_NON_TRACKERS)
            .safeBrowsing(
                if (prefs.safeBrowsing) ContentBlocking.SafeBrowsing.DEFAULT
                else ContentBlocking.SafeBrowsing.NONE
            )
            .build()
        builder.contentBlocking(blocking)
        val r = runCatching { GeckoRuntime.create(app, builder.build()) }
            .getOrElse { GeckoRuntime.getDefault(app) }
        runCatching { r.settings.setFingerprintingProtection(prefs.fingerprintProtection) }
        runCatching { r.settings.setDohAutoselectEnabled(prefs.dohAutoselect) }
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
    val isPrivate: Boolean,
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
    fun setActive(active: Boolean) {
        runCatching { if (session.isOpen) session.setActive(active) }
    }

    fun setFocused(focused: Boolean) {
        runCatching { if (session.isOpen) session.setFocused(focused) }
    }

    fun printDocument(onDone: (Boolean) -> Unit) {
        session.saveAsPdf().accept({ input ->
            if (input == null) {
                onDone(false)
            } else {
                runCatching {
                    (context as? android.app.Activity)?.runOnUiThread {
                        val manager = context.getSystemService(Context.PRINT_SERVICE) as PrintManager
                        manager.print(
                            "满天星网页",
                            GeckoViewPrintDocumentAdapter(input, context),
                            PrintAttributes.Builder().build()
                        )
                        onDone(true)
                    } ?: onDone(false)
                }.onFailure { onDone(false) }
            }
        }, { onDone(false) })
    }

    fun close() {
        runCatching { session.setActive(false) }
        runCatching { session.close() }
    }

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
            Toast.makeText(context, "下载失败：${it?.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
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
    var hostView: GeckoView? = null
        private set
    private var nextId = 1L
    private var hostVisible = false
    private var hostFocused = false

    val active: BrowserTab? get() = tabs.firstOrNull { it.id == activeId }

    init {
        newTab(null)
        Engine.get(activity, prefs).webNotificationDelegate = object : WebNotificationDelegate {
            override fun onShowNotification(notification: WebNotification) {
                activity.runOnUiThread { WebNotifications.show(activity, notification) }
            }

            override fun onCloseNotification(notification: WebNotification) {
                activity.runOnUiThread { WebNotifications.close(activity, notification) }
            }
        }
    }

    fun newTab(url: String? = null, privateMode: Boolean = false): BrowserTab {
        active?.setActive(false)
        active?.setFocused(false)
        val id = nextId++
        val session = GeckoSession(
            GeckoSessionSettings.Builder().usePrivateMode(privateMode).build()
        )
        val tab = BrowserTab(
            id = id,
            isPrivate = privateMode,
            context = activity,
            prefs = prefs,
            session = session,
            onChanged = ::notifyChanged,
            requestPermissions = requestPermissions,
            pickFiles = pickFiles,
            newSession = { uri -> newTab(uri, privateMode).session },
            onVisited = { pageUrl, title -> prefs.addHistory(pageUrl, title) },
            onFullscreenChanged = { enabled -> onFullscreenChange?.invoke(enabled) },
        )
        tabs.add(tab)
        activeId = id
        if (hostVisible) {
            tab.setActive(true)
            tab.setFocused(hostFocused)
        }
        if (!url.isNullOrBlank()) tab.load(url)
        return tab
    }

    fun select(tab: BrowserTab) {
        if (tab.id == activeId) return
        active?.setActive(false)
        active?.setFocused(false)
        activeId = tab.id
        if (hostVisible) {
            tab.setActive(true)
            tab.setFocused(hostFocused)
        }
        hostView?.invalidate()
        notifyChanged()
    }

    fun close(tab: BrowserTab) {
        tab.close()
        tabs.remove(tab)
        if (tabs.isEmpty()) newTab(null)
        if (activeId == tab.id) {
            activeId = tabs.lastOrNull()?.id
            if (hostVisible) {
                active?.setActive(true)
                active?.setFocused(hostFocused)
            }
        }
        notifyChanged()
    }

    fun attachHostView(view: GeckoView) {
        hostView = view
        if (hostVisible) {
            active?.setActive(true)
            active?.setFocused(hostFocused)
            view.requestFocus()
            view.invalidate()
        }
    }

    fun onHostStart() {
        hostVisible = true
        tabs.forEach { it.setActive(it.id == activeId) }
        hostView?.invalidate()
    }

    fun onHostResume() {
        hostFocused = true
        active?.setActive(true)
        active?.setFocused(true)
        // TextureView 的 Surface 在后台可能被系统回收；回到前台主动申请新 Surface，
        // 否则会出现“页面还在但不能滑动、重新搜索空白”的假死。
        hostView?.requestNewSurface()
        hostView?.requestFocus()
        hostView?.invalidate()
    }

    fun onHostPause() {
        hostFocused = false
        active?.setFocused(false)
    }

    fun onHostStop() {
        hostVisible = false
        tabs.forEach {
            it.setActive(false)
            it.setFocused(false)
        }
    }

    fun setHttpsOnly(enabled: Boolean) {
        prefs.httpsOnly = enabled
        Engine.get(activity, prefs).settings.setAllowInsecureConnections(
            if (enabled) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL
        )
        active?.reload()
        notifyChanged()
    }

    fun setCookiesAllowed(enabled: Boolean) {
        prefs.cookiesAllowed = enabled
        Engine.get(activity, prefs).settings.contentBlocking.setCookieBehavior(
            if (enabled) ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS
            else ContentBlocking.CookieBehavior.ACCEPT_NONE
        )
        active?.reload()
        notifyChanged()
    }

    fun setSafeBrowsing(enabled: Boolean) {
        prefs.safeBrowsing = enabled
        Engine.get(activity, prefs).settings.contentBlocking.setSafeBrowsing(
            if (enabled) ContentBlocking.SafeBrowsing.DEFAULT else ContentBlocking.SafeBrowsing.NONE
        )
        notifyChanged()
    }

    fun setGlobalPrivacy(enabled: Boolean) {
        prefs.globalPrivacy = enabled
        Engine.get(activity, prefs).settings.setGlobalPrivacyControl(enabled)
        notifyChanged()
    }

    fun setDoubleTapZoom(enabled: Boolean) {
        prefs.doubleTapZoom = enabled
        Engine.get(activity, prefs).settings.setDoubleTapZoomingEnabled(enabled)
        notifyChanged()
    }

    fun setFingerprintProtection(enabled: Boolean) {
        prefs.fingerprintProtection = enabled
        Engine.get(activity, prefs).settings.setFingerprintingProtection(enabled)
        notifyChanged()
    }

    fun setDohAutoselect(enabled: Boolean) {
        prefs.dohAutoselect = enabled
        Engine.get(activity, prefs).settings.setDohAutoselectEnabled(enabled)
        notifyChanged()
    }

    fun setAutoFontSize(enabled: Boolean) {
        prefs.autoFontSize = enabled
        Engine.get(activity, prefs).settings.setAutomaticFontSizeAdjustment(enabled)
        notifyChanged()
    }

    fun clearBrowsingData() {
        val flags = StorageController.ClearFlags.COOKIES or
            StorageController.ClearFlags.NETWORK_CACHE or
            StorageController.ClearFlags.IMAGE_CACHE or
            StorageController.ClearFlags.DOM_STORAGES
        Engine.get(activity, prefs).storageController.clearData(flags).accept({
            activity.runOnUiThread {
                Toast.makeText(activity, "已清除缓存、Cookie 与网站存储", Toast.LENGTH_SHORT).show()
            }
        }, {
            activity.runOnUiThread {
                Toast.makeText(activity, "清除失败：${it?.message ?: "未知错误"}", Toast.LENGTH_LONG).show()
            }
        })
    }

    fun copyActiveUrl() {
        val url = active?.url?.takeIf { it.isNotBlank() && it != "about:blank" }
        if (url == null) {
            Toast.makeText(activity, "当前还没有可复制的链接", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("网页链接", url))
        Toast.makeText(activity, "链接已复制", Toast.LENGTH_SHORT).show()
    }

    fun printPage(tab: BrowserTab?) {
        if (tab == null || !tab.hasRequestedPage()) return
        tab.printDocument { ok ->
            activity.runOnUiThread {
                Toast.makeText(activity, if (ok) "已打开打印/另存 PDF" else "PDF 生成失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun captureFullPage() {
        val view = hostView
        if (view == null) {
            Toast.makeText(activity, "页面视图还没准备好", Toast.LENGTH_SHORT).show()
            return
        }
        view.captureFullPage().accept({ bitmap ->
            if (bitmap == null) {
                activity.runOnUiThread { Toast.makeText(activity, "截图失败", Toast.LENGTH_SHORT).show() }
            } else {
                val saved = runCatching { saveBitmap(bitmap) }.getOrNull()
                activity.runOnUiThread {
                    Toast.makeText(
                        activity,
                        if (saved != null) "整页截图已保存：$saved" else "截图保存失败",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }, {
            activity.runOnUiThread { Toast.makeText(activity, "截图失败：${it?.message ?: "未知错误"}", Toast.LENGTH_LONG).show() }
        })
    }

    private fun saveBitmap(bitmap: Bitmap): String {
        val name = "gypsophila-${System.currentTimeMillis()}.png"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Gypsophila")
            }
            val uri = activity.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return ""
            activity.contentResolver.openOutputStream(uri)?.use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            return "相册/Gypsophila/$name"
        }
        val dir = File(activity.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "Gypsophila").apply { mkdirs() }
        val file = File(dir, name)
        file.outputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        return file.absolutePath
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
        }.onFailure { Toast.makeText(activity, "无法打开：${it?.message ?: "未知错误"}", Toast.LENGTH_LONG).show() }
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
