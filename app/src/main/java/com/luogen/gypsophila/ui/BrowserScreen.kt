package com.luogen.gypsophila.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.luogen.gypsophila.browser.BrowserController
import com.luogen.gypsophila.browser.BrowserTab
import com.luogen.gypsophila.browser.DownloadEntry
import com.luogen.gypsophila.browser.PageEntry
import com.luogen.gypsophila.browser.SearchEngine
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Panel { None, Address, Menu, Tabs, Settings, Bookmarks, History, Downloads }

private fun hostOf(url: String): String {
    if (url.isBlank()) return ""
    return runCatching {
        val u = Uri.parse(url)
        val h = u.host ?: url
        if (h.startsWith("www.")) h.removePrefix("www.") else h
    }.getOrDefault(url)
}

private fun pathOf(url: String): String {
    if (url.isBlank()) return ""
    return runCatching {
        val u = Uri.parse(url)
        val path = u.path ?: ""
        if (path == "/") "" else path
    }.getOrDefault("")
}

private fun timeText(time: Long): String =
    if (time <= 0) "" else SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(time))

private fun copyText(context: Context, label: String, text: String) {
    runCatching {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun BrowserScreen(controller: BrowserController, onExit: () -> Unit) {
    val active = controller.active
    var panel by remember { mutableStateOf(Panel.None) }
    var findOpen by remember { mutableStateOf(false) }
    var findText by remember { mutableStateOf("") }
    val context = LocalContext.current

    LaunchedEffect(active?.id) { findOpen = false; panel = Panel.None }
    LaunchedEffect(controller.revision) { }

    BackHandler(enabled = active?.fullscreen == true || panel != Panel.None || findOpen || active?.canBack == true) {
        when {
            active?.fullscreen == true -> active.exitFullscreen()
            panel != Panel.None -> { active?.clearContextMenu(); panel = Panel.None }
            findOpen -> { active?.session?.finder?.clear(); findOpen = false; findText = "" }
            active?.canBack == true -> active.back()
            else -> onExit()
        }
    }

    Box(Modifier.fillMaxSize().background(Ink.Night)) {
        Column(Modifier.fillMaxSize().then(if (active?.fullscreen == true) Modifier else Modifier.statusBarsPadding())) {
            if (active?.fullscreen != true) {
                TopBar(
                    tab = active,
                    onBack = { active?.back() },
                    onReload = { if (active?.loading == true) active.stop() else active?.reload() },
                    onAddress = { panel = Panel.Address },
                    onBookmark = {
                        controller.toggleBookmark(active)
                        Toast.makeText(context, if (active?.bookmarked == true) "已收藏" else "已取消收藏", Toast.LENGTH_SHORT).show()
                    },
                    onMenu = { panel = Panel.Menu },
                )
                ProgressLine(active?.progress ?: 0, active?.loading == true)
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (active != null) {
                    GeckoHost(active, controller)
                    if (!active.hasRequestedPage()) {
                        HomePage(
                            engine = controller.prefs.engine,
                            onGo = { active.load(it) },
                        )
                    }
                    if (active.error != null) {
                        ErrorCard(active.error!!, onRetry = { active.reload() })
                    }
                    if (findOpen) {
                        FindBar(
                            value = findText,
                            onValue = {
                                findText = it
                                active.session.finder.find(it, GeckoSession.FINDER_FIND_FORWARD)
                            },
                            onNext = { active.session.finder.find(findText, GeckoSession.FINDER_FIND_FORWARD) },
                            onPrev = { active.session.finder.find(findText, GeckoSession.FINDER_FIND_BACKWARDS) },
                            onClose = { active.session.finder.clear(); findText = ""; findOpen = false },
                        )
                    }
                    if (active.fullscreen) {
                        Row(
                            Modifier.fillMaxWidth().padding(14.dp).align(Alignment.TopEnd),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Text(
                                "退出全屏",
                                color = Ink.Paper,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clip(RoundedCornerShape(14.dp))
                                    .background(Ink.Night.copy(alpha = .72f)).clickable { active.exitFullscreen() }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("没有可用标签页", color = Ink.Muted)
                    }
                }
            }
            if (active?.fullscreen != true) {
                BottomBar(
                    tab = active,
                    count = controller.tabs.size,
                    onBack = { active?.back() },
                    onForward = { active?.forward() },
                    onHome = { active?.load("about:blank") },
                    onTabs = { panel = Panel.Tabs },
                    onMenu = { panel = Panel.Menu },
                )
            }
        }

        if (panel != Panel.None) {
            Scrim(onDismiss = { panel = Panel.None })
            when (panel) {
                Panel.Address -> AddressPanel(
                    initial = active?.url?.takeIf { it != "about:blank" } ?: "",
                    engine = controller.prefs.engine,
                    onEngine = { controller.prefs.engine = it; panel = Panel.Address },
                    onGo = { input -> active?.load(input); panel = Panel.None },
                    onClose = { panel = Panel.None },
                )
                Panel.Menu -> MenuPanel(
                    controller = controller,
                    tab = active,
                    onClose = { panel = Panel.None },
                    onTabs = { panel = Panel.Tabs },
                    onSettings = { panel = Panel.Settings },
                    onFind = { panel = Panel.None; findOpen = true },
                    onBookmarks = { panel = Panel.Bookmarks },
                    onHistory = { panel = Panel.History },
                    onDownloads = { panel = Panel.Downloads },
                    onShare = {
                        val u = active?.url.orEmpty()
                        if (u.isNotBlank() && u != "about:blank") {
                            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"; putExtra(Intent.EXTRA_TEXT, u)
                            }, "分享链接"))
                        }
                    },
                    onExternal = {
                        val u = active?.url.orEmpty()
                        if (u.isNotBlank() && u != "about:blank") context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
                    },
                )
                Panel.Tabs -> TabsPanel(
                    controller = controller,
                    onClose = { panel = Panel.None },
                )
                Panel.Settings -> SettingsPanel(
                    controller = controller,
                    onClose = { panel = Panel.None },
                )
                Panel.Bookmarks -> BookmarksPanel(
                    controller = controller,
                    onClose = { panel = Panel.None },
                )
                Panel.History -> HistoryPanel(
                    controller = controller,
                    onClose = { panel = Panel.None },
                )
                Panel.Downloads -> DownloadsPanel(
                    controller = controller,
                    onClose = { panel = Panel.None },
                )
                Panel.None -> Unit
            }
        }

        val link = active?.contextLink
        val text = active?.contextText
        if (link != null || text != null) {
            ContextMenuDialog(
                link = link,
                text = text,
                onOpenLink = { controller.newTab(it); active?.clearContextMenu() },
                onCopyLink = { copyText(context, "链接", it); active?.clearContextMenu() },
                onCopyText = { copyText(context, "文字", it); active?.clearContextMenu() },
                onDismiss = { active?.clearContextMenu() },
            )
        }
    }
}

@Composable
private fun TopBar(
    tab: BrowserTab?,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onAddress: () -> Unit,
    onBookmark: () -> Unit,
    onMenu: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Glyph("‹", enabled = tab?.canBack == true, onClick = onBack)
        AddressPill(
            text = if (tab?.url?.isBlank() == true || tab?.url == "about:blank") "搜索或输入网址" else hostOf(tab?.url.orEmpty()),
            sub = pathOf(tab?.url.orEmpty()),
            secure = tab?.url?.startsWith("https://") == true,
            modifier = Modifier.weight(1f),
            onClick = onAddress,
        )
        Glyph(if (tab?.bookmarked == true) "★" else "☆", enabled = tab?.url?.startsWith("http") == true, onClick = onBookmark)
        Glyph(if (tab?.loading == true) "×" else "↻", onClick = onReload)
        Glyph("⋮", onClick = onMenu)
    }
}

