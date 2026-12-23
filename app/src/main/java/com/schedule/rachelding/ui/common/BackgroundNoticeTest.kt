package com.schedule.rachelding.ui.common

import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.schedule.rachelding.notify.ClassLiveAlarms
import com.schedule.rachelding.notify.ClassLiveUpdates
import com.schedule.rachelding.notify.NoticeCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Uses each page's existing row and typography. No polling when leaving the screen. */
@Composable
internal fun BackgroundNoticeTest(
    target: NoticeCheck.Target,
    row: @Composable (label: String, detail: String, click: () -> Unit) -> Unit,
) {
    val app = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    var report by remember(target) { mutableStateOf(NoticeCheck.Report("正在读取测试结果…")) }
    var busy by remember(target) { mutableStateOf(false) }
    var refresh by remember(target) { mutableIntStateOf(0) }
    LaunchedEffect(lifecycle, target, refresh) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            do {
                report = withContext(Dispatchers.IO) { NoticeCheck.read(app, target) }
                if (report.pending) delay(2000L)
            } while (report.pending)
        }
    }
    val label = if (report.pending) "取消后台测试" else "1 分钟后测试后台提醒"
    row(label, report.message) {
        if (!busy) {
            when {
                !report.pending && !ClassLiveUpdates.canPostNotifications(app) ->
                    ClassLiveUpdates.openNotificationSettings(app)
                !report.pending && ClassLiveUpdates.channelBlocked(app, target.channel) ->
                    ClassLiveUpdates.openNotificationSettings(app, channelId = target.channel)
                !report.pending && !ClassLiveAlarms.canScheduleExact(app) -> {
                    Toast.makeText(app, "请允许精确闹钟，返回后再点一次测试", Toast.LENGTH_LONG).show()
                    ClassLiveAlarms.openExactAlarmSettings(app)
                }
                else -> {
                    busy = true
                    scope.launch {
                        try {
                            val result = withContext(Dispatchers.IO) { NoticeCheck.toggle(app, target) }
                            Toast.makeText(app, result, Toast.LENGTH_SHORT).show()
                            refresh++
                        } finally {
                            busy = false
                        }
                    }
                }
            }
        }
    }
}
