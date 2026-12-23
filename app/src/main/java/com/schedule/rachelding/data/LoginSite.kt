package com.schedule.rachelding.data

import android.webkit.CookieManager
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URI

/** The login WebViews share Android's cookie jar. Keep each service on its own HTTPS origins. */
internal enum class LoginSite(private vararg val roots: String) {
    TAOBAO("taobao.com", "tmall.com"),
    PDD("yangkeduo.com", "pinduoduo.com");

    private fun rootFor(host: String) = roots.firstOrNull { host == it || host.endsWith(".$it") }
    fun acceptsHost(host: String): Boolean = host.isNotBlank() && rootFor(host.lowercase()) != null

    fun accepts(url: String?): Boolean {
        if (url.isNullOrBlank() || '\\' in url || url.any { it <= ' ' }) return false
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps || parsed.port != 443 || !acceptsHost(parsed.host)) return false
        // Reject embedded user info and parser ambiguities before handing the URL to WebView.
        return runCatching {
            val uri = URI(url)
            uri.rawUserInfo == null && uri.host?.lowercase() == parsed.host
        }.getOrDefault(false)
    }

    /** Sign out of this service only. Never clear the cookies of unrelated accounts. */
    fun signOut(manager: CookieManager, hosts: Collection<String>) {
        val names = Regex("[a-zA-Z0-9_.-]+")
        for (host in (hosts + roots).distinct()) {
            val root = rootFor(host) ?: continue
            val origin = "https://$host/"
            manager.getCookie(origin).orEmpty().split(';').forEach { part ->
                val name = part.substringBefore('=').trim()
                if (names.matches(name)) {
                    val expire = "$name=; Path=/; Max-Age=0; Secure"
                    manager.setCookie(origin, expire)
                    manager.setCookie(origin, "$expire; Domain=$root")
                }
            }
        }
        manager.flush()
    }
}
