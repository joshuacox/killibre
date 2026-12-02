package com.killibre.app.domain

import com.killibre.app.data.AppOpsMode
import java.util.Locale

object AppOpsParser {

    const val OP_PLAY_AUDIO = "PLAY_AUDIO"
    const val OP_VIBRATE = "VIBRATE"
    const val OP_RECEIVE_SENSITIVE_NOTIFICATIONS = "RECEIVE_SENSITIVE_NOTIFICATIONS"

    private val packageRegex = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+$")

    fun isValidPackageName(pkg: String): Boolean {
        val trimmed = pkg.trim()
        return trimmed.length in 3..255 && packageRegex.matches(trimmed)
    }

    fun parseAppOpsOutput(output: String, opName: String = OP_PLAY_AUDIO): AppOpsMode {
        val trimmed = output.trim()
        if (trimmed.isEmpty()) return AppOpsMode.UNKNOWN

        val lower = trimmed.lowercase(Locale.US)
        if (
            lower.startsWith("error") ||
            lower.contains("exception") ||
            lower.contains("unknown package") ||
            lower.contains("unknown operation") ||
            lower.contains("bad package") ||
            lower.contains("permission denied")
        ) {
            return AppOpsMode.ERROR
        }

        val opLower = opName.lowercase(Locale.US)
        val lines = trimmed.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.lowercase(Locale.US).contains("no operations") }
        val relevantLines = lines.filter { it.lowercase(Locale.US).contains(opLower) }
            .ifEmpty { lines }

        val modes = relevantLines.mapNotNull { line ->
            val lineLower = line.lowercase(Locale.US)
            when {
                Regex("""\b(deny|ignore|errored)\b""").containsMatchIn(lineLower) -> AppOpsMode.DENIED
                Regex("""\b(allow|foreground)\b""").containsMatchIn(lineLower) -> AppOpsMode.ALLOWED
                Regex("""\bdefault\b""").containsMatchIn(lineLower) -> AppOpsMode.DEFAULT
                else -> null
            }
        }

        return when {
            modes.any { it == AppOpsMode.DENIED } -> AppOpsMode.DENIED
            modes.any { it == AppOpsMode.ALLOWED } -> AppOpsMode.ALLOWED
            modes.any { it == AppOpsMode.DEFAULT } -> AppOpsMode.DEFAULT
            lower.contains("no operations") -> AppOpsMode.DEFAULT
            else -> AppOpsMode.UNKNOWN
        }
    }

    fun buildAdbBlockCommand(pkg: String, op: String = OP_PLAY_AUDIO): String {
        val safePkg = pkg.trim().ifEmpty { "com.freestylelibre3.app.us" }
        return "adb shell appops set $safePkg $op deny"
    }

    fun buildAdbRestoreCommand(pkg: String, op: String = OP_PLAY_AUDIO): String {
        val safePkg = pkg.trim().ifEmpty { "com.freestylelibre3.app.us" }
        return "adb shell appops set $safePkg $op allow"
    }

    fun buildAdbStatusCommand(pkg: String, op: String = OP_PLAY_AUDIO): String {
        val safePkg = pkg.trim().ifEmpty { "com.freestylelibre3.app.us" }
        return "adb shell appops get $safePkg $op"
    }
}
