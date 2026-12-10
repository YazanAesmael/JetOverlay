package com.yazan.jetoverlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DemoLogicTest {

    @Test
    fun theMatchRunsToFullTimeWithItsScriptedGoals() {
        var match = Match.kickOff
        val seen = mutableListOf(match)
        while (!match.finished) {
            match = match.next()
            seen += match
        }
        assertEquals(Match.FULL_TIME, match.minute)
        assertEquals(3, match.homeGoals)
        assertEquals(1, match.awayGoals)
        assertEquals("81' Goal, Harbor City", match.lastGoal)
        assertTrue(seen.zipWithNext().all { (a, b) -> b.minute > a.minute })
        assertEquals(match, match.next())
    }

    @Test
    fun eachGoalIsCountedOnce() {
        val match = generateSequence(Match.kickOff) { it.next() }.first { it.minute >= 40 }
        assertEquals(1, match.homeGoals)
        assertEquals(1, match.awayGoals)
        assertEquals("37' Goal, Northvale", match.lastGoal)
    }

    @Test
    fun initialsAreTheFirstLettersOfTheFirstTwoNames() {
        assertEquals("SR", Contact("Sam Rivera", emptyList(), 0).initials)
        assertEquals("M", Contact("Maya", emptyList(), 0).initials)
        assertEquals("AB", Contact("Ann  Beth Carter", emptyList(), 0).initials)
    }

    @Test
    fun elapsedTimeIsMinutesSecondsAndTenths() {
        assertEquals("00:00.0", formatElapsed(0))
        assertEquals("01:02.3", formatElapsed(62_345))
        assertEquals("10:00.9", formatElapsed(600_999))
    }

    @Test
    fun chatHeadIdsAreUnique() {
        assertEquals(ChatHeads.ids.size, ChatHeads.ids.toSet().size)
    }
}
