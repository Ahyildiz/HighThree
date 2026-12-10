package edu.itu.softsensors.highthree.camera

/** Picks the AE target fps range (pure Kotlin, ranges as lower to upper pairs). */
object FpsRangePicker {
    /**
     * Prefer a fixed [target]-[target] range; otherwise the range whose upper bound is closest to [target] (not above
     * it if possible) with the highest lower bound, so a dim room cannot drop the frame rate further than needed.
     */
    fun pick(available: List<Pair<Int, Int>>, target: Int = 30): Pair<Int, Int>? {
        if (available.isEmpty()) return null
        available.firstOrNull { it.first == target && it.second == target }?.let { return it }
        val notAbove = available.filter { it.second <= target }
        val pool = notAbove.ifEmpty { available }
        val bestUpper = if (notAbove.isNotEmpty()) pool.maxOf { it.second } else pool.minOf { it.second }
        return pool.filter { it.second == bestUpper }.maxBy { it.first }
    }
}
