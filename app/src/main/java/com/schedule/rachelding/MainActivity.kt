package com.schedule.rachelding

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.schedule.rachelding.ui.MainScaffold
import com.schedule.rachelding.ui.MainViewModel
import com.schedule.rachelding.ui.theme.SageBg
import com.schedule.rachelding.ui.theme.TimetableTheme
import com.schedule.rachelding.widget.WidgetClicks
import com.schedule.rachelding.widget.WidgetUpdater
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // 系统配置已包含 Android 12+ 的应用夜间模式。热启动直接用内存中的偏好。
        val dark = when (com.schedule.rachelding.ui.theme.ThemePreference.mode.stored) {
            "light" -> false
            "dark" -> true
            else -> (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
        }
        window.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(
                if (dark) 0xFF0B0B0B.toInt() else 0xFFEDEDF1.toInt()
            )
        )

        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val currentTask = taskId
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.schedule.rachelding.data.local.LauncherAccess.hideReplacedHost(applicationContext, currentTask)
        }
        handleWidgetIntent(intent)
        // 自动备份：一天最多一次，保留上限由 BackupManager 统一处理；失败静默，绝不挡主流程
        lifecycleScope.launch {
            kotlinx.coroutines.delay(2000)
            runCatching {
                com.schedule.rachelding.data.backup.BackupManager(this@MainActivity).autoBackupIfNeeded()
            }
        }
        setContent {
            TimetableTheme {
                AppRoot(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // 打开 App 即回写桌面 Widget（数据可能因同步/设置变化而过期）
        WidgetUpdater.requestUpdateAll(this)
        viewModel.onForeground()
        com.aggapp.app.ui.ParclyEngine.foreground(this, true)
    }

    override fun onStop() {
        super.onStop()
        com.aggapp.app.ui.ParclyEngine.foreground(this, false)
    }

    /** 桌面 Widget 与快递深链 */
    private fun handleWidgetIntent(intent: Intent?) {
        if (intent?.getBooleanExtra("open_express", false) == true) {
            viewModel.openExpress()
            intent.removeExtra("open_express")
        }
        when (intent?.action) {
            WidgetClicks.ACTION_OPEN_COURSE -> {
                val key = intent.getStringExtra(WidgetClicks.EXTRA_COURSE_KEY)
                if (!key.isNullOrBlank()) viewModel.openCourseFromWidget(key)
            }
        }
    }
}

@Composable
private fun AppRoot(viewModel: MainViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    when {
        !state.bootstrapped -> Box(
            Modifier.fillMaxSize().background(SageBg),
            contentAlignment = Alignment.Center,
        ) { CircularProgressIndicator(color = com.schedule.rachelding.ui.theme.BrandGreen) }

        !state.settings.campusGuideComplete -> com.schedule.rachelding.ui.welcome.WelcomeScreen(viewModel)
        else -> MainScaffold(viewModel)
    }
}
