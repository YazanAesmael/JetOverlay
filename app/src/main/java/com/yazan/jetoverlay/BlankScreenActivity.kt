package com.yazan.jetoverlay

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yazan.jetoverlay.ui.theme.Brand
import com.yazan.jetoverlay.ui.theme.JetoverlayTheme

/**
 * A plain screen to look at the overlays on: they stay on top when the app moves to another screen, as they do over
 * other apps. A few controls at the bottom act on every overlay.
 */
class BlankScreenActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            JetoverlayTheme(darkTheme = false) {
                BlankScreen(onBack = ::finish)
            }
        }
    }
}

@Composable
private fun BlankScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFFF4F6FD), Color(0xFFDDE3F6)))),
    ) {
        DotGrid()
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(8.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Brand.Night)
        }
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Any screen", color = Brand.Night.copy(alpha = 0.22f), fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("Overlays stay on top", color = Brand.Night.copy(alpha = 0.22f), fontSize = 15.sp)
        }
        Row(
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            BlankButton("Message", "blank_message", ChatHeads::newMessage)
            BlankButton("Scatter", "blank_scatter") { DemoActions.scatter(context) }
            BlankButton("Call", "blank_call") { IncomingCall.show(context) }
            BlankButton("Hide all", "blank_hide_all", DemoActions::hideAll)
        }
    }
}

@Composable
private fun BlankButton(label: String, tag: String, onClick: () -> Unit) {
    // Narrower than the default, so four buttons fit side by side on a phone.
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier.testTag(tag),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    ) { Text(label) }
}

/** A faint dot grid, so the screen reads as a canvas rather than an empty app. */
@Composable
private fun DotGrid() {
    Canvas(Modifier.fillMaxSize()) {
        val step = 28.dp.toPx()
        val radius = 1.4.dp.toPx()
        val color = Brand.Indigo.copy(alpha = 0.12f)
        var y = step / 2
        while (y < size.height) {
            var x = step / 2
            while (x < size.width) {
                drawCircle(color, radius, Offset(x, y))
                x += step
            }
            y += step
        }
    }
}
