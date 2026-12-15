package com.l0gic0l.larder

/**
 * Minimal reader for Android's native crash record (the tombstone protobuf that
 * ApplicationExitInfo.traceInputStream returns on Android 12+). Only the fields needed for a
 * readable report: signal, cause, abort message, the crashing thread's stack, and recent log lines.
 *
 * Field numbers follow AOSP system/core/debuggerd/proto/tombstone.proto.
 */
object Tombstone {
    private class Reader(private val b: ByteArray, private var pos: Int = 0, private val end: Int = b.size) {
        fun more() = pos < end
        fun varint(): Long {
            var shift = 0; var result = 0L
            while (true) {
                val x = b[pos++].toInt() and 0xFF
                result = result or ((x and 0x7F).toLong() shl shift)
                if (x and 0x80 == 0) return result
                shift += 7
            }
        }
        /** Returns field number, wire type, and either a varint value or a sub-reader/bytes. */
        fun next(): Triple<Int, Int, Any> {
            val key = varint()
            val field = (key ushr 3).toInt(); val wire = (key and 7).toInt()
            return when (wire) {
                0 -> Triple(field, wire, varint())
                1 -> { pos += 8; Triple(field, wire, 0L) }
                5 -> { pos += 4; Triple(field, wire, 0L) }
                2 -> { val len = varint().toInt(); val start = pos; pos += len; Triple(field, wire, start to len) }
                else -> error("bad wire type $wire")
            }
        }
        fun sub(range: Any): Reader { val (s, l) = range as Pair<*, *>; return Reader(b, s as Int, s + (l as Int)) }
        fun str(range: Any): String { val (s, l) = range as Pair<*, *>; return String(b, s as Int, l as Int, Charsets.UTF_8) }
    }

    private data class Frame(val fn: String, val off: Long, val file: String, val relPc: Long)
    private data class Thread(val id: Int, val name: String, val frames: List<Frame>)

    fun decode(bytes: ByteArray): String? = runCatching {
        val r = Reader(bytes)
        var tid = 0; var signal = ""; var code = ""; var abort = ""; val causes = mutableListOf<String>()
        val threads = mutableMapOf<Int, Thread>(); val logs = mutableListOf<String>()
        while (r.more()) {
            val (f, w, v) = r.next()
            when {
                f == 6 && w == 0 -> tid = (v as Long).toInt()
                f == 10 && w == 2 -> { val s = r.sub(v); while (s.more()) { val (sf, sw, sv) = s.next(); if (sw == 2) when (sf) { 2 -> signal = s.str(sv); 4 -> code = s.str(sv) } } }
                f == 14 && w == 2 -> abort = r.str(v)
                f == 15 && w == 2 -> { val s = r.sub(v); while (s.more()) { val (sf, sw, sv) = s.next(); if (sf == 1 && sw == 2) causes += s.str(sv) } }
                f == 16 && w == 2 -> { // map<uint32, Thread>
                    val e = r.sub(v); var key = 0; var t: Thread? = null
                    while (e.more()) { val (ef, ew, ev) = e.next(); if (ef == 1 && ew == 0) key = (ev as Long).toInt() else if (ef == 2 && ew == 2) t = thread(e.sub(ev)) }
                    t?.let { threads[key] = it }
                }
                f == 18 && w == 2 -> { // LogBuffer { name = 1; repeated LogMessage logs = 2 }
                    val lb = r.sub(v)
                    while (lb.more()) {
                        val (lf, lw, lv) = lb.next()
                        if (lf == 2 && lw == 2) {
                            val m = lb.sub(lv); var ts = ""; var pri = 0L; var tag = ""; var msg = ""
                            while (m.more()) { val (mf, mw, mv) = m.next(); when { mf == 1 && mw == 2 -> ts = m.str(mv); mf == 4 && mw == 0 -> pri = mv as Long; mf == 5 && mw == 2 -> tag = m.str(mv); mf == 6 && mw == 2 -> msg = m.str(mv) } }
                            logs += "$ts ${"VDIWEF".getOrElse((pri - 2).toInt().coerceIn(0, 5)) { '?' }} $tag: ${msg.trim()}"
                        }
                    }
                }
            }
        }
        val crashed = threads[tid]
        buildString {
            appendLine("Signal: $signal $code")
            causes.forEach { appendLine("Cause: $it") }
            if (abort.isNotBlank()) appendLine("Abort: $abort")
            appendLine()
            appendLine("Crashed thread: ${crashed?.name ?: "?"} (tid $tid)")
            crashed?.frames?.forEachIndexed { i, fr ->
                val where = if (fr.fn.isNotBlank()) "${fr.fn}+${fr.off}" else "pc %x".format(fr.relPc)
                appendLine("  #%02d %s  (%s)".format(i, where, fr.file.substringAfterLast('/')))
            }
            val others = threads.values.filter { it.id != tid }.map { it.name }.groupingBy { it }.eachCount()
            if (others.isNotEmpty()) { appendLine(); appendLine("Other threads: " + others.entries.joinToString(", ") { if (it.value > 1) "${it.key} x${it.value}" else it.key }) }
            if (logs.isNotEmpty()) { appendLine(); appendLine("Last log lines:"); logs.takeLast(40).forEach { appendLine("  $it") } }
        }
    }.getOrNull()

    private fun thread(r: Reader): Thread {
        var id = 0; var name = ""; val frames = mutableListOf<Frame>()
        while (r.more()) {
            val (f, w, v) = r.next()
            when {
                f == 1 && w == 0 -> id = (v as Long).toInt()
                f == 2 && w == 2 -> name = r.str(v)
                f == 4 && w == 2 -> {
                    val fr = r.sub(v); var fn = ""; var off = 0L; var file = ""; var rel = 0L
                    while (fr.more()) { val (ff, fw, fv) = fr.next(); when { ff == 1 && fw == 0 -> rel = fv as Long; ff == 4 && fw == 2 -> fn = fr.str(fv); ff == 5 && fw == 0 -> off = fv as Long; ff == 6 && fw == 2 -> file = fr.str(fv) } }
                    frames += Frame(fn, off, file, rel)
                }
            }
        }
        return Thread(id, name, frames)
    }
}
