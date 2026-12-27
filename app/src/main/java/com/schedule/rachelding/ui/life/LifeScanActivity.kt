package com.schedule.rachelding.ui.life

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.schedule.rachelding.ui.theme.TimetableTheme

/** The scan-only build has no linked device activity. Use the same window
 * transition without auto-opening the camera or requesting permission. */
class LifeScanActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TimetableTheme {
                var scanning by remember { mutableStateOf(false) }
                LifeScreen(onScan = { scanning = true }, onBack = { finish() })
                if (scanning) DeviceScanDialog { scanning = false }
            }
        }
    }
}
