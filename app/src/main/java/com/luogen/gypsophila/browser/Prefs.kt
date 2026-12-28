package com.luogen.gypsophila.browser

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class SearchEngine(val label: String, val template: String) {
    BAIDU("百度", "https://www.baidu.com/s?wd=%s"),
    BING("必应", "https://www.bing.com/search?q=%s"),
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    DUCK("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
}

data class PageEntry(val url: String, val title: String, val time: Long)

data class DownloadEntry(val id: Long, val name: String, val url: String, val time: Long)

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("gypsophila.prefs", Context.MODE_PRIVATE)

    var engine: SearchEngine
        get() = runCatching { SearchEngine.valueOf(sp.getString("engine", SearchEngine.BAIDU.name)!!) }.getOrDefault(SearchEngine.BAIDU)
        set(value) { sp.edit().putString("engine", value.name).apply() }

    var javascript: Boolean
        get() = sp.getBoolean("javascript", true)
        set(value) { sp.edit().putBoolean("javascript", value).apply() }

    var desktopMode: Boolean
        get() = sp.getBoolean("desktop", false)
        set(value) { sp.edit().putBoolean("desktop", value).apply() }

    var darkPages: Boolean
        get() = sp.getBoolean("dark_pages", true)
        set(value) { sp.edit().putBoolean("dark_pages", value).apply() }

    var trackingProtection: Boolean
        get() = sp.getBoolean("tracking_protection", true)
        set(value) { sp.edit().putBoolean("tracking_protection", value).apply() }

    var httpsOnly: Boolean
        get() = sp.getBoolean("https_only", false)
        set(value) { sp.edit().putBoolean("https_only", value).apply() }

    var cookiesAllowed: Boolean
        get() = sp.getBoolean("cookies_allowed", true)
        set(value) { sp.edit().putBoolean("cookies_allowed", value).apply() }

    var safeBrowsing: Boolean
        get() = sp.getBoolean("safe_browsing", true)
        set(value) { sp.edit().putBoolean("safe_browsing", value).apply() }

    var globalPrivacy: Boolean
        get() = sp.getBoolean("global_privacy", true)
        set(value) { sp.edit().putBoolean("global_privacy", value).apply() }

    var doubleTapZoom: Boolean
        get() = sp.getBoolean("double_tap_zoom", true)
        set(value) { sp.edit().putBoolean("double_tap_zoom", value).apply() }

    var fingerprintProtection: Boolean
        get() = sp.getBoolean("fingerprint_protection", true)
        set(value) { sp.edit().putBoolean("fingerprint_protection", value).apply() }

    var dohAutoselect: Boolean
        get() = sp.getBoolean("doh_autoselect", true)
        set(value) { sp.edit().putBoolean("doh_autoselect", value).apply() }

    var autoFontSize: Boolean
        get() = sp.getBoolean("auto_font_size", true)
        set(value) { sp.edit().putBoolean("auto_font_size", value).apply() }

    var lastHome: String
        get() = sp.getString("last_home", "") ?: ""
        set(value) { sp.edit().putString("last_home", value).apply() }

    val history: List<PageEntry>
        get() = decodePages(sp.getString("history", "[]"))

    val bookmarks: List<PageEntry>
        get() = decodePages(sp.getString("bookmarks", "[]"))

    val downloads: List<DownloadEntry>
        get() = decodeDownloads(sp.getString("downloads", "[]"))

    fun isBookmarked(url: String): Boolean = bookmarks.any { it.url == url }

    fun addHistory(url: String, title: String) {
        if (!isWebUrl(url)) return
        val cleanTitle = title.ifBlank { url }
        val old = history.filterNot { it.url == url }
        val merged = listOf(PageEntry(url, cleanTitle.take(160), System.currentTimeMillis())) + old
        sp.edit().putString("history", encodePages(merged.take(300))).apply()
    }

    fun toggleBookmark(url: String, title: String): Boolean {
        if (!isWebUrl(url)) return false
        val current = bookmarks
        val exists = current.any { it.url == url }
        val next = if (exists) {
            current.filterNot { it.url == url }
        } else {
            listOf(PageEntry(url, title.ifBlank { url }.take(160), System.currentTimeMillis())) + current.filterNot { it.url == url }
        }
        sp.edit().putString("bookmarks", encodePages(next.take(200))).apply()
        return !exists
    }

    fun clearHistory() {
        sp.edit().putString("history", "[]").apply()
    }

    fun addDownload(id: Long, name: String, url: String) {
        val entry = DownloadEntry(id, name, url, System.currentTimeMillis())
        val next = listOf(entry) + downloads.filterNot { it.id == id }
        sp.edit().putString("downloads", encodeDownloads(next.take(100))).apply()
    }

    fun removeDownload(id: Long) {
        sp.edit().putString("downloads", encodeDownloads(downloads.filterNot { it.id == id })).apply()
    }

    fun normalize(input: String): String {
        val raw = input.trim()
        if (raw.isEmpty()) return "about:blank"
        if (raw.startsWith("http://") || raw.startsWith("https://") || raw.startsWith("file://") ||
            raw.startsWith("about:") || raw.startsWith("data:") || raw.startsWith("javascript:")) return raw
        if (looksLikeBareHost(raw)) {
            return if (raw.startsWith("localhost") || raw.firstOrNull()?.isDigit() == true) "http://$raw" else "https://$raw"
        }
        val query = java.net.URLEncoder.encode(raw, Charsets.UTF_8)
        return engine.template.format(query)
    }

    /**
     * 只有真正像主机名的输入才直接打开。
     * 以前把 [0-9.]+ 一律当网址，导致“0.0.0.5”这类文字被送到 http://0.0.0.5，
     * 最后只能等到网络超时；这不是内核问题，是输入识别问题。
     */
    private fun looksLikeBareHost(raw: String): Boolean {
        if (raw.startsWith("localhost")) return true

        val ipv4 = Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}(?::\\d{1,5})?(?:[/?#].*)?$")
        if (ipv4.matches(raw)) {
            val host = raw.substringBefore(':').substringBefore('/').substringBefore('?').substringBefore('#')
            val octets = host.split('.').mapNotNull { it.toIntOrNull() }
            // 0.x.x.x 是保留网段，也更像版本号/普通数字，不应直接当网址打开。
            return octets.size == 4 && octets.all { it in 0..255 } && octets[0] != 0
        }

        val domain = Regex("^[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)+(?::[0-9]{1,5})?(?:[/?#].*)?$")
        if (!domain.matches(raw)) return false
        val host = raw.substringBefore(':').substringBefore('/').substringBefore('?').substringBefore('#')
        val labels = host.split('.')
        return labels.size >= 2 && labels.last().any { it.isLetter() }
    }

    private fun isWebUrl(url: String): Boolean =
        url.startsWith("http://") || url.startsWith("https://")

    private fun encodePages(items: List<PageEntry>): String {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().apply {
                put("url", it.url)
                put("title", it.title)
                put("time", it.time)
            })
        }
        return arr.toString()
    }

    private fun decodePages(raw: String?): List<PageEntry> = runCatching {
        val arr = JSONArray(raw ?: "[]")
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val url = obj.optString("url")
                if (!isWebUrl(url)) continue
                add(PageEntry(url, obj.optString("title", url), obj.optLong("time")))
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeDownloads(items: List<DownloadEntry>): String {
        val arr = JSONArray()
        items.forEach {
            arr.put(JSONObject().apply {
                put("id", it.id)
                put("name", it.name)
                put("url", it.url)
                put("time", it.time)
            })
        }
        return arr.toString()
    }

    private fun decodeDownloads(raw: String?): List<DownloadEntry> = runCatching {
        val arr = JSONArray(raw ?: "[]")
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("id")
                if (id <= 0L) continue
                add(DownloadEntry(id, obj.optString("name", "下载文件"), obj.optString("url"), obj.optLong("time")))
            }
        }
    }.getOrDefault(emptyList())
}
