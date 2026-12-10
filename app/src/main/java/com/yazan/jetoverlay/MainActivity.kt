package com.yazan.jetoverlay

import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.yazan.jetoverlay.ui.theme.JetoverlayTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        showLaterForDebugging()
        setContent {
            JetoverlayTheme {
                DemoScreen()
            }
        }
    }

    /**
     * For checking show() from the background: a debug build started with `--ei show_after_ms 5000` shows the chat
     * heads after that delay (press Home before it runs out). From Android 12 that is refused with
     * `SERVICE_START_NOT_ALLOWED` unless another overlay is already on screen.
     */
    private fun showLaterForDebugging() {
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val delay = if (debuggable) intent.getIntExtra("show_after_ms", -1) else -1
        if (delay < 0) return
        val appContext = applicationContext
        Handler(Looper.getMainLooper()).postDelayed({ ChatHeads.showAll(appContext) }, delay.toLong())
    }
}