@Composable
private fun AddressPill(text: String, sub: String, secure: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(38.dp).clip(RoundedCornerShape(19.dp)).background(Ink.Panel)
            .border(1.dp, Ink.Line, RoundedCornerShape(19.dp)).clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(if (secure) Ink.Mint else Ink.Muted))
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(text, color = Ink.Paper, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, color = Ink.Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text(if (secure) "SAFE" else "OPEN", color = if (secure) Ink.Mint else Ink.Muted, fontSize = 9.sp, letterSpacing = 1.sp)
    }
}

@Composable
private fun ProgressLine(progress: Int, loading: Boolean) {
    Box(Modifier.fillMaxWidth().height(2.dp).background(Ink.Deep)) {
        if (loading || progress in 1..99) {
            Box(Modifier.fillMaxWidth(progress.coerceIn(3, 100) / 100f).height(2.dp).background(Ink.Mint))
        }
    }
}

@Composable
private fun GeckoHost(tab: BrowserTab, controller: BrowserController) {
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            GeckoView(ctx).apply {
                setViewBackend(GeckoView.BACKEND_TEXTURE_VIEW)
                setSession(tab.session)
                controller.attachHostView(this)
            }
        },
        update = { view ->
            if (view.session !== tab.session) view.setSession(tab.session)
            if (controller.hostView !== view) controller.attachHostView(view)
        },
    )
}

