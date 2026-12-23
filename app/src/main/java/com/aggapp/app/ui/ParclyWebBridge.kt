// Adapted from Granter-z/parcly v1.0.0+21, Android MainActivity. GPL-3.0; see parcly/LICENSE.
package com.aggapp.app.ui

import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import io.flutter.plugins.webviewflutter.WebViewFlutterAndroidExternalApi
import java.net.URI

private const val WEBVIEW_HOOK_CHANNEL = "com.example.pickup_app/webview_hook"
private val PDD_ORIGINS = setOf(
    "https://mobile.yangkeduo.com", "https://yangkeduo.com", "https://mobile.pinduoduo.com",
)
private val allowedWebRoots = setOf(
    "taobao.com", "cainiao.com", "tmall.com", "jd.com", "yangkeduo.com", "pinduoduo.com",
)

internal fun parcelOrigin(raw: String): Boolean {
    val uri = runCatching { URI(raw) }.getOrNull() ?: return false
    val host = uri.host?.lowercase() ?: return false
    if (uri.scheme != "https" || uri.rawUserInfo != null || uri.port !in listOf(-1, 443)) return false
    return allowedWebRoots.any { host == it || host.endsWith(".$it") }
}

// Dart engine only: never expose this channel via addJavascriptInterface.
internal fun installParcelWebBridge(flutterEngine: FlutterEngine) {
    val hookChannel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, WEBVIEW_HOOK_CHANNEL)
    hookChannel.setMethodCallHandler { call, result ->
        when (call.method) {
            "setCookie" -> {
                val url = call.argument<String>("url")
                val cookie = call.argument<String>("cookie")
                if (url != null && cookie != null && parcelOrigin(url)) {
                    try {
                        val cm = android.webkit.CookieManager.getInstance()
                        cm.setCookie(url, cookie)
                        cm.flush()
                        result.success(true)
                    } catch (e: Throwable) {
                        result.success(false)
                    }
                } else {
                    result.error("INVALID_ARGS", "url and cookie required", null)
                }
            }
            "installDocumentStartHook" -> {
                val identifier = (call.argument<Number>("identifier"))?.toLong()
                val script = call.argument<String>("script")
                // origins 必须由调用方显式声明白名单；缺省为空集合（脚本不生效），避免默认放行所有站点
                val origins = call.argument<List<String>>("origins") ?: emptyList<String>()

                if (identifier != null && script != null && origins.isNotEmpty() && origins.all { it in PDD_ORIGINS }) {
                    try {
                        val webView = WebViewFlutterAndroidExternalApi.getWebView(flutterEngine, identifier)
                        if (webView != null && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                            WebViewCompat.addDocumentStartJavaScript(
                                webView,
                                script,
                                origins.toSet()
                            )
                            result.success(true)
                        } else {
                            result.success(false)
                        }
                    } catch (e: Throwable) {
                        result.success(false)
                    }
                } else {
                    result.error("INVALID_ARGS", "identifier and script required", null)
                }
            }
            else -> result.notImplemented()
        }
    }
}
