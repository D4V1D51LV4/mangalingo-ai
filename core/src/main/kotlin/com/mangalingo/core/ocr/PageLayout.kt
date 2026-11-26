package com.mangalingo.core.ocr

import com.mangalingo.core.model.Box
import com.mangalingo.core.model.NormBox
import com.mangalingo.core.model.OcrLine
import com.mangalingo.core.model.TextBlock
import com.mangalingo.core.text.TextUtils
import kotlin.math.max
import kotlin.math.min

enum class ReadingDirection { LTR, RTL }

object ReadingOrder {
    /**
     * Ordena blocos em ordem de leitura: faixas horizontais de cima para baixo e,
     * dentro de cada faixa, da direita para a esquerda (mangá) ou esquerda para a direita.
     */
    fun sort(blocks: List<TextBlock>, direction: ReadingDirection): List<TextBlock> {
        val byTop = blocks.sortedBy { it.box.top }
        val rows = mutableListOf<MutableList<TextBlock>>()
        for (b in byTop) {
            val row = rows.lastOrNull()
            val joins = row != null && row.any {
                it.box.verticalOverlap(b.box) > 0.5f * min(it.box.height, b.box.height)
            }
            if (joins) row!!.add(b) else rows.add(mutableListOf(b))
        }
        return rows.flatMap { r ->
            if (direction == ReadingDirection.RTL) r.sortedByDescending { it.box.right } else r.sortedBy { it.box.left }
        }
    }

    fun directionFor(language: String?): ReadingDirection =
        if (language == "ja" || language == "zh") ReadingDirection.RTL else ReadingDirection.LTR
}

object Coordinates {
    fun normalize(b: Box, imageW: Int, imageH: Int): NormBox {
        val w = imageW.toFloat(); val h = imageH.toFloat()
        val l = (b.left / w).coerceIn(0f, 1f); val t = (b.top / h).coerceIn(0f, 1f)
        val r = (b.right / w).coerceIn(0f, 1f); val btm = (b.bottom / h).coerceIn(0f, 1f)
        return NormBox(l, t, max(0f, r - l), max(0f, btm - t))
    }

    fun denormalize(n: NormBox, imageW: Int, imageH: Int): Box =
        Box(n.x * imageW, n.y * imageH, (n.x + n.w) * imageW, (n.y + n.h) * imageH)

    /** Converte uma caixa normalizada para coordenadas CSS de um elemento exibido em [cssW]x[cssH]. */
    fun toCss(n: NormBox, cssLeft: Float, cssTop: Float, cssW: Float, cssH: Float): Box =
        Box(cssLeft + n.x * cssW, cssTop + n.y * cssH, cssLeft + (n.x + n.w) * cssW, cssTop + (n.y + n.h) * cssH)
}

/** Divisão de imagens altas (webtoons) em faixas sobrepostas para o OCR. */
object Tiling {
    data class Tile(val top: Int, val bottom: Int)

    fun tiles(height: Int, tileHeight: Int, overlap: Int): List<Tile> {
        require(tileHeight > overlap) { "tileHeight deve ser maior que overlap" }
        if (height <= tileHeight) return listOf(Tile(0, height))
        val out = mutableListOf<Tile>()
        var top = 0
        while (true) {
            val bottom = min(height, top + tileHeight)
            out.add(Tile(top, bottom))
            if (bottom >= height) break
            top = bottom - overlap
        }
        return out
    }

    /** Remove linhas duplicadas geradas pela sobreposição entre faixas (mantém a de maior área/confiança). */
    fun dedupe(lines: List<OcrLine>): List<OcrLine> {
        val kept = mutableListOf<OcrLine>()
        for (l in lines.sortedByDescending { it.box.area * (if (it.confidence < 0) 0.8f else it.confidence) }) {
            val dup = kept.any { k ->
                val inter = k.box.intersection(l.box)?.area ?: 0f
                inter > 0.6f * min(k.box.area, l.box.area)
            }
            if (!dup) kept.add(l)
        }
        return kept
    }
}

object BlockFilter {
    /**
     * Separa blocos traduzíveis de ruído. Retorna o bloco com um indicador de baixa confiança
     * quando a confiança do OCR está abaixo de [minConfidence].
     */
    fun isNoise(b: TextBlock, imageW: Int, imageH: Int): Boolean {
        if (!TextUtils.isMeaningful(b.text)) return true
        val minSide = min(b.box.width, b.box.height)
        if (minSide < max(6f, min(imageW, imageH) * 0.004f)) return true
        // Números de página / marcas isoladas.
        if (b.text.trim().all { it.isDigit() || it.isWhitespace() || it in "-–—/|.#" }) return true
        return false
    }

    fun isLowConfidence(b: TextBlock, minConfidence: Float): Boolean =
        b.confidence in 0f..1f && b.confidence < minConfidence
}
