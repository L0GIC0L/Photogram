package com.l0gic0l.larder

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant

/**
 * Keeps the last crash so it can be shown on the next launch.
 *
 * Kotlin/Java crashes are caught by an uncaught-exception handler and written to a file.
 * Native crashes (in ML Kit, LiteRT, the GPU driver) kill the process before any Java code runs,
 * so those are read back from Android's own exit records on the next start.
 */
object CrashLog {
    private fun file(c: Context) = File(c.filesDir, "last_crash.txt")
    private fun seenFile(c: Context) = File(c.filesDir, "last_exit_seen")

    fun install(c: Context) {
        val app = c.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                file(app).writeText(header() + "Thread: ${thread.name}\n\n" + sw)
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The report from the last crash, or null. Native crashes are picked up here too. */
    fun pending(c: Context): String? {
        file(c).takeIf { it.exists() }?.let { return it.readText() }
        if (Build.VERSION.SDK_INT < 30) return null
        val am = c.getSystemService(ActivityManager::class.java) ?: return null
        val last = runCatching { am.getHistoricalProcessExitReasons(c.packageName, 0, 1).firstOrNull() }.getOrNull() ?: return null
        val seen = seenFile(c).takeIf { it.exists() }?.readText()?.toLongOrNull() ?: 0L
        if (last.timestamp <= seen) return null
        if (last.reason != ApplicationExitInfo.REASON_CRASH_NATIVE && last.reason != ApplicationExitInfo.REASON_ANR) {
            seenFile(c).writeText(last.timestamp.toString())
            return null
        }
        val kind = if (last.reason == ApplicationExitInfo.REASON_ANR) "App froze (ANR)" else "Native crash"
        // Native: a binary tombstone, decoded to the crashing thread's stack. ANR: plain text.
        val trace = runCatching {
            last.traceInputStream?.use { s ->
                val bytes = s.readBytes()
                (if (last.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) Tombstone.decode(bytes) else null)
                    ?: String(bytes, Charsets.ISO_8859_1).let { text ->
                        Regex("[\\x20-\\x7E\\n\\t]{6,}").findAll(text).map { it.value.trim() }.filter { it.isNotBlank() }.take(400).joinToString("\n")
                    }
            }
        }.getOrNull().orEmpty()
        return header(Instant.ofEpochMilli(last.timestamp)) + "$kind: ${last.description ?: "no description"}\n\n$trace"
    }

    fun clear(c: Context) {
        file(c).delete()
        if (Build.VERSION.SDK_INT >= 30) runCatching {
            val am = c.getSystemService(ActivityManager::class.java)
            am.getHistoricalProcessExitReasons(c.packageName, 0, 1).firstOrNull()?.let { seenFile(c).writeText(it.timestamp.toString()) }
        }
    }

    private fun header(at: Instant = Instant.now()) =
        "Larder ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n" +
            "Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n" +
            "Time: $at\n"
}
