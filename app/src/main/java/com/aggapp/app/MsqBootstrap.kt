package com.aggapp.app

import android.content.Context
import com.aggapp.app.di.AppGraph

/**
 * 「码上取」模块的进程初始化。
 *
 * 原工程是独立 Application（@HiltAndroidApp）；并入 SchedR-Pro 后由 SchedR-Pro 的
 * TimetableApp.onCreate 调 [install]，只做日志下沉与依赖容器初始化。
 */
object MsqBootstrap {

    @Volatile private var done = false

    fun install(context: Context) {
        if (done) return
        done = true

        // Never persist requests or login data, including in campus debug builds.
        com.aggapp.platform.api.NetDebug.enabled = false
        com.aggapp.platform.api.NetDebug.withBody = false

        AppGraph.init(context)
    }
}
