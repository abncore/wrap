package com.abaan.wrap.shared.data

import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class SaveOnceTest {
    @Test
    fun aDoubleTapSavesOnce() = runTest {
        val saveOnce = SaveOnce()
        var saves = 0
        val save: suspend CoroutineScope.() -> Unit = {
            delay(100) // the database write
            saves++
        }
        assertNotNull(saveOnce.launch(this, save))
        assertNull(saveOnce.launch(this, save)) // second tap while the first is running
        advanceUntilIdle()
        assertNull(saveOnce.launch(this, save)) // third tap after it worked, before the screen closes
        advanceUntilIdle()
        assertEquals(1, saves)
    }

    @Test
    fun aFailedSaveCanBeTriedAgain() = runTest {
        val saveOnce = SaveOnce()
        // A separate scope, so the failed save doesn't fail the test itself.
        val screen = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob() + CoroutineExceptionHandler { _, _ -> })
        var attempts = 0
        saveOnce.launch(screen) {
            attempts++
            error("disk full")
        }
        testScheduler.advanceUntilIdle()
        assertNotNull(saveOnce.launch(screen) { attempts++ })
        testScheduler.advanceUntilIdle()
        assertEquals(2, attempts)
    }
}
