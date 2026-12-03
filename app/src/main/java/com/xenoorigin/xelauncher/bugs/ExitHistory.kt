package com.xenoorigin.xelauncher.bugs

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** One time Xenion's process ended, as Android recorded it. Memory in kB. */
@Serializable
data class ExitRecord(
    val time: Long,
    val reason: String,
    val description: String?,
    val importance: Int,
    val pssKb: Long,
    val rssKb: Long,
    /** For a freeze (ANR): the main thread's stack, or the first lines of Android's trace. */
    val trace: String?,
)

/**
 * Why Xenion was last stopped (low memory, not responding, crash…), copied from Android's own record when Xenion
 * starts, so a bug report can tell what happened. Only the last [KEEP] are kept, in a small file; nothing is sent.
 */
object ExitHistory {
    const val FILE = "exit_history.json"
    const val KEEP = 10
    const val TRACE_LINES = 200
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(ExitRecord.serializer())

    /** Adds Android's latest records to the file. Never throws: a failure only means nothing new is kept. */
    fun record(ctx: Context, read: (Context) -> List<ExitRecord> = ::fromSystem) {
        runCatching {
            val fresh = read(ctx)
            if (fresh.isEmpty()) return
            val all = (fresh + load(ctx)).distinctBy { it.time to it.reason }.sortedByDescending { it.time }.take(KEEP)
            file(ctx).writeText(json.encodeToString(serializer, all))
        }
    }

    fun load(ctx: Context): List<ExitRecord> =
        runCatching { file(ctx).takeIf { it.exists() }?.readText()?.let { json.decodeFromString(serializer, it) } }.getOrNull().orEmpty()

    /** The "Recent stops" part of a bug report. */
    fun reportSection(ctx: Context): String {
        if (Build.VERSION.SDK_INT < 30) return "not available on Android 10"
        val list = load(ctx)
        if (list.isEmpty()) return "none recorded"
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault())
        var stackShown = false
        return buildString {
            list.forEach { r ->
                append(fmt.format(Instant.ofEpochMilli(r.time))).append("  ").append(r.reason)
                append(" · ").append(importanceName(r.importance)).append(" (").append(r.importance).append(')')
                append(" · pss ").append(r.pssKb / 1024).append(" MB, rss ").append(r.rssKb / 1024).append(" MB")
                appendLine()
                r.description?.takeIf { it.isNotBlank() }?.let { appendLine("  $it") }
                if (r.trace != null) {
                    // Only the newest stack: the report stays short enough for an email.
                    if (!stackShown) { stackShown = true; r.trace.lines().forEach { appendLine("    $it") } }
                    else appendLine("  (stack kept on the phone)")
                }
            }
        }.trimEnd()
    }

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    private fun fromSystem(ctx: Context): List<ExitRecord> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        val am = ctx.getSystemService(ActivityManager::class.java) ?: return emptyList()
        return am.getHistoricalProcessExitReasons(ctx.packageName, 0, KEEP).map { e ->
            ExitRecord(
                time = e.timestamp, reason = reasonName(e.reason), description = e.description, importance = e.importance,
                pssKb = e.pss, rssKb = e.rss,
                trace = if (e.reason == ApplicationExitInfo.REASON_ANR) runCatching { e.traceInputStream?.let(::mainStack) }.getOrNull() else null,
            )
        }
    }

    /** The "main" thread's block of an ANR trace (≤ [TRACE_LINES] lines), else the trace's first lines. */
    internal fun mainStack(input: java.io.InputStream): String? = input.bufferedReader().use { r ->
        val head = mutableListOf<String>()
        var main: MutableList<String>? = null
        var read = 0
        // Read until the main thread's block ends; a trace can be long, so stop as early as possible.
        for (line in r.lineSequence()) {
            if (head.size < TRACE_LINES) head += line
            val m = main
            if (m == null) {
                if (line.startsWith("\"main\"")) main = mutableListOf(line)
                else if (++read > 20_000) break
            } else {
                if (line.isBlank() || m.size >= TRACE_LINES) break
                m += line
            }
        }
        (main ?: head).joinToString("\n").ifBlank { null }
    }

    private fun reasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        14 -> "FREEZER"
        15 -> "PACKAGE_STATE_CHANGE"
        16 -> "PACKAGE_UPDATED"
        else -> "UNKNOWN($reason)"
    }

    private fun importanceName(i: Int): String = when {
        i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "foreground"
        i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "foreground service"
        i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "visible"
        i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "perceptible"
        i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "service"
        i <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED -> "background"
        else -> "gone"
    }
}