@Composable
private fun HomePage(engine: SearchEngine, onGo: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF071014), Color(0xFF0A2023), Color(0xFF071014))))) {
        Canvas(Modifier.fillMaxSize()) {
            val seed = 17
            repeat(48) { i ->
                val x = ((i * 73 + seed * 31) % 1000) / 1000f * size.width
                val y = ((i * 137 + seed * 47) % 1000) / 1000f * size.height
                val r = if (i % 7 == 0) 2.1f else 1.2f
                drawCircle(if (i % 5 == 0) Ink.Amber.copy(alpha = .55f) else Ink.Mint.copy(alpha = .35f), r, Offset(x, y))
            }
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GypsophilaMark()
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("满天星", color = Ink.Paper, fontSize = 38.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                    Text("MANTIANXING  /  GYPSOPHILA  /  ARM64", color = Ink.Mint, fontSize = 10.sp, letterSpacing = 1.sp)
                }
            }
            Spacer(Modifier.height(26.dp))
            Row(
                Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(26.dp))
                    .background(Ink.Panel.copy(alpha = .9f)).border(1.dp, Ink.Line, RoundedCornerShape(26.dp))
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("⌕", color = Ink.Mint, fontSize = 22.sp)
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Ink.Paper, fontSize = 16.sp),
                    cursorBrush = SolidColor(Ink.Mint),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (query.isNotBlank()) { onGo(query); keyboard?.hide() } }),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("搜索或输入网址", color = Ink.Muted, fontSize = 16.sp)
                        inner()
                    },
                )
                Text("${engine.label} ›", color = Ink.Amber, fontSize = 12.sp)
            }
            Spacer(Modifier.height(22.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile("百度", "百度", Modifier.weight(1f)) { onGo("https://www.baidu.com") }
                QuickTile("哔哩哔哩", "B站", Modifier.weight(1f)) { onGo("https://www.bilibili.com") }
                QuickTile("知乎", "问答", Modifier.weight(1f)) { onGo("https://www.zhihu.com") }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                QuickTile("GitHub", "代码", Modifier.weight(1f)) { onGo("https://github.com/luogen-vip") }
                QuickTile("少数派", "效率", Modifier.weight(1f)) { onGo("https://sspai.com") }
                QuickTile("V2EX", "社区", Modifier.weight(1f)) { onGo("https://www.v2ex.com") }
            }
            Spacer(Modifier.weight(1f))
            Text("满天星内核 · arm64 · 8 个内容进程", color = Ink.Muted.copy(alpha = .8f), fontSize = 11.sp)
            Spacer(Modifier.height(18.dp))
        }
    }
}

