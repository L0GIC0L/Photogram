package com.l0gic0l.larder.data

import java.time.LocalDateTime
import java.util.Locale

/**
 * A step-by-step record of reading one receipt, kept while "Detailed scan logs" is on and saved
 * as plain text in the backup folder's Logs folder. Each line carries the seconds since the
 * scan started, so slow steps stand out.
 */
class ScanLog(private val now: () -> Long = System::nanoTime) {
    val started: LocalDateTime = LocalDateTime.now()
    private val start = now()
    private val out = StringBuilder()

    @Synchronized fun add(line: String) {
        out.append(String.format(Locale.US, "[%6.1f s] ", (now() - start) / 1e9)).append(line).append('\n')
    }

    /** A heading between the stages of the scan. */
    @Synchronized fun section(title: String) {
        out.append('\n').append("== ").append(title).append(" ==").append('\n')
    }

    /** A titled block of text, indented, such as the AI's prompt or its reply. */
    @Synchronized fun block(title: String, text: String) {
        add(title)
        text.trimEnd().lines().forEach { out.append("    ").append(it).append('\n') }
    }

    @Synchronized fun text(): String = out.toString()

    companion object {
        /** "1.4 s" since [startNanos], a System.nanoTime() reading. */
        fun since(startNanos: Long): String = String.format(Locale.US, "%.1f s", (System.nanoTime() - startNanos) / 1e9)

        fun money(v: Double?): String = v?.let { String.format(Locale.US, "%.2f", it) } ?: "none"

        /** "" for one, "2 x " for two, "1.25 x " for a weight. */
        fun quantity(q: Double): String = when {
            q == 1.0 -> ""
            q % 1.0 == 0.0 -> "${q.toLong()} x "
            else -> String.format(Locale.US, "%.3f", q).trimEnd('0') + " x "
        }
    }
}
