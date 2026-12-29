package com.aggapp.app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.Toast
import com.schedule.rachelding.notify.CampusQuiet
import com.schedule.rachelding.ui.learning.AfterSchool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import io.flutter.FlutterInjector
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.embedding.engine.dart.DartExecutor
import io.flutter.plugin.common.MethodChannel
import java.lang.ref.WeakReference
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * A single engine (and a single foreground Hive writer) for the whole process.
 * No second app, launcher, browser login export or reinitialization on tab change.
 * The only views owned by Flutter are the vendor sign-in and shop pages.
 */
internal object ParclyEngine {
    private const val CHANNEL = "com.schedule.rachelding.campus/parcly"
    private val ui = Handler(Looper.getMainLooper())
    private val decisions = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var application: Context? = null
    private var engine: FlutterEngine? = null
    private var channel: MethodChannel? = null
    private var starting = false
    private val visibleHosts = VisibleHosts<android.app.Activity>()
    private val foreground: Boolean get() = visibleHosts.any
    private val orders = OrdersOnOpen()
    private var page: WeakReference<ParclyWebActivity>? = null
    private val mutable = MutableStateFlow(ParcelState())
    val state = mutable.asStateFlow()

    private fun notify(text: String) {
        application?.let { Toast.makeText(it, text, Toast.LENGTH_SHORT).show() }
    }

    private fun fail() {
        starting = false
        mutable.value = mutable.value.copy(startupError = true)
    }

    fun enter(context: Context) = prepare(context, fromUi = true)

    internal fun prepare(context: Context, fromUi: Boolean) {
        if (state.value.ready) {
            if (!fromUi) return
            request("read", quiet = true)
            return
        }
        if (starting) return
        starting = true
        mutable.value = ParcelState()
        val app = context.applicationContext
        application = app
        if (engine != null) {
            request("read", quiet = true)
        } else {
            runCatching {
                val loader = FlutterInjector.instance().flutterLoader()
                loader.startInitialization(app)
                loader.ensureInitializationCompleteAsync(app, null, ui) {
                    runCatching { getOrStart(app) }.onFailure { fail() }
                }
            }.onFailure { fail() }
        }
        ui.postDelayed({ if (!state.value.ready) fail() }, 20000)
    }

    fun getOrStart(context: Context): FlutterEngine {
        engine?.let { return it }
        val app = context.applicationContext
        application = app
        val instance = FlutterEngine(app)
        installParcelWebBridge(instance)
        com.aggapp.app.di.installBoundIdentity(instance, app)
        val api = MethodChannel(instance.dartExecutor.binaryMessenger, CHANNEL)
        api.setMethodCallHandler { call, result ->
            when (call.method) {
                "allowPickup" -> result.success(PickupReminderWorker.canNotify(app))
                "campusQuiet" -> {
                    // Keep polling and explicit test notifications independent of quiet hours.
                    decisions.launch {
                        val quiet = CampusQuiet.active(app)
                        ui.post { result.success(quiet) }
                    }
                }
                "snapshot" -> {
                    val raw = call.arguments as? Map<*, *>
                    if (raw != null) {
                        val first = !state.value.ready
                        val previous = state.value
                        mutable.value = parseParcelState(raw)
                        runCatching { AfterSchool.accept(app, state.value) }
                        if (first || previous.bindings != state.value.bindings) {
                            PickupReminderWorker.reconcile(app, state.value)
                        }
                        if (first && !com.aggapp.app.ExpressSettings.notifyEnabled(app)) {
                            request("cancelArrivals", quiet = true)
                        }
                        starting = false
                        page?.get()?.launchIfReady()
                        if (orders.pending) ui.post { drainOrders() }
                    } else fail()
                    result.success(null)
                }
                "closeWeb" -> {
                    if (call.arguments == true) {
                        notify("绑定成功，正在同步包裹")
                    }
                    page?.get()?.finish()
                    result.success(null)
                }
                "error" -> {
                    if (!state.value.ready) fail()
                    if (foreground) notify("快递服务暂时不可用，请稍后重试")
                    result.success(null)
                }
                else -> result.notImplemented()
            }
        }
        instance.dartExecutor.executeDartEntrypoint(DartExecutor.DartEntrypoint.createDefault())
        engine = instance
        channel = api
        if (foreground) instance.lifecycleChannel.appIsResumed()
        return instance
    }

