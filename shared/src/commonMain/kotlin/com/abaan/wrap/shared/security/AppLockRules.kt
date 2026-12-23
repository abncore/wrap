package com.abaan.wrap.shared.security

/**
 * When the app lock asks again. Times are the phone's elapsed-since-boot clock in milliseconds, which
 * keeps counting while the app is closed and starts again from zero after a reboot.
 */
object AppLockRules {
    /** Coming back within this long after leaving the app doesn't ask again. */
    const val GRACE_PERIOD_MS = 30_000L

    /**
     * Whether the screen should open locked when Android recreates it (after rotating, or after it
     * closed the app in the background). [unlockedAt] is when the screen was last saved while
     * unlocked, or null if it was locked. Only a quick recreate, like a rotation, stays unlocked.
     */
    fun startsLocked(lockEnabled: Boolean, unlockedAt: Long?, now: Long): Boolean {
        if (!lockEnabled) return false
        if (unlockedAt == null) return true
        return awayTooLong(unlockedAt, now)
    }

    /** Whether to lock again when returning to the app, having left it at [leftAt] (0 = never left). */
    fun locksOnReturn(lockEnabled: Boolean, leftAt: Long, now: Long): Boolean =
        lockEnabled && leftAt > 0 && awayTooLong(leftAt, now)

    // A time "in the future" means the phone restarted since, which also counts as too long.
    private fun awayTooLong(since: Long, now: Long): Boolean = now < since || now - since > GRACE_PERIOD_MS
}
