package com.yazan.jetoverlay.internal

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yazan.jetoverlay.R
import com.yazan.jetoverlay.api.OverlaySdk
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * An internal view that renders the "Trash Can" dismissal target. It follows how close the dragged overlay is
 * ([setProximity]): over the target it grows and takes the active colour; near it, the near colour if one is set.
 */
internal class DismissTargetView(context: Context) : OverlayViewWrapper(context) {

    private val proximity = MutableStateFlow(DismissProximity.NONE)

    init {
        setContent {
            // The app's current languages, also after a change while the target exists.
            InAppLanguage {
                val current by proximity.collectAsStateWithLifecycle()
                // Read on every change, so a new initialize() applies to the colours without a new window.
                val config = OverlaySdk.dismissConfig
                val isHovering = current == DismissProximity.OVER

                // 1. Animation State
                val scale by animateFloatAsState(
                    targetValue = if (isHovering) 1.5f else 1f,
                    animationSpec = tween(300),
                    label = "scale"
                )

                val backgroundColor by animateColorAsState(
                    targetValue = dismissTargetColor(
                        current,
                        config.backgroundColor,
                        config.nearBackgroundColor,
                        config.activeBackgroundColor,
                    ),
                    animationSpec = tween(300),
                    label = "color"
                )

                // 2. The UI
                Box(
                    modifier = Modifier
                        .size(config.size)
                        .background(color = backgroundColor, shape = CircleShape)
                        .clip(CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        imageVector = config.icon ?: CloseGlyph,
                        contentDescription = stringResource(R.string.jetoverlay_dismiss_target),
                        colorFilter = ColorFilter.tint(config.iconColor),
                        modifier = Modifier
                            .padding(12.dp)
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                    )
                }
            }
        }
    }

    fun setProximity(value: DismissProximity) {
        proximity.value = value
    }
}
