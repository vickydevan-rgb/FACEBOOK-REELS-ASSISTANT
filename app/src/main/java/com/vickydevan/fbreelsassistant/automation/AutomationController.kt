package com.vickydevan.fbreelsassistant.automation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

enum class AutomationStatus { IDLE, RUNNING, PAUSED }

data class AutomationStats(
    val reelsProcessed: Int = 0,
    val likesGiven: Int = 0,
    val commentsSent: Int = 0,
)

/**
 * Single source of truth for the START / PAUSE / STOP state machine and the
 * activity counters. Shared between the UI and the accessibility service.
 *
 * A monotonically increasing [generation] token makes STOP deterministic: every
 * pending action compares its generation and aborts as soon as STOP happened.
 */
object AutomationController {

    private val _status = MutableStateFlow(AutomationStatus.IDLE)
    val status: StateFlow<AutomationStatus> = _status.asStateFlow()

    private val _stats = MutableStateFlow(AutomationStats())
    val stats: StateFlow<AutomationStats> = _stats.asStateFlow()

    private val generation = AtomicLong(0L)

    val currentGeneration: Long get() = generation.get()

    fun start() {
        when (_status.value) {
            AutomationStatus.IDLE -> {
                generation.incrementAndGet() // a brand new run
                _status.value = AutomationStatus.RUNNING
            }
            AutomationStatus.PAUSED -> _status.value = AutomationStatus.RUNNING
            AutomationStatus.RUNNING -> Unit
        }
    }

    fun pause() {
        if (_status.value == AutomationStatus.RUNNING) {
            _status.value = AutomationStatus.PAUSED
            AutomationLog.info("Automation Paused")
        }
    }

    fun stop() {
        generation.incrementAndGet()
        if (_status.value != AutomationStatus.IDLE) {
            _status.value = AutomationStatus.IDLE
            AutomationLog.info("Automation Stopped")
        }
    }

    /**
     * True while [generation] belongs to the active run. Paused runs are still
     * current; stopped or replaced runs are not.
     */
    fun isGenerationCurrent(runGeneration: Long): Boolean =
        generation.get() == runGeneration && _status.value != AutomationStatus.IDLE

    fun incrementReels() = _stats.update { it.copy(reelsProcessed = it.reelsProcessed + 1) }

    fun incrementLikes() = _stats.update { it.copy(likesGiven = it.likesGiven + 1) }

    fun incrementComments() = _stats.update { it.copy(commentsSent = it.commentsSent + 1) }

    fun resetStats() {
        _stats.value = AutomationStats()
    }

    /** Test hook; not used by production code. */
    fun resetForTesting() {
        generation.set(0L)
        _status.value = AutomationStatus.IDLE
        _stats.value = AutomationStats()
    }
}
