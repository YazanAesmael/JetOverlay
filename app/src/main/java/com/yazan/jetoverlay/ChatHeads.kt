package com.yazan.jetoverlay

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yazan.jetoverlay.api.OverlayConfig
import com.yazan.jetoverlay.api.OverlaySdk
import com.yazan.jetoverlay.api.overlayAccessibility

/** A chat head's payload: who it is and how many messages are unread. */
data class Contact(val name: String, val colors: List<Long>, val unread: Int) {
    val initials: String get() = name.split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1) }
}

/** Three chat heads, drawn by the factory in [DemoSetup] from a [Contact] payload. */
object ChatHeads {
    private val contacts = listOf(
        Contact("Sam Rivera", listOf(0xFF6366F1, 0xFF8B5CF6), unread = 2),
        Contact("Maya Chen", listOf(0xFFF97316, 0xFFEC4899), unread = 1),
        Contact("Leo Park", listOf(0xFF14B8A6, 0xFF22C55E), unread = 3),
    )

    val ids = contacts.map { "chat_${it.name.substringBefore(' ').lowercase()}" }

    fun showAll(context: Context) {
        contacts.forEachIndexed { index, contact ->
            OverlaySdk.show(
                context = context,
                // Against the left edge, one above the other, clear of the buttons on the right of the demo screen.
                config = OverlayConfig(
                    id = ids[index],
                    initialX = 0,
                    initialY = context.px(190 + index * 84),
                    // A round shadow, drawn by the library around the round content; null when switched off.
                    shadow = DemoSetup.shadow(CircleShape),
                ),
                payload = contact,
            )
        }
    }

    fun hideAll() = ids.forEach(OverlaySdk::hide)

    /** One more unread message for the first chat head on screen: [OverlaySdk.update] recomposes it. */
    fun newMessage() {
        val id = ids.firstOrNull(OverlaySdk::isOverlayActive) ?: return
        val contact = OverlaySdk.activeOverlays.value[id]?.payload as? Contact ?: return
        OverlaySdk.update(id, contact.copy(unread = contact.unread + 1))
    }
}

/** A round avatar with an unread badge. Tapping it marks the messages as read. */
@Composable
fun ChatHead(modifier: Modifier, id: String, contact: Contact) {
    val markRead = { OverlaySdk.update(id, contact.copy(unread = 0)) }
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        entrance.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow))
    }
    val badge = remember { Animatable(1f) }
    LaunchedEffect(contact.unread) {
        if (contact.unread > 0) {
            badge.snapTo(1.35f)
            badge.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
    }

    Box(
        modifier = modifier
            .scale(entrance.value)
            .size(60.dp)
            .semantics {
                contentDescription = "Chat with ${contact.name}, ${contact.unread} unread"
            }
            // The factory's modifier already carries the overlay's actions; this adds the chat head's own.
            .overlayAccessibility(listOf(CustomAccessibilityAction("Mark as read") { markRead() }))
            .clickable { markRead() },
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .background(Brush.linearGradient(contact.colors.map { Color(it) }), CircleShape)
                .border(2.dp, Color.White.copy(alpha = 0.9f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(contact.initials, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        }
        if (contact.unread > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .scale(badge.value)
                    .size(24.dp)
                    .background(Color(0xFFEF4444), CircleShape)
                    .border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("${contact.unread}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
