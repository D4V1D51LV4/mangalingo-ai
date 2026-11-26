package com.mangalingo.core.model

import kotlin.math.max
import kotlin.math.min

/** Retângulo em pixels da imagem de origem (coordenadas inteiras ou fracionárias). */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
    val area: Float get() = max(0f, width) * max(0f, height)

    fun union(o: Box) = Box(min(left, o.left), min(top, o.top), max(right, o.right), max(bottom, o.bottom))

    fun intersection(o: Box): Box? {
        val l = max(left, o.left); val t = max(top, o.top)
        val r = min(right, o.right); val b = min(bottom, o.bottom)
        return if (r > l && b > t) Box(l, t, r, b) else null
    }

    fun iou(o: Box): Float {
        val i = intersection(o)?.area ?: return 0f
        val u = area + o.area - i
        return if (u <= 0f) 0f else i / u
    }

    fun expand(dx: Float, dy: Float, maxW: Float = Float.MAX_VALUE, maxH: Float = Float.MAX_VALUE) =
        Box(max(0f, left - dx), max(0f, top - dy), min(maxW, right + dx), min(maxH, bottom + dy))

    fun translate(dx: Float, dy: Float) = Box(left + dx, top + dy, right + dx, bottom + dy)

    fun scale(s: Float) = Box(left * s, top * s, right * s, bottom * s)

    /** Distância horizontal entre as bordas (0 se sobrepõem). */
    fun horizontalGap(o: Box): Float = max(0f, max(left, o.left) - min(right, o.right))

    /** Distância vertical entre as bordas (0 se sobrepõem). */
    fun verticalGap(o: Box): Float = max(0f, max(top, o.top) - min(bottom, o.bottom))

    fun horizontalOverlap(o: Box): Float = max(0f, min(right, o.right) - max(left, o.left))
    fun verticalOverlap(o: Box): Float = max(0f, min(bottom, o.bottom) - max(top, o.top))
}

/** Coordenadas normalizadas (0..1) relativas à imagem de origem. */
data class NormBox(val x: Float, val y: Float, val w: Float, val h: Float)

/** Uma linha devolvida pelo OCR. */
data class OcrLine(
    val text: String,
    val box: Box,
    /** Confiança 0..1; valores negativos significam "não informada pelo mecanismo". */
    val confidence: Float = -1f,
    val angle: Float = 0f,
    val language: String? = null,
)

enum class ScriptHint { LATIN, JAPANESE, KOREAN, CHINESE }

/** Um bloco de texto (normalmente um balão) formado por uma ou mais linhas. */
data class TextBlock(
    val id: Int,
    val lines: List<OcrLine>,
    val box: Box,
    val vertical: Boolean,
    val text: String,
    val confidence: Float,
)

enum class RenderMode { INPAINT, CARD, LOW_CONFIDENCE }
