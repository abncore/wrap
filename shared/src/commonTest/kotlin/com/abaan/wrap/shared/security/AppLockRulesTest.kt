package com.abaan.wrap.shared.security

import com.abaan.wrap.shared.security.AppLockRules.GRACE_PERIOD_MS
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AppLockRulesTest {
    private val now = 10_000_000L

    @Test
    fun neverLocksWhenTheLockIsOff() {
        assertFalse(AppLockRules.startsLocked(lockEnabled = false, unlockedAt = null, now = now))
        assertFalse(AppLockRules.locksOnReturn(lockEnabled = false, leftAt = 1, now = now))
    }

    @Test
    fun rotatingTheScreenStaysUnlocked() {
        assertFalse(AppLockRules.startsLocked(lockEnabled = true, unlockedAt = now - 500, now = now))
    }

    @Test
    fun reopeningAfterAndroidClosedTheAppAsksAgain() {
        // The bug: the saved "unlocked" state used to be trusted no matter how long ago it was saved.
        assertTrue(AppLockRules.startsLocked(lockEnabled = true, unlockedAt = now - 3 * 60 * 60 * 1000, now = now))
        assertTrue(AppLockRules.startsLocked(lockEnabled = true, unlockedAt = now - GRACE_PERIOD_MS - 1, now = now))
    }

    @Test
    fun aScreenSavedWhileLockedOpensLocked() {
        assertTrue(AppLockRules.startsLocked(lockEnabled = true, unlockedAt = null, now = now))
    }

    @Test
    fun aRestartedPhoneAsksAgain() {
        // After a reboot the elapsed clock starts from zero, so the saved time looks like the future.
        assertTrue(AppLockRules.startsLocked(lockEnabled = true, unlockedAt = now, now = 5_000))
        assertTrue(AppLockRules.locksOnReturn(lockEnabled = true, leftAt = now, now = 5_000))
    }

    @Test
    fun returningWithinTheGracePeriodDoesNotAsk() {
        assertFalse(AppLockRules.locksOnReturn(lockEnabled = true, leftAt = now - GRACE_PERIOD_MS, now = now))
        assertTrue(AppLockRules.locksOnReturn(lockEnabled = true, leftAt = now - GRACE_PERIOD_MS - 1, now = now))
        assertFalse(AppLockRules.locksOnReturn(lockEnabled = true, leftAt = 0, now = now))
    }
}
