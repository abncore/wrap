package com.abaan.wrap.shared.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Lets a form save only once: a second tap on Save while the first save is still running, or after
 * it worked, does nothing. Without it a quick double tap adds the same job or payment twice. If a
 * save fails, the next tap can try again. Use it from one thread (the screen's), like a ViewModel.
 */
class SaveOnce {
    private var running = false
    private var saved = false

    /** Starts [block] in [scope], or returns null if a save is running or already done. */
    fun launch(scope: CoroutineScope, block: suspend CoroutineScope.() -> Unit): Job? {
        if (running || saved) return null
        running = true
        return scope.launch {
            try {
                block()
                saved = true
            } finally {
                running = false
            }
        }
    }
}
