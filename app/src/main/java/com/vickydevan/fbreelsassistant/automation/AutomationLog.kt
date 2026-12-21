package com.vickydevan.fbreelsassistant.automation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** In-memory activity log shown in the UI. Bounded and thread safe. */
object AutomationLog {

    private const val MAX_LINES = 50
    private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss")

    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines.asStateFlow()

    fun info(message: String) = append("INFO", message)

    fun warn(message: String) = append("WARN", message)

    fun error(message: String) = append("ERROR", message)

    fun clear() {
        _lines.value = emptyList()
    }

    private fun append(level: String, message: String) {
        val line = "${LocalTime.now().format(TIME_FORMAT)} [$level] $message"
        _lines.update { current -> (current + line).takeLast(MAX_LINES) }
    }
}
