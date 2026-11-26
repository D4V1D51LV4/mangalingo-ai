package com.mangalingo.core.layout

/**
 * Ajuste tipográfico: encontra o maior tamanho de fonte para o qual o texto, quebrado em
 * palavras, cabe na caixa. A medição de largura é injetada (Paint no Android, estimativa nos testes).
 */
class TextFitter(
    private val measure: (text: String, fontSize: Float) -> Float,
    private val lineHeightFactor: Float = 1.18f,
) {
    data class Fit(val fontSize: Float, val lines: List<String>, val fits: Boolean)

    fun wrap(text: String, fontSize: Float, maxWidth: Float): List<String> {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (measure(candidate, fontSize) <= maxWidth || current.isEmpty()) {
                if (current.isEmpty() && measure(word, fontSize) > maxWidth) {
                    // Palavra maior que a largura: quebra por caracteres.
                    var chunk = StringBuilder()
                    for (ch in word) {
                        if (measure(chunk.toString() + ch, fontSize) > maxWidth && chunk.isNotEmpty()) {
                            lines.add(chunk.toString()); chunk = StringBuilder()
                        }
                        chunk.append(ch)
                    }
                    current = chunk
                } else {
                    current = StringBuilder(candidate)
                }
            } else {
                lines.add(current.toString())
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    fun fit(text: String, width: Float, height: Float, minSize: Float, maxSize: Float): Fit {
        if (text.isBlank() || width <= 0f || height <= 0f) return Fit(minSize, emptyList(), false)
        var lo = minSize; var hi = maxSize; var best: Fit? = null
        repeat(14) {
            val mid = (lo + hi) / 2f
            val lines = wrap(text, mid, width)
            val ok = lines.size * mid * lineHeightFactor <= height && lines.all { measure(it, mid) <= width + 0.5f }
            if (ok) { best = Fit(mid, lines, true); lo = mid } else hi = mid
        }
        return best ?: Fit(minSize, wrap(text, minSize, width), false)
    }

    companion object {
        /** Estimativa simples de largura (sem fontes), usada em testes e fallback. */
        fun estimatedMeasure(text: String, fontSize: Float): Float = text.length * fontSize * 0.55f
    }
}
