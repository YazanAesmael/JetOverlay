package com.yazan.jetoverlay.api

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Configuration for the "Drag-to-Dismiss" functionality.
 *
 * @property deleteEnabled Whether a dismissal target appears at the bottom of the screen while an overlay is dragged;
 * dropping the overlay on it hides the overlay.
 * @property dragEnabled Whether overlays can be dragged. When false, no dismissal target is shown and your content
 * receives every touch.
 * @property icon Optional custom icon for the dismissal target. If null, a close (X) icon is used.
 * @property iconColor The color of the trash icon.
 * @property backgroundColor The background circle color of the dismissal target.
 * @property activeBackgroundColor The background circle color when the overlay is hovering over the target (ready to delete).
 * @property size The size of the dismissal target circle.
 * @property catchRadius A drop dismisses the overlay when the overlay's centre is closer than this to the centre of
 * the dismissal target.
 * @property feedbackRadius Closer than this to the target, the dragged overlay shrinks and fades as a warning. A value
 * smaller than [catchRadius] is treated as [catchRadius].
 * @property bottomMargin Gap between the dismissal target and the bottom of the screen's safe area (above the
 * navigation bar).
 */
public data class OverlayDismissConfig(
    val deleteEnabled: Boolean = true,
    val dragEnabled: Boolean = true,
    val icon: ImageVector? = null,
    val iconColor: Color = Color.White,
    val backgroundColor: Color = Color(0x80000000), // Semi-transparent black
    val activeBackgroundColor: Color = Color(0xFFE53935), // Red
    val size: Dp = 60.dp,
    val catchRadius: Dp = 88.dp,
    val feedbackRadius: Dp = 150.dp,
    val bottomMargin: Dp = 40.dp,
) {
    /** The constructor of 1.2.x, kept so code compiled against it keeps working. */
    @Deprecated("Kept for binary compatibility with 1.2.x.", level = DeprecationLevel.HIDDEN)
    public constructor(
        deleteEnabled: Boolean = true,
        dragEnabled: Boolean = true,
        icon: ImageVector? = null,
        iconColor: Color = Color.White,
        backgroundColor: Color = Color(0x80000000),
        activeBackgroundColor: Color = Color(0xFFE53935),
        size: Dp = 60.dp,
    ) : this(
        deleteEnabled = deleteEnabled,
        dragEnabled = dragEnabled,
        icon = icon,
        iconColor = iconColor,
        backgroundColor = backgroundColor,
        activeBackgroundColor = activeBackgroundColor,
        size = size,
        catchRadius = 88.dp,
    )

    /** The copy() of 1.2.x, kept so code compiled against it keeps working. */
    @Deprecated("Kept for binary compatibility with 1.2.x.", level = DeprecationLevel.HIDDEN)
    public fun copy(
        deleteEnabled: Boolean = this.deleteEnabled,
        dragEnabled: Boolean = this.dragEnabled,
        icon: ImageVector? = this.icon,
        iconColor: Color = this.iconColor,
        backgroundColor: Color = this.backgroundColor,
        activeBackgroundColor: Color = this.activeBackgroundColor,
        size: Dp = this.size,
    ): OverlayDismissConfig = copy(
        deleteEnabled = deleteEnabled,
        dragEnabled = dragEnabled,
        icon = icon,
        iconColor = iconColor,
        backgroundColor = backgroundColor,
        activeBackgroundColor = activeBackgroundColor,
        size = size,
        catchRadius = catchRadius,
    )
}