    fun foreground(host: android.app.Activity, visible: Boolean) {
        visibleHosts.update(host, visible)
        val on = foreground
        if (page?.get() != null) return
        engine?.lifecycleChannel?.let { if (on) it.appIsResumed() else it.appIsPaused() }
    }

    fun attach(activity: ParclyWebActivity) {
        page = WeakReference(activity)
        activity.launchIfReady()
    }

    fun detach(activity: ParclyWebActivity) {
        if (page?.get() === activity) {
            page = null
            if (foreground) engine?.lifecycleChannel?.appIsResumed()
        }
    }

    /** One forced pass per board entry, including the very first engine bootstrap. */
    fun refreshOrders(context: Context) {
        orders.open()
        if (!state.value.ready) prepare(context, fromUi = true)
        else drainOrders()
    }

    private fun drainOrders() {
        val verb = orders.take(state.value) ?: return
        request(verb, quiet = true) { result ->
            val busy = result == "正在处理，请稍候" || result == "正在同步，请稍候"
            if (orders.finish(busy)) ui.postDelayed({ drainOrders() }, 450L)
            else {
                if (result == null || busy) mutable.value = state.value.copy(issue = true)
                // The original parcel board rebuilt its UI in the same
                // coroutine that finished the refresh.  Pull one authoritative
                // snapshot here as well, instead of relying only on a debounced
                // Riverpod listener to clear the native loading skeleton.
                pullCurrentSnapshot()
            }
        }
    }

    private fun pullCurrentSnapshot() {
        request("current", quiet = true) { payload ->
            val raw = payload as? Map<*, *> ?: return@request
            mutable.value = parseParcelState(raw)
            starting = false
        }
    }

    fun request(
        verb: String,
        id: String = "",
        fields: Map<String, Any> = emptyMap(),
        quiet: Boolean = false,
        done: (Any?) -> Unit = {},
    ) {
        val api = channel
        if (api == null || (!state.value.ready && verb != "read")) {
            if (!quiet) notify("快递服务准备中，请稍后重试")
            done(null)
            return
        }
        api.invokeMethod(verb, fields + ("id" to id), object : MethodChannel.Result {
            override fun success(result: Any?) {
                if (!quiet && result is String && result.isNotBlank()) notify(result)
                done(result)
                if (verb == "sync" || verb == "force" || verb == "restoreDeleted") {
                    // `current` is synchronous on the Dart host and is the
                    // final state transition for the native board.
                    ui.post { pullCurrentSnapshot() }
                }
            }
            override fun notImplemented() = error("missing", null, null)
            override fun error(errorCode: String, errorMessage: String?, errorDetails: Any?) {
                if (!quiet) notify("未完成操作，请稍后重试")
                if (verb == "page") page?.get()?.finish()
                done(null)
            }
        })
    }
}

/** Non-exported; accepts a fixed action, never a URL or a credential in an Intent. */
class ParclyWebActivity : FlutterActivity() {
    companion object {
        private val choices = parcelPlatforms.map { it.parclyKey() } + "shop"
        fun open(context: Context, action: String) {
            if (action !in choices) return
            context.startActivity(Intent(context, ParclyWebActivity::class.java).putExtra("page", action))
        }
    }
    private var sent = false
    override fun provideFlutterEngine(context: Context) = ParclyEngine.getOrStart(context)
    override fun shouldDestroyEngineWithHost() = false
    override fun shouldHandleDeeplinking() = false

    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
        if (intent.getStringExtra("page") !in choices) { finish(); return }
        ParclyEngine.attach(this)
        window.decorView.postDelayed({
            if (!sent && !isFinishing && !isDestroyed) {
                Toast.makeText(this, "网页暂时未能启动，请返回快递账号重试", Toast.LENGTH_SHORT).show()
                finish()
            }
        }, 20_000)
    }

    internal fun launchIfReady() {
        if (sent || isFinishing || !ParclyEngine.state.value.ready) return
        sent = true
        val action = intent.getStringExtra("page") ?: return
        window.decorView.post {
            if (!isFinishing && !isDestroyed) ParclyEngine.request("page", action)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        ParclyEngine.detach(this)
    }
}