@Composable
private fun GypsophilaMark() {
    Canvas(Modifier.size(58.dp)) {
        val c = Offset(size.width / 2, size.height / 2)
        val petals = listOf(
            Offset(c.x, c.y - 13.dp.toPx()),
            Offset(c.x + 12.dp.toPx(), c.y - 4.dp.toPx()),
            Offset(c.x + 7.dp.toPx(), c.y + 10.dp.toPx()),
            Offset(c.x - 7.dp.toPx(), c.y + 10.dp.toPx()),
            Offset(c.x - 12.dp.toPx(), c.y - 4.dp.toPx()),
        )
        petals.forEachIndexed { i, p ->
            drawCircle(if (i % 2 == 0) Ink.Mint else Color(0xFF9AF5DE), 8.dp.toPx(), p)
        }
        drawCircle(Ink.Amber, 6.dp.toPx(), c)
        drawCircle(Ink.Amber.copy(alpha = .8f), 2.dp.toPx(), Offset(7.dp.toPx(), 8.dp.toPx()))
        drawCircle(Ink.Mint.copy(alpha = .8f), 1.6.dp.toPx(), Offset(size.width - 7.dp.toPx(), size.height - 8.dp.toPx()))
    }
}

@Composable
private fun QuickTile(title: String, sub: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.height(62.dp).clip(RoundedCornerShape(14.dp)).background(Ink.Panel.copy(alpha = .72f))
            .border(1.dp, Ink.Line.copy(alpha = .7f), RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = Ink.Paper, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, color = Ink.Muted, fontSize = 10.sp)
    }
}

@Composable
private fun BottomBar(
    tab: BrowserTab?,
    count: Int,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onHome: () -> Unit,
    onTabs: () -> Unit,
    onMenu: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(Ink.Deep).navigationBarsPadding().height(54.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        Glyph("‹", enabled = tab?.canBack == true, onClick = onBack)
        Glyph("›", enabled = tab?.canForward == true, onClick = onForward)
        Glyph("⌂", onClick = onHome)
        Glyph("▣ $count", onClick = onTabs)
        Glyph("⋮", onClick = onMenu)
    }
}

@Composable
private fun Glyph(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(42.dp).clip(CircleShape).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (enabled) Ink.Paper else Ink.Muted.copy(alpha = .35f), fontSize = 20.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Ink.Night.copy(alpha = .86f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(20.dp)).background(Ink.Panel)
                .border(1.dp, Ink.Line, RoundedCornerShape(20.dp)).padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("连接中断", color = Ink.Amber, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(message, color = Ink.Muted, fontSize = 13.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))
            Text("重试", color = Ink.Mint, fontSize = 15.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = onRetry).padding(horizontal = 18.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun FindBar(value: String, onValue: (String) -> Unit, onNext: () -> Unit, onPrev: () -> Unit, onClose: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(10.dp).clip(RoundedCornerShape(16.dp)).background(Ink.Deep.copy(alpha = .96f))
            .border(1.dp, Ink.Line, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BasicTextField(
            value = value, onValueChange = onValue, singleLine = true,
            textStyle = TextStyle(color = Ink.Paper, fontSize = 14.sp), cursorBrush = SolidColor(Ink.Mint),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.weight(1f),
            decorationBox = { inner -> if (value.isEmpty()) Text("页内查找", color = Ink.Muted, fontSize = 14.sp); inner() },
        )
        Text("↑", color = Ink.Muted, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 8.dp).clickable(onClick = onPrev))
        Text("↓", color = Ink.Muted, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 8.dp).clickable(onClick = onNext))
        Text("×", color = Ink.Muted, fontSize = 18.sp, modifier = Modifier.padding(horizontal = 6.dp).clickable(onClick = onClose))
    }
}

@Composable
private fun Scrim(onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)).clickable(onClick = onDismiss))
}

@Composable
private fun PanelFrame(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 520.dp).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Ink.Deep).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 18.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            Box(Modifier.fillMaxWidth().height(3.dp).widthIn(max = 46.dp).background(Ink.Line).align(Alignment.CenterHorizontally))
            Spacer(Modifier.height(16.dp))
            content()
        }
    }
}

