package com.mohamedsaad.eldeeb.engine

/** Rolling window of total-speed samples for the graph. */
class SpeedMeter(private val capacity: Int = 90) {
    private val samples = ArrayDeque<Long>(capacity)

    fun add(bytesPerSecond: Long) {
        if (samples.size >= capacity) samples.removeFirst()
        samples.addLast(bytesPerSecond.coerceAtLeast(0L))
    }

    fun series(): List<Long> = samples.toList()

    fun peak(): Long = samples.maxOrNull() ?: 0L

    fun clear() = samples.clear()
}
