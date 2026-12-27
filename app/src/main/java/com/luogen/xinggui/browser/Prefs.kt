package com.luogen.xinggui.browser

import android.content.Context

enum class SearchEngine(val label: String, val template: String) {
    BAIDU("百度", "https://www.baidu.com/s?wd=%s"),
    BING("必应", "https://www.bing.com/search?q=%s"),
    GOOGLE("Google", "https://www.google.com/search?q=%s"),
    DUCK("DuckDuckGo", "https://duckduckgo.com/?q=%s"),
}

class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("xinggui.prefs", Context.MODE_PRIVATE)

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

    var lastHome: String
        get() = sp.getString("last_home", "") ?: ""
        set(value) { sp.edit().putString("last_home", value).apply() }

    fun normalize(input: String): String {
        val raw = input.trim()
        if (raw.isEmpty()) return "about:blank"
        if (raw.startsWith("http://") || raw.startsWith("https://") || raw.startsWith("file://") ||
            raw.startsWith("about:") || raw.startsWith("data:") || raw.startsWith("javascript:")) return raw
        val isDomain = Regex("^[A-Za-z0-9_-]+(?:\\.[A-Za-z0-9_-]+)+(?:[:/?#].*)?$").matches(raw) ||
            raw.startsWith("localhost") || Regex("^[0-9.]+(?::[0-9]+)?(?:/.*)?$").matches(raw)
        if (isDomain) return if (raw.startsWith("localhost") || raw.matches(Regex("^[0-9.]+(?::[0-9]+)?(?:/.*)?"))) "http://$raw" else "https://$raw"
        val query = java.net.URLEncoder.encode(raw, Charsets.UTF_8)
        return engine.template.format(query)
    }
}