@Composable
private fun AddressPanel(
    initial: String,
    engine: SearchEngine,
    onEngine: (SearchEngine) -> Unit,
    onGo: (String) -> Unit,
    onClose: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().padding(top = 64.dp, start = 14.dp, end = 14.dp), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.fillMaxWidth().widthIn(max = 560.dp).clip(RoundedCornerShape(22.dp)).background(Ink.Deep)
                    .border(1.dp, Ink.Line, RoundedCornerShape(22.dp)).padding(16.dp),
            ) {
                Row(Modifier.fillMaxWidth().height(46.dp).clip(RoundedCornerShape(23.dp))
                    .background(Ink.Panel).border(1.dp, Ink.Line, RoundedCornerShape(23.dp)).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("⌕", color = Ink.Mint, fontSize = 19.sp)
                    Spacer(Modifier.width(8.dp))
                    BasicTextField(
                        value = text, onValueChange = { text = it }, singleLine = true,
                        textStyle = TextStyle(color = Ink.Paper, fontSize = 15.sp), cursorBrush = SolidColor(Ink.Mint),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                        keyboardActions = KeyboardActions(onGo = { if (text.isNotBlank()) { onGo(text); keyboard?.hide() } }),
                        modifier = Modifier.weight(1f).focusRequester(focus),
                    )
                    if (text.isNotEmpty()) Text("×", color = Ink.Muted, fontSize = 16.sp, modifier = Modifier.clickable { text = "" })
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchEngine.values().forEach { e ->
                        Text(e.label, color = if (e == engine) Ink.Night else Ink.Muted, fontSize = 12.sp,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp))
                                .background(if (e == engine) Ink.Mint else Ink.Panel)
                                .clickable { onEngine(e) }.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    Text("取消", color = Ink.Muted, fontSize = 14.sp, modifier = Modifier.clickable(onClick = onClose).padding(10.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("前往", color = Ink.Mint, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable(onClick = {
                            if (text.isNotBlank()) { onGo(text); keyboard?.hide() }
                        }).padding(horizontal = 14.dp, vertical = 9.dp))
                }
            }
        }
    }
}

@Composable
private fun MenuPanel(
    controller: BrowserController,
    tab: BrowserTab?,
    onClose: () -> Unit,
    onTabs: () -> Unit,
    onSettings: () -> Unit,
    onFind: () -> Unit,
    onBookmarks: () -> Unit,
    onHistory: () -> Unit,
    onDownloads: () -> Unit,
    onShare: () -> Unit,
    onExternal: () -> Unit,
) {
    PanelFrame(onClose) {
        Text("操作", color = Ink.Paper, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        MenuRow("新标签页", "＋") { controller.newTab(null); onClose() }
        MenuRow("新建隐私标签", "◐") { controller.newTab(null, true); onClose() }
        MenuRow("标签页", "${controller.tabs.size}") { onTabs() }
        MenuRow(if (tab?.bookmarked == true) "取消收藏" else "收藏此页", if (tab?.bookmarked == true) "★" else "☆") {
            controller.toggleBookmark(tab)
            onClose()
        }
        MenuRow("书签", "${controller.prefs.bookmarks.size}") { onBookmarks() }
        MenuRow("历史记录", "${controller.prefs.history.size}") { onHistory() }
        MenuRow("下载管理", "${controller.prefs.downloads.size}") { onDownloads() }
        MenuRow("刷新页面", "↻") { tab?.reload(); onClose() }
        MenuRow("页内查找", "⌕") { onFind() }
        MenuRow("复制当前链接", "⧉") { controller.copyActiveUrl(); onClose() }
        MenuRow("打印 / 另存 PDF", "▣") { controller.printPage(tab); onClose() }
        MenuRow("整页截图", "▧") { controller.captureFullPage(); onClose() }
        MenuRow("分享链接", "↗") { onShare(); onClose() }
        MenuRow("系统浏览器打开", "↗") { onExternal(); onClose() }
        MenuRow(if (controller.prefs.desktopMode) "切换回手机模式" else "切换电脑模式", "▤") {
            val next = !controller.prefs.desktopMode
            controller.prefs.desktopMode = next
            tab?.setDesktop(next)
            onClose()
        }
        MenuRow("设置", "◎") { onSettings() }
    }
}

@Composable
private fun MenuRow(label: String, hint: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Ink.Paper, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(hint, color = Ink.Muted, fontSize = 13.sp)
    }
}

