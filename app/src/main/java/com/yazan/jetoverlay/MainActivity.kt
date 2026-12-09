package com.yazan.jetoverlay

import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.ui.theme.JetoverlayTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Subscribe before anything is shown: events are not replayed.
        DemoEventLog.start()

        // Initialize the SDK. A debug build launched with `--ez skip_init true` (after a force-stop) skips it, to
        // check that show() then fails at the call site.
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val skipInit = debuggable && intent.getBooleanExtra("skip_init", false)
        if (!skipInit || DemoOverlays.initialized) {
            DemoOverlays.initialize()
        }

        // A debug build launched with `--ei show_after_ms 5000` shows an orange overlay after that delay, so
        // show() can be checked while the app is in the background (press Home before the delay runs out).
        val showAfterMs = if (debuggable) intent.getIntExtra("show_after_ms", -1) else -1
        if (showAfterMs >= 0) {
            val appContext = applicationContext
            Handler(Looper.getMainLooper()).postDelayed({
                OverlaySdk.show(
                    context = appContext,
                    config = OverlayConfig(id = BACKGROUND_CHECK_ID, initialX = 100, initialY = 400),
                    payload = options.first { it.id == "badge_orange" }.color.value.toLong()
                )
            }, showAfterMs.toLong())
        }

        setContent {
            JetoverlayTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    OverlayControlPanel(
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }

    private companion object {
        const val BACKGROUND_CHECK_ID = "background_check"
    }
}
