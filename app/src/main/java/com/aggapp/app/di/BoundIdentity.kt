package com.aggapp.app.di

import android.content.Context
import com.aggapp.core.model.identityFormat
import com.aggapp.core.model.acceptsIdentity
import com.aggapp.core.model.Platform
import com.aggapp.core.model.PlatformError
import com.aggapp.platform.api.CapturedRequest
import com.aggapp.platform.api.PlatformAdapter
import com.aggapp.platform.jd.JdAdapter
import com.aggapp.platform.pdd.PddAdapter
import com.aggapp.platform.pdd.PddAntiContent
import com.aggapp.platform.taobao.TaobaoAdapter
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Private, single-purpose RPC on the existing in-process parcel engine. No
 * WebView/JS or exported Android endpoint; no credential getter or storage. */
internal fun installBoundIdentity(engine: FlutterEngine, app: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    // Reuse this stateless adapter's WebView and request mutex, not any login.
    val pdd by lazy { PddAdapter(PddAntiContent(app)) }
    MethodChannel(engine.dartExecutor.binaryMessenger, "com.schedule.rachelding.campus/identity-service")
        .setMethodCallHandler { call, reply ->
            if (call.method != "issue") {
                reply.notImplemented()
                return@setMethodCallHandler
            }
            val id = call.argument<String>("platform")
            val fields = call.argument<Map<String, String>>("session")
            if (fields.isNullOrEmpty() || id == null) {
                reply.success(mapOf("state" to "verify"))
                return@setMethodCallHandler
            }
            scope.launch {
                val response = try {
                    withTimeoutOrNull(14_000) {
                        withContext(Dispatchers.IO) {
                            val adapter: PlatformAdapter = when (id) {
                                "taobao" -> TaobaoAdapter()
                                "jd" -> JdAdapter()
                                "pdd" -> pdd
                                else -> return@withContext null
                            }
                            issueBoundCode(adapter, fields)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                reply.success(response ?: mapOf("state" to "failure"))
            }
        }
}

/** Reuse the adapter's normal conversion of the user's platform session.
 * Never invoke a second login/checkAlive, or fall back to an older code. */
internal suspend fun issueBoundCode(
    adapter: PlatformAdapter,
    fields: Map<String, String>,
    now: () -> Long = System::currentTimeMillis,
): Map<String, Any> {
    val unavailable = mapOf("state" to "failure")
    val verify = mapOf("state" to "verify")
    val expectedFormat = adapter.platform.identityFormat() ?: return unavailable
    return try {
        val auth = adapter.detectLoginSuccess(CapturedRequest("", "GET", emptyMap()), fields)
            ?: return verify
        if (auth.platform != adapter.platform) return verify
        val code = adapter.fetchIdentityCode(auth)
        if (code.platform != adapter.platform || code.type != expectedFormat ||
            !expectedFormat.acceptsIdentity(code.content)) return unavailable
        val time = now()
        // If the platform omits an expiry, display only briefly, never persist.
        val until = code.expireAt ?: (time + 60_000L)
        if (until <= time) return unavailable
        mapOf("state" to "ok", "value" to code.content, "until" to until)
    } catch (_: PlatformError.NeedActivate) {
        mapOf("state" to "activate")
    } catch (_: PlatformError.NeedRelogin) {
        verify
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        unavailable
    }
}