@Composable
private fun TabsPanel(controller: BrowserController, onClose: () -> Unit) {
    PanelFrame(onClose) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("标签页", color = Ink.Paper, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("＋", color = Ink.Mint, fontSize = 22.sp, modifier = Modifier.clickable { controller.newTab(null); onClose() }.padding(8.dp))
        }
        Spacer(Modifier.height(8.dp))
        controller.tabs.forEach { tab ->
            val current = controller.active?.id == tab.id
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(if (current) Ink.Panel else Color.Transparent)
                    .border(if (current) 1.dp else 0.dp, if (current) Ink.MintDim else Color.Transparent, RoundedCornerShape(14.dp))
                    .clickable { controller.select(tab); onClose() }.padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(if (current) Ink.Mint else Ink.Muted))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        (if (tab.isPrivate) "隐私 · " else "") + tab.title.ifBlank { "新标签页" },
                        color = Ink.Paper, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(hostOf(tab.url).ifBlank { "空白页" }, color = Ink.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text("×", color = Ink.Muted, fontSize = 18.sp, modifier = Modifier.clickable { controller.close(tab) }.padding(8.dp))
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun PageRow(entry: PageEntry, trailing: @Composable () -> Unit = {}, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(entry.title.ifBlank { entry.url }, color = Ink.Paper, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(hostOf(entry.url), color = Ink.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(timeText(entry.time), color = Ink.Muted, fontSize = 10.sp)
            trailing()
        }
    }
}

@Composable
private fun BookmarksPanel(controller: BrowserController, onClose: () -> Unit) {
    PanelFrame(onClose) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("书签", color = Ink.Paper, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${controller.prefs.bookmarks.size}", color = Ink.Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        if (controller.prefs.bookmarks.isEmpty()) {
            Text("还没有收藏页面\n在页面地址栏右侧点 ☆ 即可收藏", color = Ink.Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 24.dp))
        }
        controller.prefs.bookmarks.forEach { entry ->
            PageRow(entry, trailing = {
                Text("移除", color = Ink.Muted, fontSize = 11.sp, modifier = Modifier.clickable {
                    controller.removeBookmark(entry)
                }.padding(vertical = 4.dp))
            }) {
                controller.active?.load(entry.url) ?: controller.newTab(entry.url)
                onClose()
            }
        }
    }
}

@Composable
private fun HistoryPanel(controller: BrowserController, onClose: () -> Unit) {
    PanelFrame(onClose) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("历史记录", color = Ink.Paper, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("清空", color = Ink.Muted, fontSize = 12.sp, modifier = Modifier.clickable {
                controller.clearHistory()
            }.padding(8.dp))
        }
        Spacer(Modifier.height(8.dp))
        if (controller.prefs.history.isEmpty()) {
            Text("还没有浏览记录", color = Ink.Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 24.dp))
        }
        controller.prefs.history.forEach { entry ->
            PageRow(entry) {
                controller.active?.load(entry.url) ?: controller.newTab(entry.url)
                onClose()
            }
        }
    }
}

@Composable
private fun DownloadsPanel(controller: BrowserController, onClose: () -> Unit) {
    PanelFrame(onClose) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("下载管理", color = Ink.Paper, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text("${controller.prefs.downloads.size}", color = Ink.Muted, fontSize = 12.sp)
        }
        Spacer(Modifier.height(8.dp))
        if (controller.prefs.downloads.isEmpty()) {
            Text("还没有下载记录\n网页触发下载后，会在这里出现", color = Ink.Muted, fontSize = 13.sp, modifier = Modifier.padding(vertical = 24.dp))
        }
        controller.prefs.downloads.forEach { entry ->
            DownloadRow(entry, controller)
        }
    }
}

@Composable
private fun DownloadRow(entry: DownloadEntry, controller: BrowserController) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(entry.name, color = Ink.Paper, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(hostOf(entry.url), color = Ink.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(timeText(entry.time), color = Ink.Muted, fontSize = 10.sp)
        }
        Text("打开", color = Ink.Mint, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp))
            .clickable { controller.openDownload(entry) }.padding(horizontal = 10.dp, vertical = 6.dp))
        Text("删除", color = Ink.Muted, fontSize = 12.sp, modifier = Modifier.clip(RoundedCornerShape(10.dp))
            .clickable { controller.removeDownload(entry) }.padding(horizontal = 10.dp, vertical = 6.dp))
    }
}

