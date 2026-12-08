package com.yazan.jetoverlay

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class DemoLayoutTest {

    @Test
    fun firstSlotIsToTheRightOfTheCentre() {
        assertEquals(540 + 341 - 131 to 1212 - 131, circleSlot(0, 6, 540, 1212, radius = 341, halfSize = 131))
    }

    @Test
    fun oppositeSlotIsToTheLeftOfTheCentre() {
        val (x, y) = circleSlot(3, 6, 540, 1212, radius = 341, halfSize = 131)

        assertEquals(540 - 341 - 131, x)
        assertEquals(1212 - 131, y)
    }

    @Test
    fun everySlotCentreSitsOnTheCircleAndNoTwoShareAPlace() {
        val slots = options.indices.map { circleSlot(it, options.size, 540, 1212, radius = 341, halfSize = 131) }

        assertEquals(slots.size, slots.toSet().size)
        slots.forEach { (x, y) ->
            val distance = hypot((x + 131 - 540).toDouble(), (y + 131 - 1212).toDouble())
            assertEquals(341.0, distance, 1.5) // truncation to whole pixels
        }
    }

    @Test
    fun optionIdsAreUnique() {
        assertEquals(options.size, options.map { it.id }.toSet().size)
        assertTrue(options.none { it.id.isBlank() })
    }

    @Test
    fun colourSurvivesTheRoundTripThroughThePayload() {
        // The demo passes each colour to its overlay as a Long payload and turns it back into a Color.
        options.forEach { option ->
            val payload: Any = option.color.value.toLong()
            val restored = (payload as? Long)?.let { Color(it.toULong()) }

            assertEquals(option.name, option.color, restored)
        }
    }
}
