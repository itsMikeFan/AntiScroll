package io.github.itsmikefan.antiscroll.core

/**
 * Decides when blocking looks wrong and must pause itself, so a bad rule never locks the user
 * out of Instagram: [bounces] bounces within [windowMs], or a safe screen (profile, Messages)
 * recognised within [safeAfterMs] of a bounce. Not thread-safe: call from one thread.
 */
class CircuitBreaker(
    private val clock: () -> Long,
    private val bounces: Int = 3,
    private val windowMs: Long = 20_000,
    private val safeAfterMs: Long = 2_000,
) {
    private val times = ArrayDeque<Long>()

    /** Call before acting on a block. True means: don't act, trip instead. */
    fun onBounce(): Boolean {
        val now = clock()
        while (times.isNotEmpty() && now - times.first() > windowMs) times.removeFirst()
        times.addLast(now)
        return (times.size >= bounces).also { if (it) times.clear() }
    }

    /** Call when a safe screen is recognised. True means: the last bounce was wrong, trip. */
    fun onSafeScreen(): Boolean =
        (times.isNotEmpty() && clock() - times.last() < safeAfterMs).also { if (it) times.clear() }

    /** Milliseconds since the last bounce, or null if none is remembered. */
    fun sinceLastBounce(): Long? = times.lastOrNull()?.let { clock() - it }
}