@Composable
private fun SettingsPanel(controller: BrowserController, onClose: () -> Unit) {
    val p = controller.prefs
    PanelFrame(onClose) {
        Text("设置", color = Ink.Paper, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text("搜索引擎", color = Ink.Muted, fontSize = 12.sp)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchEngine.values().forEach { e ->
                Text(e.label, color = if (p.engine == e) Ink.Night else Ink.Muted, fontSize = 12.sp,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (p.engine == e) Ink.Mint else Ink.Panel)
                        .clickable { p.engine = e }.padding(horizontal = 10.dp, vertical = 7.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        ToggleRow("允许网页运行 JavaScript", p.javascript) { controller.setJavascript(it) }
        ToggleRow("电脑模式 User-Agent", p.desktopMode) { p.desktopMode = it; controller.active?.setDesktop(it) }
        ToggleRow("深色网页配色", p.darkPages) { controller.setDarkPages(it) }
        ToggleRow("跟踪保护与广告拦截", p.trackingProtection) { controller.setTrackingProtection(it) }
        Spacer(Modifier.height(14.dp))
        Text("隐私与安全", color = Ink.Muted, fontSize = 12.sp)
        ToggleRow("HTTPS 优先模式", p.httpsOnly) { controller.setHttpsOnly(it) }
        ToggleRow("允许 Cookie", p.cookiesAllowed) { controller.setCookiesAllowed(it) }
        ToggleRow("安全浏览拦截", p.safeBrowsing) { controller.setSafeBrowsing(it) }
        ToggleRow("全局隐私控制 GPC", p.globalPrivacy) { controller.setGlobalPrivacy(it) }
        ToggleRow("双击缩放", p.doubleTapZoom) { controller.setDoubleTapZoom(it) }
        ToggleRow("指纹保护", p.fingerprintProtection) { controller.setFingerprintProtection(it) }
        ToggleRow("DoH 自动选择", p.dohAutoselect) { controller.setDohAutoselect(it) }
        ToggleRow("自动字体缩放", p.autoFontSize) { controller.setAutoFontSize(it) }
        MenuRow("清除缓存、Cookie 与网站存储", "清") { controller.clearBrowsingData() }
        Spacer(Modifier.height(14.dp))
        Text("满天星浏览器 0.1.2", color = Ink.Paper, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text("内核：满天星 0902 / Gecko 162 / arm64", color = Ink.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        Text("全部页面与会话由 GeckoSession 渲染，不复用系统 WebView。", color = Ink.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
        Text("相机、麦克风、定位、通知和文件上传已接 Gecko 原生回调。", color = Ink.Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onChange(!checked) }
            .padding(horizontal = 6.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Ink.Paper, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Box(Modifier.width(40.dp).height(22.dp).clip(RoundedCornerShape(11.dp))
            .background(if (checked) Ink.Mint else Ink.Line).clickable { onChange(!checked) }, contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.padding(horizontal = 3.dp).size(16.dp).clip(CircleShape).background(if (checked) Ink.Night else Ink.Muted))
        }
    }
}

@Composable
private fun ContextMenuDialog(
    link: String?,
    text: String?,
    onOpenLink: (String) -> Unit,
    onCopyLink: (String) -> Unit,
    onCopyText: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.fillMaxWidth().widthIn(max = 420.dp).clip(RoundedCornerShape(22.dp)).background(Ink.Deep)
                    .border(1.dp, Ink.Line, RoundedCornerShape(22.dp)).padding(18.dp),
            ) {
                Text("页面菜单", color = Ink.Paper, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                if (!link.isNullOrBlank()) {
                    Text(link, color = Ink.Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    MenuRow("在新标签打开链接", "↗") { onOpenLink(link) }
                    MenuRow("复制链接", "⧉") { onCopyLink(link) }
                }
                if (!text.isNullOrBlank()) {
                    Text(text, color = Ink.Muted, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    MenuRow("复制文字", "⧉") { onCopyText(text) }
                }
                MenuRow("取消", "×") { onDismiss() }
            }
        }
    }
}
