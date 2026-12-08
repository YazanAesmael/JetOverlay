package com.yazan.jetoverlay.internal

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class OverlayRegistryTest {

    private val registry = OverlayRegistry<String>()
    private val empty = emptyMap<String, String>()

    @Test
    fun showAddsInOrder() {
        val a = registry.show(empty, "a", "A1")
        val b = registry.show(a.state, "b", "B1")

        assertEquals(RegistryChange.Added, a.change)
        assertEquals(RegistryChange.Added, b.change)
        assertEquals(listOf("a" to "A1", "b" to "B1"), b.state.toList())
    }

    @Test
    fun showingADuplicateIdReplacesItsEntryAndKeepsItsPlace() {
        val state = registry.show(registry.show(registry.show(empty, "a", "A1").state, "b", "B1").state, "c", "C1").state

        val result = registry.show(state, "a", "A2")

        assertEquals(RegistryChange.Replaced, result.change)
        assertEquals(listOf("a" to "A2", "b" to "B1", "c" to "C1"), result.state.toList())
    }

    @Test
    fun showingADuplicateWithTheSameEntryGivesAnEqualState() {
        // MutableStateFlow only emits when the new value is not equal to the old one.
        val state = registry.show(empty, "a", "A1").state

        val result = registry.show(state, "a", "A1")

        assertEquals(RegistryChange.Replaced, result.change)
        assertEquals(state, result.state)
    }

    @Test
    fun hideRemovesTheId() {
        val state = registry.show(registry.show(empty, "a", "A1").state, "b", "B1").state

        val result = registry.hide(state, "a")

        assertEquals(RegistryChange.Removed, result.change)
        assertEquals(listOf("b" to "B1"), result.state.toList())
    }

    @Test
    fun hidingAnUnknownIdChangesNothing() {
        val state = registry.show(empty, "a", "A1").state

        val result = registry.hide(state, "missing")

        assertEquals(RegistryChange.NotFound, result.change)
        assertSame(state, result.state)
    }

    @Test
    fun hidingFromAnEmptyRegistryChangesNothing() {
        val result = registry.hide(empty, "a")

        assertEquals(RegistryChange.NotFound, result.change)
        assertSame(empty, result.state)
    }

    @Test
    fun updateTransformsAnExistingEntryInPlace() {
        val state = registry.show(registry.show(empty, "a", "A1").state, "b", "B1").state

        val result = registry.update(state, "a") { "$it+" }

        assertEquals(RegistryChange.Updated, result.change)
        assertEquals(listOf("a" to "A1+", "b" to "B1"), result.state.toList())
    }

    @Test
    fun updatingAnUnknownIdChangesNothingAndDoesNotCallTheTransform() {
        val state = registry.show(empty, "a", "A1").state

        val result = registry.update(state, "missing") { error("must not be called") }

        assertEquals(RegistryChange.NotFound, result.change)
        assertSame(state, result.state)
    }

    @Test
    fun updateWorksWithNullableEntries() {
        val nullable = OverlayRegistry<String?>()
        val state = nullable.show(emptyMap(), "a", null).state

        val result = nullable.update(state, "a") { it ?: "filled" }

        assertEquals(RegistryChange.Updated, result.change)
        assertEquals(mapOf("a" to "filled"), result.state)
    }

    @Test
    fun operationsNeverMutateTheirInput() {
        val input = LinkedHashMap(mapOf("a" to "A1", "b" to "B1"))
        val snapshot = input.toList()
        val limited = OverlayRegistry<String>(maxOverlays = 2, overflowPolicy = OverflowPolicy.EVICT_OLDEST)

        val results = listOf(
            registry.show(input, "c", "C1"),
            registry.show(input, "a", "A2"),
            registry.hide(input, "a"),
            registry.update(input, "b") { "B2" },
            limited.show(input, "c", "C1"),
        )

        assertEquals(snapshot, input.toList())
        results.forEach { assertNotSame(input, it.state) }
    }

    @Test
    fun sameInputGivesTheSameResult() {
        // MutableStateFlow.update may run its function more than once; the result must not depend on that.
        val state = registry.show(empty, "a", "A1").state

        assertEquals(registry.show(state, "b", "B1"), registry.show(state, "b", "B1"))
        assertEquals(registry.hide(state, "a"), registry.hide(state, "a"))
    }

    @Test
    fun limitWithRejectKeepsTheCurrentOverlays() {
        val limited = OverlayRegistry<String>(maxOverlays = 2, overflowPolicy = OverflowPolicy.REJECT)
        val state = limited.show(limited.show(empty, "a", "A1").state, "b", "B1").state

        val result = limited.show(state, "c", "C1")

        assertEquals(RegistryChange.Rejected, result.change)
        assertSame(state, result.state)
    }

    @Test
    fun limitStillAllowsReplacingAnExistingId() {
        val limited = OverlayRegistry<String>(maxOverlays = 2)
        val state = limited.show(limited.show(empty, "a", "A1").state, "b", "B1").state

        val result = limited.show(state, "a", "A2")

        assertEquals(RegistryChange.Replaced, result.change)
        assertEquals(listOf("a" to "A2", "b" to "B1"), result.state.toList())
    }

    @Test
    fun limitWithEvictOldestRemovesTheOldestFirst() {
        val limited = OverlayRegistry<String>(maxOverlays = 2, overflowPolicy = OverflowPolicy.EVICT_OLDEST)
        val state = limited.show(limited.show(empty, "a", "A1").state, "b", "B1").state

        val result = limited.show(state, "c", "C1")

        assertEquals(RegistryChange.AddedEvicting(listOf("a")), result.change)
        assertEquals(listOf("b" to "B1", "c" to "C1"), result.state.toList())
    }

    @Test
    fun evictOldestCountsAReplacedIdByItsFirstShow() {
        val limited = OverlayRegistry<String>(maxOverlays = 2, overflowPolicy = OverflowPolicy.EVICT_OLDEST)
        var state = limited.show(limited.show(empty, "a", "A1").state, "b", "B1").state
        state = limited.show(state, "a", "A2").state // re-showing "a" does not make it newer

        val result = limited.show(state, "c", "C1")

        assertEquals(RegistryChange.AddedEvicting(listOf("a")), result.change)
    }

    @Test
    fun evictOldestBringsAnOversizedStateBackWithinTheLimit() {
        val limited = OverlayRegistry<String>(maxOverlays = 2, overflowPolicy = OverflowPolicy.EVICT_OLDEST)
        val oversized = linkedMapOf("a" to "A", "b" to "B", "c" to "C", "d" to "D")

        val result = limited.show(oversized, "e", "E")

        assertEquals(RegistryChange.AddedEvicting(listOf("a", "b", "c")), result.change)
        assertEquals(listOf("d" to "D", "e" to "E"), result.state.toList())
    }

    @Test
    fun limitOfOneSwapsTheOverlay() {
        val single = OverlayRegistry<String>(maxOverlays = 1, overflowPolicy = OverflowPolicy.EVICT_OLDEST)
        val state = single.show(empty, "a", "A1").state

        val result = single.show(state, "b", "B1")

        assertEquals(mapOf("b" to "B1"), result.state)
    }

    @Test(expected = IllegalArgumentException::class)
    fun limitBelowOneIsRejected() {
        OverlayRegistry<String>(maxOverlays = 0)
    }

    @Test
    fun diffListsRemovalsInLiveOrderAndAdditionsInRequestedOrder() {
        val live = linkedMapOf("a" to "A", "b" to "B", "c" to "C")
        val requested = linkedMapOf("e" to "E", "b" to "B", "d" to "D")

        val diff = OverlayRegistry.diff(live, requested)

        assertEquals(listOf("a", "c"), diff.removed)
        assertEquals(listOf("e" to "E", "d" to "D"), diff.added.toList())
        assertTrue(diff.updated.isEmpty())
    }

    @Test
    fun diffIsEmptyWhenLiveWindowsMatchTheRequest() {
        val diff = OverlayRegistry.diff(mapOf("a" to "A", "b" to "B"), mapOf("b" to "B", "a" to "A"))

        assertTrue(diff.isEmpty)
    }

    @Test
    fun diffReportsLiveOverlaysWhoseEntryChanged() {
        val live = linkedMapOf("a" to "A1", "b" to "B1", "c" to "C1")
        val requested = linkedMapOf("a" to "A1", "b" to "B2", "c" to "C2")

        val diff = OverlayRegistry.diff(live, requested)

        assertEquals(listOf("b" to "B2", "c" to "C2"), diff.updated.toList())
        assertTrue(diff.removed.isEmpty())
        assertTrue(diff.added.isEmpty())
        assertFalse(diff.isEmpty)
    }

    @Test
    fun diffComparesEntriesByEquality() {
        val diff = OverlayRegistry.diff(mapOf("a" to listOf(1, 2)), mapOf("a" to listOf(1, 2)))

        assertTrue(diff.isEmpty)
    }

    @Test
    fun diffFromNothingAddsEverythingAndToNothingRemovesEverything() {
        assertEquals(listOf("a", "b"), OverlayRegistry.diff(emptyMap(), linkedMapOf("a" to 1, "b" to 2)).added.keys.toList())
        assertEquals(listOf("a", "b"), OverlayRegistry.diff(linkedMapOf("a" to 1, "b" to 2), emptyMap()).removed)
    }

    @Test
    fun randomShowAndHideSequencesMatchASimpleModel() {
        val random = Random(seed = 20261208)
        val ids = listOf("a", "b", "c", "d", "e")
        var state: Map<String, Int> = emptyMap()
        val model = LinkedHashMap<String, Int>()
        val intRegistry = OverlayRegistry<Int>()

        repeat(5_000) { step ->
            val id = ids.random(random)
            if (random.nextBoolean()) {
                state = intRegistry.show(state, id, step).state
                model[id] = step
            } else {
                state = intRegistry.hide(state, id).state
                model.remove(id)
            }
            assertEquals("step $step", model.toList(), state.toList())
        }
    }

    /**
     * The service collects a StateFlow, which drops intermediate values when updates come faster than the
     * collector runs. Applying the diff to whatever value arrives must still end with exactly the requested windows.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun rapidChangesSeenThroughAConflatedFlowEndWithTheRequestedWindows() = runTest {
        val intRegistry = OverlayRegistry<Int>()
        val requested = MutableStateFlow<Map<String, Int>>(emptyMap())
        val liveWindows = LinkedHashMap<String, Int>()
        var addCount = 0
        var removeCount = 0
        var collected = 0

        val collector = launch {
            requested.collect { overlays ->
                collected++
                val diff = OverlayRegistry.diff(liveWindows.toMap(), overlays)
                diff.removed.forEach { assertTrue(liveWindows.remove(it) != null); removeCount++ }
                diff.updated.forEach { (id, entry) -> assertTrue(liveWindows.put(id, entry) != null) }
                diff.added.forEach { (id, entry) -> assertTrue(liveWindows.put(id, entry) == null); addCount++ }
            }
        }
        runCurrent()

        val random = Random(seed = 7)
        repeat(2_000) { step ->
            val id = "overlay-${random.nextInt(8)}"
            val hide = random.nextInt(3) == 0
            requested.update { current ->
                if (hide) intRegistry.hide(current, id).state else intRegistry.show(current, id, step).state
            }
            // Let the collector run only now and then, so most values are conflated away.
            if (step % 97 == 0) runCurrent()
        }
        runCurrent()

        assertEquals(requested.value, liveWindows)
        assertTrue("the flow must have dropped values, collected=$collected", collected < 2_000)
        assertTrue("windows must have been added and removed", addCount > 0 && removeCount > 0)
        collector.cancel()
    }

    @Test
    fun showThenHideBeforeTheCollectorRunsLeavesNoWindowWork() {
        val live = emptyMap<String, String>()
        val afterShow = registry.show(empty, "a", "A1").state
        val afterHide = registry.hide(afterShow, "a").state

        assertTrue(OverlayRegistry.diff(live, afterHide).isEmpty)
    }
}
