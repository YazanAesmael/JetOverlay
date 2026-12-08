package com.yazan.jetoverlay

import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.ui.Modifier
import com.yazan.jetoverlay.ui.theme.JetoverlayTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Initialize the SDK. A debug build launched with `--ez skip_init true` (after a force-stop) skips it, to
        // check that show() then fails at the call site.
        val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val skipInit = debuggable && intent.getBooleanExtra("skip_init", false)
        if (!skipInit || DemoOverlays.initialized) {
            DemoOverlays.initialize()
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
}