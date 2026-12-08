package com.yazan.jetoverlay.internal

import org.junit.Assert.assertEquals
import org.junit.Test

class DragTrackerTest {

    @Test
    fun theWindowMovesByExactlyWhatTheFingerMoved() {
        val tracker = DragTracker(startX = 100, startY = 900, downRawX = 340.5f, downRawY = 1200f)

        assertEquals(PixelPosition(300, 600), tracker.positionFor(540.5f, 900f))
    }

    @Test
    fun manySmallMovesDoNotDrift() {
        // 30 moves of (6.67, -10) px, the way the device test drags. Adding each move truncated to whole pixels
        // ends 20 px short in x; the tracker lands on the finger.
        val tracker = DragTracker(startX = 100, startY = 900, downRawX = 0f, downRawY = 0f)
        var position = PixelPosition(100, 900)
        for (i in 1..30) position = tracker.positionFor(rawX = 200f * i / 30, rawY = -300f * i / 30)

        assertEquals(PixelPosition(300, 600), position)
    }

    @Test
    fun theTouchSlopIsNotLost() {
        // A drag is only recognised after the finger has moved a little; that first distance still counts.
        val tracker = DragTracker(startX = 0, startY = 0, downRawX = 500f, downRawY = 500f)

        assertEquals(PixelPosition(21, 0), tracker.positionFor(521f, 500f))
    }

    @Test
    fun fractionalFingerPositionsRoundToTheNearestPixel() {
        val tracker = DragTracker(startX = 10, startY = 10, downRawX = 0f, downRawY = 0f)

        assertEquals(PixelPosition(11, 9), tracker.positionFor(0.6f, -0.6f))
        assertEquals(PixelPosition(10, 10), tracker.positionFor(0.4f, -0.4f))
    }
}
