package com.yazan.jetoverlay.service

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import com.yazan.jetoverlay.api.OverlaySdk

/** The moments of a drag that give haptic feedback. */
internal enum class HapticMoment { DRAG_START, OVER_TARGET, LEFT_TARGET, DROPPED, DISMISSED }

/**
 * Haptic feedback for a drag moment, when OverlayDismissConfig.haptics is on. Uses the view's feedback, so it follows
 * the user's settings and needs no permission; devices without a vibrator ignore it.
 */
internal fun View.overlayHaptic(moment: HapticMoment) {
    if (!OverlaySdk.dismissConfig.haptics) return
    val sdk = Build.VERSION.SDK_INT
    val constant = when (moment) {
        HapticMoment.DRAG_START ->
            if (sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.DRAG_START
            else HapticFeedbackConstants.LONG_PRESS
        HapticMoment.OVER_TARGET ->
            if (sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
            else HapticFeedbackConstants.VIRTUAL_KEY
        HapticMoment.LEFT_TARGET ->
            if (sdk >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) HapticFeedbackConstants.GESTURE_THRESHOLD_DEACTIVATE
            else return
        HapticMoment.DROPPED ->
            if (sdk >= Build.VERSION_CODES.R) HapticFeedbackConstants.GESTURE_END
            else HapticFeedbackConstants.KEYBOARD_TAP
        HapticMoment.DISMISSED ->
            if (sdk >= Build.VERSION_CODES.R) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.LONG_PRESS
    }
    performHapticFeedback(constant)
}
