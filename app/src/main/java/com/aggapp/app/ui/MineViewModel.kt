package com.aggapp.app.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class MineUiState(val busy: Boolean = false, val message: String? = null)

/** The account management page observes ParclyEngine directly. */
class MineViewModel(private val appContext: Context) : ViewModel() {
    private val _state = MutableStateFlow(MineUiState())
    val state = _state.asStateFlow()

    /** 仅分享版本和状态，不导出请求、文件日志、手机号或登录凭据。 */
    fun exportDebugLog() {
        viewModelScope.launch {
            _state.value = _state.value.copy(busy = true, message = null)
            try {
                val dir = java.io.File(appContext.cacheDir, "debug_export").apply { mkdirs() }
                val ts = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
                    .format(java.util.Date())
                val f = java.io.File(dir, "aggapp-debug-$ts.txt")
                f.writeText(buildDebugReport())
                val uri = androidx.core.content.FileProvider.getUriForFile(
                    appContext, "${appContext.packageName}.fileprovider", f,
                )
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_STREAM, uri)
                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                appContext.startActivity(
                    android.content.Intent.createChooser(send, "导出调试日志")
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                _state.value = _state.value.copy(busy = false, message = "调试日志已导出")
            } catch (e: Exception) {
                _state.value = _state.value.copy(busy = false, message = "导出失败")
            }
        }
    }

    private suspend fun buildDebugReport(): String = buildString {
        appendLine("===== 码上取 调试日志导出 =====")
        appendLine("time: ${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())}")
        appendLine("package: ${appContext.packageName}")
        try {
            val pi = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            appendLine("versionName: ${pi.versionName}  versionCode: ${pi.longVersionCode}")
            appendLine("debuggable: ${(appContext.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0}")
        } catch (_: Exception) {}
        appendLine("包裹与身份码使用同一登录")
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

}
