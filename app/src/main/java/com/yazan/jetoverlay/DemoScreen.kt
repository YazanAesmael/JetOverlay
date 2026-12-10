package com.yazan.jetoverlay

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.SportsSoccer
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yazan.jetoverlay.api.OverlaySdk

/** One of the four demos on the screen. */
private class Demo(val icon: ImageVector, val tint: Color, val title: String, val text: String, val tag: String)

private val chatHeads = Demo(
    icon = Icons.Rounded.Forum,
    tint = Color(0xFF6366F1),
    title = "Chat heads",
    text = "Drawn by a factory from a payload. Tap one to mark it read; drag one to the bottom to close it.",
    tag = "chat_heads",
)
private val liveScore = Demo(
    icon = Icons.Rounded.SportsSoccer,
    tint = Color(0xFF0EA5E9),
    title = "Live score",
    text = "Updated every second with update(); the same window recomposes with the new score.",
    tag = "live_score",
)
private val stopwatch = Demo(
    icon = Icons.Rounded.Timer,
    tint = Color(0xFFF59E0B),
    title = "Stopwatch",
    text = "Inline content with its own state and buttons. Taps reach the buttons; drags move it.",
    tag = "stopwatch",
)
private val incomingCall = Demo(
    icon = Icons.Rounded.Call,
    tint = Color(0xFF22C55E),
    title = "Incoming call",
    text = "A scrim dims the app below and keeps every touch from it until you answer or decline.",
    tag = "incoming_call",
)
private val miniPlayer = Demo(
    icon = Icons.Rounded.OndemandVideo,
    tint = Color(0xFFEC4899),
    title = "Mini player",
    text = "A window with a fixed size in dp, like picture-in-picture for your own content.",
    tag = "mini_player",
)

/** The demo's only screen: permissions, the four demos, controls, behaviour switches and the event log. */
@Composable
fun DemoScreen() {
    val context = LocalContext.current
    val active by OverlaySdk.activeOverlays.collectAsStateWithLifecycle()

    // Permissions are the app's job: check them again whenever the user comes back, for example from Settings.
    var canShow by remember { mutableStateOf(OverlaySdk.canShow(context)) }
    var notificationsAllowed by remember { mutableStateOf(context.notificationsAllowed()) }
    LifecycleResumeEffect(Unit) {
        canShow = OverlaySdk.canShow(context)
        notificationsAllowed = context.notificationsAllowed()
        onPauseOrDispose { }
    }
    val askForNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsAllowed = it
    }

    Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
        LazyColumn(
            // Test tags as resource ids: the device tests find the controls through the accessibility tree.
            modifier = Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.testTag("demo_list"),
            contentPadding = PaddingValues(
                start = 20.dp,
                end = 20.dp,
                top = padding.calculateTopPadding() + 24.dp,
                bottom = padding.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item { Header() }
            if (!canShow || !notificationsAllowed) {
                item {
                    SetupCard(
                        canShow = canShow,
                        notificationsAllowed = notificationsAllowed,
                        onAllowOverlays = { context.startActivity(OverlaySdk.permissionIntent(context)) },
                        onAllowNotifications = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                askForNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                    )
                }
            }
            demos(context, active.keys, canShow)
            item { SectionTitle("Control from code") }
            item { ControlCard(activeIds = active.keys, onScatter = { DemoActions.scatter(context) }) }
            item { SectionTitle("Behaviour") }
            item { BehaviourCard() }
            item { SectionTitle("Events") }
            item { EventsCard() }
            item { Footer() }
        }
    }
}

private fun LazyListScope.demos(context: Context, active: Set<String>, canShow: Boolean) {
    item {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Try it", Modifier.weight(1f))
            // Overlays stay on top when the app opens another screen; a blank one shows them best.
            FilledTonalButton(
                onClick = { context.startActivity(Intent(context, BlankScreenActivity::class.java)) },
                modifier = Modifier.testTag("open_blank"),
            ) { Text("Blank screen") }
        }
    }
    item {
        val shown = ChatHeads.ids.any { it in active }
        DemoCard(chatHeads, shown, canShow, { if (shown) ChatHeads.hideAll() else ChatHeads.showAll(context) }) {
            TextButton(onClick = ChatHeads::newMessage) { Text("New message") }
        }
    }
    item {
        val shown = LiveScore.ID in active
        DemoCard(liveScore, shown, canShow, { if (shown) LiveScore.hide() else LiveScore.show(context) })
    }
    item {
        val shown = InlineOverlays.STOPWATCH_ID in active
        DemoCard(stopwatch, shown, canShow, {
            if (shown) OverlaySdk.hide(InlineOverlays.STOPWATCH_ID) else InlineOverlays.showStopwatch(context)
        })
    }
    item {
        val shown = IncomingCall.ID in active
        DemoCard(incomingCall, shown, canShow, {
            if (shown) OverlaySdk.hide(IncomingCall.ID) else IncomingCall.show(context)
        })
    }
    item {
        val shown = InlineOverlays.PLAYER_ID in active
        DemoCard(miniPlayer, shown, canShow, {
            if (shown) OverlaySdk.hide(InlineOverlays.PLAYER_ID) else InlineOverlays.showPlayer(context)
        })
    }
}

private fun Context.notificationsAllowed(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED

@Composable
private fun Header() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(52.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Layers, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column {
            Text("JetOverlay", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text(
                "Compose windows that float over any app",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 10.dp, start = 4.dp),
    )
}

@Composable
private fun DemoCard(
    demo: Demo,
    shown: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.fillMaxWidth().animateContentSize(),
    ) {
        Column(Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .background(demo.tint.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(demo.icon, contentDescription = null, tint = demo.tint)
                }
                Spacer(Modifier.width(14.dp))
                Text(demo.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                val tag = Modifier.testTag("toggle_${demo.tag}")
                if (shown) {
                    OutlinedButton(onClick = onToggle, modifier = tag) { Text("Hide") }
                } else {
                    Button(onClick = onToggle, enabled = enabled, modifier = tag) { Text("Show") }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = demo.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AnimatedVisibility(shown) { Row(Modifier.padding(top = 4.dp)) { extra() } }
        }
    }
}

@Composable
private fun Footer() {
    Text(
        text = "github.com/YazanAesmael/JetOverlay",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    )
}
