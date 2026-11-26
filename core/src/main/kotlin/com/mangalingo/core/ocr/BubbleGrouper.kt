package com.mangalingo.core.ocr

import com.mangalingo.core.model.Box
import com.mangalingo.core.model.OcrLine
import com.mangalingo.core.model.TextBlock
import com.mangalingo.core.text.TextUtils
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Agrupa linhas de OCR em blocos (balões) com base em proximidade geométrica,
 * orientação e tamanho de fonte semelhante. Independente do mecanismo de OCR.
 */
class BubbleGrouper(
    /** Espaço vertical máximo entre linhas, em múltiplos da altura da linha. */
    private val lineGapFactor: Float = 0.85f,
    /** Espaço horizontal máximo entre colunas verticais, em múltiplos da largura da coluna. */
    private val columnGapFactor: Float = 0.9f,
    /** Razão máxima entre tamanhos de fonte para ainda pertencer ao mesmo balão. */
    private val maxSizeRatio: Float = 1.9f,
) {

    fun isVertical(line: OcrLine): Boolean {
        val b = line.box
        val chars = line.text.count { !it.isWhitespace() }
        if (chars < 2) return false
        return b.height > b.width * 1.6f && TextUtils.cjkRatio(line.text) > 0.5f
    }

    fun group(lines: List<OcrLine>): List<TextBlock> {
        val items = lines.filter { it.text.isNotBlank() && it.box.width > 1f && it.box.height > 1f }
        if (items.isEmpty()) return emptyList()
        val vertical = BooleanArray(items.size) { isVertical(items[it]) }
        val parent = IntArray(items.size) { it }
        fun find(x: Int): Int { var r = x; while (parent[r] != r) { parent[r] = parent[parent[r]]; r = parent[r] }; return r }
        fun union(a: Int, b: Int) { val ra = find(a); val rb = find(b); if (ra != rb) parent[rb] = ra }

        for (i in items.indices) for (j in i + 1 until items.size) {
            if (shouldMerge(items[i], vertical[i], items[j], vertical[j])) union(i, j)
        }

        val groups = items.indices.groupBy { find(it) }.values
        var nextId = 0
        return groups.map { idx ->
            val ls = idx.map { items[it] }
            val vert = idx.count { vertical[it] } * 2 > idx.size
            buildBlock(nextId++, ls, vert)
        }
    }

    private fun shouldMerge(a: OcrLine, va: Boolean, b: OcrLine, vb: Boolean): Boolean {
        val A = a.box; val B = b.box
        // Linhas duplicadas/sobrepostas (ex.: sobreposição entre tiles).
        if (A.iou(B) > 0.3f) return true
        if (va != vb) return false
        return if (!va) {
            val ha = A.height; val hb = B.height
            if (max(ha, hb) / min(ha, hb) > maxSizeRatio) return false
            val h = min(ha, hb)
            val vGap = A.verticalGap(B)
            if (vGap > h * lineGapFactor) return false
            // Mesma linha visual dividida pelo OCR: lado a lado, pouco espaço horizontal.
            if (A.verticalOverlap(B) > 0.5f * h) return A.horizontalGap(B) < h * 1.2f
            val overlap = A.horizontalOverlap(B)
            val centered = abs(A.centerX - B.centerX) < 0.5f * max(A.width, B.width)
            overlap > 0.25f * min(A.width, B.width) || centered
        } else {
            val wa = A.width; val wb = B.width
            if (max(wa, wb) / min(wa, wb) > maxSizeRatio) return false
            val w = min(wa, wb)
            val hGap = A.horizontalGap(B)
            if (hGap > w * columnGapFactor) return false
            val overlap = A.verticalOverlap(B)
            overlap > 0.2f * min(A.height, B.height) || abs(A.top - B.top) < w * 1.5f
        }
    }

    private fun buildBlock(id: Int, lines: List<OcrLine>, vertical: Boolean): TextBlock {
        val ordered = if (vertical) {
            // Colunas japonesas: da direita para a esquerda.
            lines.sortedWith(compareByDescending<OcrLine> { it.box.centerX }.thenBy { it.box.top })
        } else {
            orderHorizontalLines(lines)
        }
        val box = ordered.map { it.box }.reduce(Box::union)
        val text = TextUtils.joinLines(ordered.map { it.text })
        val confs = ordered.map { it.confidence }.filter { it >= 0f }
        val conf = if (confs.isEmpty()) -1f else confs.average().toFloat()
        return TextBlock(id, ordered, box, vertical, text, conf)
    }

    /** Ordena linhas de cima para baixo; linhas na mesma altura, da esquerda para a direita. */
    private fun orderHorizontalLines(lines: List<OcrLine>): List<OcrLine> {
        val sorted = lines.sortedBy { it.box.top }
        val rows = mutableListOf<MutableList<OcrLine>>()
        for (l in sorted) {
            val row = rows.lastOrNull()
            if (row != null && row.any { it.box.verticalOverlap(l.box) > 0.5f * min(it.box.height, l.box.height) }) row.add(l)
            else rows.add(mutableListOf(l))
        }
        return rows.flatMap { r -> r.sortedBy { it.box.left } }
    }
}
