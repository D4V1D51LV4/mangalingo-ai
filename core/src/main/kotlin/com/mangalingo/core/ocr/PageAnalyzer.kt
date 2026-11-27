package com.mangalingo.core.ocr

import com.mangalingo.core.model.NormBox
import com.mangalingo.core.model.OcrLine
import com.mangalingo.core.model.TextBlock
import com.mangalingo.core.text.TextUtils

data class AnalyzedBlock(
    val block: TextBlock,
    val norm: NormBox,
    /** Texto preparado para tradução (caixa normalizada, espaços limpos). */
    val sourceText: String,
    val lowConfidence: Boolean,
)

/** Etapa pura do pipeline: linhas OCR -> blocos filtrados, normalizados e em ordem de leitura. */
class PageAnalyzer(private val grouper: BubbleGrouper = BubbleGrouper()) {

    fun analyze(
        lines: List<OcrLine>,
        imageW: Int,
        imageH: Int,
        language: String?,
        minConfidence: Float,
    ): List<AnalyzedBlock> {
        val blocks = grouper.group(Tiling.dedupe(lines))
            .filterNot { BlockFilter.isNoise(it, imageW, imageH) }
        val ordered = ReadingOrder.sort(blocks, ReadingOrder.directionFor(language))
        return ordered.mapIndexed { i, b ->
            val renumbered = b.copy(id = i)
            AnalyzedBlock(
                block = renumbered,
                norm = Coordinates.normalize(b.box, imageW, imageH),
                sourceText = TextUtils.normalizeCaps(TextUtils.collapseSpaces(b.text)).let {
                    if (language == "en") TextUtils.stripDiacritics(it) else it
                },
                lowConfidence = BlockFilter.isLowConfidence(b, minConfidence),
            )
        }
    }
}
