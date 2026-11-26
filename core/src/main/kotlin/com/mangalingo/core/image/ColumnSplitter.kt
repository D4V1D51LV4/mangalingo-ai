package com.mangalingo.core.image

/**
 * Separa colunas de texto vertical (tategaki) usando o perfil de projeção de "tinta"
 * (pixels escuros) ao longo do eixo X. Usado para reconhecer cada coluna isoladamente,
 * já que o OCR tende a misturar colunas vizinhas.
 */
object ColumnSplitter {

    /** Retorna intervalos [início, fim) de X de cada coluna, da direita para a esquerda. */
    fun split(img: ArgbImage, darkThreshold: Float = 0.45f, minGap: Int = 3, minWidth: Int = 6): List<IntRange> {
        val ink = IntArray(img.width)
        for (x in 0 until img.width) {
            var n = 0
            for (y in 0 until img.height) if (luminance(img[x, y]) < darkThreshold) n++
            ink[x] = n
        }
        // Ignora ruído de 1-2 pixels por coluna (ex.: contorno do balão tocando a região).
        val active = BooleanArray(img.width) { ink[it] > maxOf(1, img.height / 150) }
        val runs = mutableListOf<IntRange>()
        var x = 0
        while (x < img.width) {
            if (!active[x]) { x++; continue }
            val start = x
            var end = x
            var gap = 0
            while (x < img.width) {
                if (active[x]) { end = x; gap = 0 } else { gap++; if (gap >= minGap) break }
                x++
            }
            if (end - start + 1 >= minWidth) runs.add(start..end)
        }
        return runs.sortedByDescending { it.first }
    }
}
