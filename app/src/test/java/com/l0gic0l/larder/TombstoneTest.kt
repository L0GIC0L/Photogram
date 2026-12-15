package com.l0gic0l.larder

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TombstoneTest {
    // Tiny protobuf writer, enough to build a tombstone the way debuggerd lays it out.
    private class W { val o = ByteArrayOutputStream()
        fun varint(v: Long) { var x = v; while (true) { if (x and 0x7F.inv().toLong() == 0L) { o.write(x.toInt()); return }; o.write(((x and 0x7F) or 0x80).toInt()); x = x ushr 7 } }
        fun int(f: Int, v: Long) = apply { varint((f shl 3).toLong()); varint(v) }
        fun str(f: Int, s: String) = bytes(f, s.toByteArray())
        fun msg(f: Int, m: W) = bytes(f, m.o.toByteArray())
        fun bytes(f: Int, b: ByteArray) = apply { varint(((f shl 3) or 2).toLong()); varint(b.size.toLong()); o.write(b) }
    }

    private fun thread(id: Int, name: String, vararg fns: String) = W().int(1, id.toLong()).str(2, name).also { t ->
        fns.forEach { t.msg(4, W().int(1, 0x1234).str(4, it).int(5, 16).str(6, "/data/app/base.apk!libmlkit_google_ocr_pipeline.so")) }
    }

    @Test fun decodesCrashingThreadSignalAndLogs() {
        val tomb = W()
            .str(2, "google/felix/felix:17")
            .int(6, 42)
            .msg(10, W().int(1, 11).str(2, "SIGSEGV").int(3, 1).str(4, "SEGV_MAPERR"))
            .msg(15, W().str(1, "null pointer dereference"))
            .msg(16, W().int(1, 7).msg(2, thread(7, "binder:1_7", "ioctl")))
            .msg(16, W().int(1, 42).msg(2, thread(42, "pool-7-thread-3", "ProcessFrame", "Java_..._processBitmap")))
            .msg(18, W().str(1, "main").msg(2, W().str(1, "12-15 03:15:03.1").int(4, 6).str(5, "Larder").str(6, "AI classify failed")))
        val out = Tombstone.decode(tomb.o.toByteArray())
        assertNotNull(out); out!!
        assertTrue(out, out.contains("Signal: SIGSEGV SEGV_MAPERR"))
        assertTrue(out, out.contains("Cause: null pointer dereference"))
        assertTrue(out, out.contains("Crashed thread: pool-7-thread-3 (tid 42)"))
        assertTrue(out, out.contains("#00 ProcessFrame+16  (base.apk!libmlkit_google_ocr_pipeline.so)"))
        assertTrue(out, out.contains("Other threads: binder:1_7"))
        assertTrue(out, out.contains("E Larder: AI classify failed"))
    }

    @Test fun garbageDoesNotThrow() {
        Tombstone.decode(byteArrayOf(0x7F, 0x00, 0xFF.toByte()))
    }
}
