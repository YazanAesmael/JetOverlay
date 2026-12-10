package com.yazan.jetoverlay.api

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics

/**
 * Makes this element the overlay's one stop for TalkBack and other accessibility services: it gets the overlay's
 * actions (Dismiss, Move left, Move right, Move up, Move down) together with your own [actions].
 *
 * Without it, the overlay's actions are on a node around your content. That works for content that is only text and
 * images, but an element users can tap, such as `Card(onClick = ...)` or `Modifier.clickable`, is a separate stop:
 * TalkBack would offer its click there and the overlay's actions on an unlabelled stop around it. Apply this modifier
 * to that element instead. Accessibility actions you set with `Modifier.semantics { customActions = ... }` inside an
 * overlay are not offered by TalkBack; pass them here.
 *
 * The modifier given to an [OverlayContentFactory] already includes it, so `Card(onClick = ..., modifier = modifier)`
 * needs nothing more; to add your own actions there, use `modifier.overlayAccessibility(actions)`. Outside an overlay
 * it only adds [actions].
 *
 * @param actions Your own accessibility actions, offered before the overlay's.
 */
public fun Modifier.overlayAccessibility(actions: List<CustomAccessibilityAction> = emptyList()): Modifier =
    composed {
        val scope = LocalOverlayAccessibility.current
        if (scope == null) {
            semantics(mergeDescendants = true) { if (actions.isNotEmpty()) customActions = actions }
        } else {
            val key = remember { Any() }
            DisposableEffect(scope, key) {
                scope.claim(key)
                onDispose { scope.release(key) }
            }
            SideEffect { scope.contribute(key, actions) }
            scope.observe()
            // Read when an accessibility service asks, so the newest actions of your content are offered.
            semantics(mergeDescendants = true) {
                val all = scope.actions()
                if (all.isNotEmpty()) customActions = all
            }
        }
    }

/**
 * The overlay's accessibility actions and the elements that carry them. While no element applies
 * [overlayAccessibility], the overlay's own node around the content offers the actions.
 */
internal class OverlayAccessibilityScope {

    /** Dismiss and Move, as the overlay offers them right now; empty when the overlay cannot be dragged. */
    var overlayActions: List<CustomAccessibilityAction> by mutableStateOf(emptyList())

    private val claims = mutableSetOf<Any>()
    private val contributions = LinkedHashMap<Any, List<CustomAccessibilityAction>>()

    /** Bumped when an element starts or stops carrying the actions, or its own actions' labels change. */
    private var version by mutableIntStateOf(0)

    /** Reads what the actions depend on, so a composition that calls it recomposes when they change. */
    fun observe() {
        version
        overlayActions
    }

    /** Whether an element in the content carries the actions. Read in composition. */
    val claimed: Boolean
        get() {
            observe()
            return claims.isNotEmpty()
        }

    fun claim(key: Any) {
        if (claims.add(key)) version++
    }

    fun release(key: Any) {
        val removed = claims.remove(key)
        if (contributions.remove(key) != null || removed) version++
    }

    /** Stores an element's own actions; only a change of their labels recomposes. */
    fun contribute(key: Any, actions: List<CustomAccessibilityAction>) {
        val before = contributions.put(key, actions)
        if (before?.map { it.label } != actions.map { it.label }) version++
    }

    /** Your own actions first, then the overlay's. */
    fun actions(): List<CustomAccessibilityAction> =
        contributions.values.flatten().distinctBy { it.label } + overlayActions
}

internal val LocalOverlayAccessibility = staticCompositionLocalOf<OverlayAccessibilityScope?> { null }
