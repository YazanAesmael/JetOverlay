package com.yazan.jetoverlay.internal

/**
 * What to do when a new overlay would go over [OverlayRegistry.maxOverlays].
 */
internal enum class OverflowPolicy {
    /** Keep the current overlays and refuse the new one. */
    REJECT,

    /** Remove the oldest overlays to make room for the new one. */
    EVICT_OLDEST,
}

/**
 * What a registry operation did.
 */
internal sealed interface RegistryChange {
    /** A new id was added. */
    data object Added : RegistryChange

    /** A new id was added after removing [evictedIds] (oldest first) to stay within the limit. */
    data class AddedEvicting(val evictedIds: List<String>) : RegistryChange

    /** An existing id got a new entry; it keeps its place in the order. */
    data object Replaced : RegistryChange

    /** An existing id's entry was transformed. */
    data object Updated : RegistryChange

    /** An id was removed. */
    data object Removed : RegistryChange

    /** The id is not in the registry; nothing changed. */
    data object NotFound : RegistryChange

    /** The limit was reached and the policy is [OverflowPolicy.REJECT]; nothing changed. */
    data object Rejected : RegistryChange
}

/**
 * The result of a registry operation: the new [state] and the [change] that produced it.
 * When nothing changed, [state] is the same instance that was passed in.
 */
internal data class RegistryTransition<T>(
    val state: Map<String, T>,
    val change: RegistryChange,
)

/**
 * The window work needed to bring the live windows in line with the requested overlays.
 *
 * @property removed Ids whose windows must be removed, in the order the live windows were created.
 * @property added Ids whose windows must be created, with their entries, in the order they were requested.
 * @property updated Ids whose windows stay but whose entry changed, with the new entries, in the order requested.
 */
internal data class OverlayDiff<T>(
    val removed: List<String>,
    val added: Map<String, T>,
    val updated: Map<String, T>,
) {
    val isEmpty: Boolean get() = removed.isEmpty() && added.isEmpty() && updated.isEmpty()
}

/**
 * Pure state transitions for the active overlays, keyed by overlay id.
 *
 * The state is an insertion-ordered map: the first entry is the oldest overlay. Showing an id that is already
 * present replaces its entry and keeps its place. Functions never mutate their input and always return either the
 * same instance (no change) or a new map, so they are safe inside `MutableStateFlow.update {}`, which may retry.
 *
 * Free of Android and Compose types so it can be unit tested on the JVM.
 *
 * @param maxOverlays The most overlays allowed at once. Must be at least 1.
 * @param overflowPolicy What [show] does when a new id would go over [maxOverlays].
 */
internal class OverlayRegistry<T>(
    val maxOverlays: Int = UNLIMITED,
    val overflowPolicy: OverflowPolicy = OverflowPolicy.REJECT,
) {
    init {
        require(maxOverlays >= 1) { "maxOverlays must be >= 1, was $maxOverlays" }
    }

    /** Adds [id] with [entry], or replaces the entry if [id] is already present. */
    fun show(state: Map<String, T>, id: String, entry: T): RegistryTransition<T> {
        if (id in state) {
            val next = LinkedHashMap(state).apply { put(id, entry) }
            return RegistryTransition(next, RegistryChange.Replaced)
        }
        if (state.size < maxOverlays) {
            val next = LinkedHashMap(state).apply { put(id, entry) }
            return RegistryTransition(next, RegistryChange.Added)
        }
        return when (overflowPolicy) {
            OverflowPolicy.REJECT -> RegistryTransition(state, RegistryChange.Rejected)
            OverflowPolicy.EVICT_OLDEST -> {
                val evictCount = state.size - maxOverlays + 1
                val evicted = state.keys.take(evictCount)
                val next = LinkedHashMap<String, T>(state.size)
                state.forEach { (key, value) -> if (key !in evicted) next[key] = value }
                next[id] = entry
                RegistryTransition(next, RegistryChange.AddedEvicting(evicted))
            }
        }
    }

    /** Replaces the entry of an existing [id] with `transform(entry)`. Unknown ids are left alone. */
    fun update(state: Map<String, T>, id: String, transform: (T) -> T): RegistryTransition<T> {
        if (id !in state) return RegistryTransition(state, RegistryChange.NotFound)
        @Suppress("UNCHECKED_CAST") // id is present, so the stored value is a T (which may itself be nullable)
        val current = state[id] as T
        val next = LinkedHashMap(state).apply { put(id, transform(current)) }
        return RegistryTransition(next, RegistryChange.Updated)
    }

    /** Removes [id]. Unknown ids are left alone. */
    fun hide(state: Map<String, T>, id: String): RegistryTransition<T> {
        if (id !in state) return RegistryTransition(state, RegistryChange.NotFound)
        val next = LinkedHashMap(state).apply { remove(id) }
        return RegistryTransition(next, RegistryChange.Removed)
    }

    companion object {
        /** No limit on the number of overlays. */
        const val UNLIMITED: Int = Int.MAX_VALUE

        /**
         * Works out which windows to remove, create or update so that the [live] windows (with the entries they
         * show) match the [requested] overlays. Entries are compared with `equals`. Removals keep the order of
         * [live]; additions and updates keep the order of [requested].
         */
        fun <T> diff(live: Map<String, T>, requested: Map<String, T>): OverlayDiff<T> {
            val removed = live.keys.filter { it !in requested }
            val added = LinkedHashMap<String, T>()
            val updated = LinkedHashMap<String, T>()
            requested.forEach { (id, entry) ->
                when {
                    id !in live -> added[id] = entry
                    live[id] != entry -> updated[id] = entry
                }
            }
            return OverlayDiff(removed, added, updated)
        }
    }
}
