package com.example.vpn

import android.os.Process
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Thread-safe singleton log collector exposing a live StateFlow<List<String>>
 * for the in-app diagnostics console. Mirrors entries to Android Logcat.
 */
object LogManager {
    private const val MAX_LINES = 500
    private val timeFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    @Volatile
    private var logcatJob: Job? = null

    @Volatile
    private var logcatProcess: java.lang.Process? = null

    fun info(tag: String, message: String) {
        Log.i(tag, message)
        append("INFO", tag, message)
    }

    fun warn(tag: String, message: String) {
        Log.w(tag, message)
        append("WARN", tag, message)
    }

    fun error(tag: String, message: String, throwable: Throwable? = null) {
        val fullMsg = if (throwable != null) {
            val real = throwable.unwrap()
            val detail = real.message?.trim()?.takeIf { it.isNotEmpty() }
                ?: real.stackTraceToString().take(240)
            Log.e(tag, "$message | ${real.javaClass.simpleName}: $detail", real)
            "$message | ${real.javaClass.simpleName}: $detail"
        } else {
            Log.e(tag, message)
            message
        }
        append("ERROR", tag, fullMsg)
    }

    fun raw(tag: String, message: String) {
        val clean = message.trim()
        if (clean.isEmpty()) return
        val level = when {
            isErrorLine(clean) -> "ERROR"
            clean.contains("warn", ignoreCase = true) -> "WARN"
            else -> "CORE"
        }
        append(level, tag, clean)
    }

    fun clear() {
        _logs.value = emptyList()
    }

    fun exportText(): String = _logs.value.joinToString("\n")

    fun isErrorLine(line: String): Boolean {
        return line.contains("[ERROR]", ignoreCase = true) ||
            line.contains("Exception", ignoreCase = true) ||
            line.contains("failed", ignoreCase = true) ||
            line.contains("fatal", ignoreCase = true) ||
            line.contains("panic", ignoreCase = true) ||
            line.contains("Ошибка", ignoreCase = true)
    }

    fun isWarningLine(line: String): Boolean {
        return line.contains("[WARN]", ignoreCase = true) ||
            line.contains("warning", ignoreCase = true)
    }

    /**
     * Captures GoLog / Xray output emitted by gomobile for this app's own PID.
     * Requires no extra permissions on Android 4.1+.
     */
    fun startLogcatCapture(scope: CoroutineScope) {
        stopLogcatCapture()
        val pid = Process.myPid()
        logcatJob = scope.launch(Dispatchers.IO) {
            runCatching {
                // Flush stale buffer first for current PID only
                runCatching {
                    ProcessBuilder("logcat", "-c", "--pid=$pid").start().waitFor()
                }
                val proc = ProcessBuilder(
                    "logcat",
                    "-v",
                    "brief",
                    "--pid=$pid",
                    "GoLog:V",
                    "Xray:V",
                    "libv2ray:V",
                    "*:S",
                ).redirectErrorStream(true).start()
                logcatProcess = proc

                BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                    while (isActive) {
                        val line = reader.readLine() ?: break
                        if (line.isBlank() || line.startsWith("---------")) continue
                        // Avoid echoing lines that our own LogManager already logged
                        if (line.contains("XrayEngineManager") || line.contains("PulseVpnService")) continue
                        raw("GoLog", line)
                    }
                }
            }.onFailure { err ->
                Log.w("LogManager", "Logcat capture stopped: ${err.message}")
            }
        }
    }

    fun stopLogcatCapture() {
        logcatJob?.cancel()
        logcatJob = null
        runCatching { logcatProcess?.destroy() }
        logcatProcess = null
    }

    private fun append(level: String, tag: String, message: String) {
        val ts = synchronized(timeFormat) { timeFormat.format(Date()) }
        val entry = "[$ts] [$level] [$tag] $message"
        _logs.update { current ->
            if (current.size >= MAX_LINES) {
                current.drop(current.size - MAX_LINES + 1) + entry
            } else {
                current + entry
            }
        }
    }
}
