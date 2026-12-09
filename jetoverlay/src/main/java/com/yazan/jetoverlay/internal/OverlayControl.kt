package com.yazan.jetoverlay.internal

import androidx.compose.runtime.Composable
import com.yazan.jetoverlay.api.OverlayPosition

/**
 * The payload of an overlay shown with inline content: the service renders [content] instead of calling the content
 * factory. A new instance for every show, so showing the id again recomposes with the new content.
 */
internal class InlineContent(val content: @Composable () -> Unit)

/** What the SDK asks of the running service's windows. Called on the main thread. */
internal interface OverlayWindowController {
    /**
     * Moves the window of overlay [id] to ([x], [y]) in window coordinates, kept on screen as the position config
     * says. Returns false if the overlay has no window yet.
     */
    fun moveTo(id: String, x: Int, y: Int, animated: Boolean): Boolean

    /** Where the window of overlay [id] is, or null if it has no window yet. */
    fun position(id: String): OverlayPosition?
}
