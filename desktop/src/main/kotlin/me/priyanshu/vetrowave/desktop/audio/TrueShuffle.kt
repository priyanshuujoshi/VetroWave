package me.priyanshu.vetrowave.desktop.audio

import kotlin.random.Random

/**
 * True-shuffle playback order: visits every track in `0 until size` exactly once
 * per cycle before starting a new permutation, while keeping the currently active
 * track anchored at position 0 of the cycle when reshuffled.
 */
class ShuffleDeck(private val random: Random = Random.Default) {
    private var order: MutableList<Int> = mutableListOf()
    private var cursor: Int = 0

    val currentCycle: List<Int> get() = order.toList()

    /** Rebuilds the permutation anchored at [currentIndex] (placed at position 0). */
    fun reshuffle(size: Int, currentIndex: Int) {
        order.clear()
        cursor = 0
        if (size <= 0) return
        val clamped = currentIndex.coerceIn(0, size - 1)
        val remaining = (0 until size).filter { it != clamped }.shuffled(random)
        order.add(clamped)
        order.addAll(remaining)
    }

    /** Ensures the deck matches [size] without disturbing the current cycle unnecessarily. */
    fun ensureSize(size: Int, currentIndex: Int) {
        if (size <= 0) {
            order.clear()
            cursor = 0
            return
        }
        val expected = (0 until size).toSet()
        if (order.size != size || order.toSet() != expected) {
            reshuffle(size, currentIndex)
        } else {
            val pos = order.indexOf(currentIndex)
            if (pos >= 0) cursor = pos
        }
    }

    /**
     * Advances one step in the current cycle.
     *
     * Returns `null` when the end of the cycle is reached and [wrapCycle] is false
     * (so `Repeat = ALL` can start a fresh cycle cleanly).
     */
    fun next(size: Int, currentIndex: Int, wrapCycle: Boolean): Int? {
        if (size <= 0) return null
        ensureSize(size, currentIndex)
        val nextPos = cursor + 1
        if (nextPos < order.size) {
            cursor = nextPos
            return order[cursor]
        }
        if (!wrapCycle) return null
        val tail = order.lastOrNull()
        val fresh = (0 until size).shuffled(random).toMutableList()
        if (fresh.size > 1 && fresh.first() == tail) {
            val swap = fresh[1]
            fresh[1] = fresh[0]
            fresh[0] = swap
        }
        order = fresh
        cursor = 0
        return order.firstOrNull()
    }

    /** Moves back one track inside the active cycle, or null at the start of the cycle. */
    fun previous(size: Int, currentIndex: Int): Int? {
        if (size <= 0) return null
        ensureSize(size, currentIndex)
        return if (cursor > 0) {
            cursor -= 1
            order[cursor]
        } else {
            null
        }
    }
}
