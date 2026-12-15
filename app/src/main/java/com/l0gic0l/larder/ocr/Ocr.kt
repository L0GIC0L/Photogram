package com.l0gic0l.larder.ocr

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

/**
 * On-device OCR (ML Kit Text Recognition v2, bundled model, no network).
 *
 * ML Kit returns text in blocks, and on receipts the item name and its price usually land in
 * different blocks. We rebuild physical rows by grouping lines whose vertical centres line up,
 * then read each row left-to-right. That gives "BANANAS  0.50" instead of two unrelated lines.
 */
open class Ocr(private val context: Context) {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    open suspend fun rows(uri: Uri): List<String> {
        val image = InputImage.fromFilePath(context, uri)
        val text = recognizer.process(image).await()
        return toRows(text)
    }

    suspend fun plain(uri: Uri): String {
        val image = InputImage.fromFilePath(context, uri)
        return recognizer.process(image).await().text
    }

    private data class Piece(val text: String, val left: Int, val top: Int, val bottom: Int, val angle: Float) {
        val cy get() = (top + bottom) / 2f
        val h get() = (bottom - top).coerceAtLeast(1)
    }

    private fun toRows(text: Text): List<String> {
        val pieces = text.textBlocks.flatMap { b -> b.lines }.mapNotNull { l ->
            val r = l.boundingBox ?: return@mapNotNull null
            Piece(l.text, r.left, r.top, r.bottom, l.angle)
        }
        if (pieces.isEmpty()) return text.text.lines()

        // Correct for a slightly rotated photo: shift y by x * tan(median angle).
        val angle = pieces.map { it.angle }.sorted()[pieces.size / 2]
        val slope = kotlin.math.tan(Math.toRadians(angle.toDouble())).toFloat()
        val adjusted = pieces.map { it to (it.cy - it.left * slope) }.sortedBy { it.second }

        val medianH = pieces.map { it.h }.sorted()[pieces.size / 2]
        val rows = mutableListOf<MutableList<Pair<Piece, Float>>>()
        for (p in adjusted) {
            val row = rows.lastOrNull()
            if (row != null && kotlin.math.abs(row.map { it.second }.average() - p.second) < medianH * 0.55) row += p
            else rows += mutableListOf(p)
        }
        return rows.map { r -> r.sortedBy { it.first.left }.joinToString("  ") { it.first.text } }
    }
}
