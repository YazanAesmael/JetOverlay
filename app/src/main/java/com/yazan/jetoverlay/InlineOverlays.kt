package com.yazan.jetoverlay

import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlayScrim
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.api.overlayAccessibility
import com.yazan.jetoverlay.ui.theme.Brand

/** Overlays shown with inline content: each one holds its own state, with no payload and no factory. */
object InlineOverlays {
    const val STOPWATCH_ID = "stopwatch"
    const val PLAYER_ID = "mini_player"

    fun showStopwatch(context: Context) {
        val config = OverlayConfig(
            id = STOPWATCH_ID,
            initialX = 0,
            initialY = context.px(440),
            shadow = DemoSetup.shadow(RoundedCornerShape(percent = 50)),
        )
        OverlaySdk.show(context, config) {
            Stopwatch()
        }
    }

    fun showPlayer(context: Context) {
        // A fixed window size in dp; the content fills it.
        val config = OverlayConfig(
            id = PLAYER_ID,
            initialX = 0,
            initialY = context.px(520),
            width = 240.dp,
            height = 136.dp,
            shadow = DemoSetup.shadow(RoundedCornerShape(18.dp)),
        )
        OverlaySdk.show(context, config) { MiniPlayer(onClose = { OverlaySdk.hide(PLAYER_ID) }) }
    }
}

/** A call screen in an overlay. Its scrim dims the app below and keeps every touch from it until you answer. */
object IncomingCall {
    const val ID = "incoming_call"

    fun show(context: Context) {
        val shadow = DemoSetup.shadow(RoundedCornerShape(28.dp))
        // The window is as wide as the screen, so docking leaves the card centred. A fixed width is the content's
        // width, and the shadow's room is added on each side; without a shadow, a transparent margin takes its place.
        val screen = context.resources.configuration.screenWidthDp
        val width = if (shadow != null) screen - 2 * MARGIN else screen
        val config = OverlayConfig(
            id = ID,
            initialX = 0,
            initialY = context.px(180),
            width = width.dp,
            shadow = shadow,
            scrim = SCRIM,
        )
        OverlaySdk.show(context, config) {
            CallCard(
                modifier = Modifier.padding(horizontal = if (shadow == null) MARGIN.dp else 0.dp).fillMaxWidth(),
                onAnswer = { OverlaySdk.hide(ID) },
                onDecline = { OverlaySdk.hide(ID) },
            )
        }
    }

    /** The demo's shadow needs 18 dp of room: 14 dp of blur and 4 dp of offset. */
    private const val MARGIN = 18
    private val SCRIM = OverlayScrim(Color.Black.copy(alpha = 0.5f))
}

@Composable
private fun CallCard(modifier: Modifier, onAnswer: () -> Unit, onDecline: () -> Unit) {
    Column(
        modifier = modifier
            .background(Brand.Night, RoundedCornerShape(28.dp))
            .overlayAccessibility()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .background(Brush.linearGradient(listOf(Color(0xFF22C55E), Color(0xFF0EA5E9))), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text("JD", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        Text("Jane Doe", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text("Incoming call", color = Color.White.copy(alpha = 0.6f), fontSize = 14.sp)
        Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(56.dp)) {
            CallButton(Icons.Rounded.CallEnd, "Decline", Color(0xFFEF4444), onDecline)
            CallButton(Icons.Rounded.Call, "Answer", Color(0xFF22C55E), onAnswer)
        }
    }
}

@Composable
private fun CallButton(icon: ImageVector, label: String, color: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        IconButton(onClick = onClick, modifier = Modifier.size(60.dp).background(color, CircleShape)) {
            Icon(icon, contentDescription = label, tint = Color.White)
        }
        Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
    }
}

/** "01:02.3" for 62 300 ms. */
fun formatElapsed(millis: Long): String {
    val tenths = (millis / 100) % 10
    val seconds = (millis / 1_000) % 60
    val minutes = millis / 60_000
    return "%02d:%02d.%d".format(minutes, seconds, tenths)
}

@Composable
private fun Stopwatch() {
    var running by remember { mutableStateOf(true) }
    var elapsed by remember { mutableLongStateOf(0L) }
    LaunchedEffect(running) {
        var last = withFrameMillis { it }
        while (running) {
            withFrameMillis { now ->
                elapsed += now - last
                last = now
            }
        }
    }

    Row(
        modifier = Modifier
            .background(Color.White, CircleShape)
            // One TalkBack stop for the stopwatch, with the overlay's Dismiss and Move actions.
            .overlayAccessibility()
            .padding(start = 18.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatElapsed(elapsed),
            style = TextStyle(fontFeatureSettings = "tnum"),
            fontSize = 22.sp,
            fontWeight = FontWeight.SemiBold,
            color = Brand.Night,
        )
        IconButton(onClick = { running = !running }) {
            Icon(
                imageVector = if (running) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (running) "Pause" else "Start",
                tint = Brand.Indigo,
            )
        }
        IconButton(onClick = { elapsed = 0L }) {
            Icon(Icons.Rounded.Refresh, contentDescription = "Reset", tint = Color(0xFF64748B))
        }
    }
}

@Composable
private fun MiniPlayer(onClose: () -> Unit) {
    var playing by remember { mutableStateOf(true) }
    var progress by remember { mutableFloatStateOf(0.18f) }
    LaunchedEffect(playing) {
        var last = withFrameMillis { it }
        while (playing) {
            withFrameMillis { now ->
                progress = (progress + (now - last) / 60_000f) % 1f
                last = now
            }
        }
    }
    val shift by rememberInfiniteTransition(label = "aurora").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(6_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "shift",
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF0F172A), Color(0xFF312E81), Color(0xFF0E7490), Color(0xFF22C55E)),
                    start = Offset(0f, 600f * shift),
                    end = Offset(700f, 600f * (1 - shift)),
                ),
            )
            .overlayAccessibility(),
    ) {
        IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd)) {
            Icon(Icons.Rounded.Close, contentDescription = "Close player", tint = Color.White)
        }
        IconButton(
            onClick = { playing = !playing },
            modifier = Modifier
                .align(Alignment.Center)
                .size(48.dp)
                .background(Color.White.copy(alpha = 0.2f), CircleShape),
        ) {
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (playing) "Pause" else "Play",
                tint = Color.White,
            )
        }
        PlayerInfo(progress, Modifier.align(Alignment.BottomStart))
    }
}

@Composable
private fun PlayerInfo(progress: Float, modifier: Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Northern Lights, Live", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = 0.3f), CircleShape)) {
            Box(Modifier.fillMaxWidth(progress).height(3.dp).background(Color.White, CircleShape))
        }
    }
}
