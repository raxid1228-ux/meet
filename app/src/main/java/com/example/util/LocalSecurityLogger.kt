package com.example.util

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Structured local logger writing sanitized JSONL events strictly to app-private filesDir/logs/.
 * Zero telemetry, zero network transmission, and automatic PII/secret redaction.
 */
object LocalSecurityLogger {
    private const val LOG_DIR = "logs"
    private const val LOG_FILE = "zerek_yighin.log"
    private const val MAX_LOG_BYTES = 1_048_576L

    private val emailRegex = Regex("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}")
    private val secretRegex = Regex(
        "(token|key|secret|password|authorization|bearer)\\s*[:=]\\s*\\S+",
        RegexOption.IGNORE_CASE
    )

    fun sanitize(raw: String): String {
        return raw
            .replace(emailRegex, "[EMAIL_REDACTED]")
            .replace(secretRegex) { match ->
                val label = match.groupValues.getOrNull(1) ?: "secret"
                "$label=[REDACTED]"
            }
            .take(500)
    }

    private fun escapeJson(value: String): String {
        val sb = StringBuilder(value.length + 8)
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    @Synchronized
    fun logEvent(
        context: Context,
        level: String,
        tag: String,
        message: String
    ) {
        val dir = File(context.applicationContext.filesDir, LOG_DIR)
        writeSanitizedEntry(dir, level, tag, message)
    }

    fun w(context: Context, tag: String, message: String) {
        logEvent(context, "WARN", tag, message)
    }

    fun e(context: Context, tag: String, message: String, error: Throwable? = null) {
        val full = if (error != null) "$message: ${error.message ?: error.javaClass.simpleName}" else message
        logEvent(context, "ERROR", tag, full)
    }

    @Synchronized
    fun writeSanitizedEntry(
        dir: File,
        level: String,
        tag: String,
        message: String
    ) {
        try {
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, LOG_FILE)
            if (file.exists() && file.length() > MAX_LOG_BYTES) {
                val backup = File(dir, "$LOG_FILE.1")
                if (backup.exists()) backup.delete()
                file.renameTo(backup)
            }
            val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
            val safeLevel = escapeJson(sanitize(level))
            val safeTag = escapeJson(sanitize(tag))
            val safeMsg = escapeJson(sanitize(message))
            val entry = """{"ts":"$timestamp","level":"$safeLevel","tag":"$safeTag","msg":"$safeMsg"}"""
            file.appendText("$entry\n")
        } catch (_: Exception) {
            // Never crash the app due to logging I/O issues
        }
    }
}
