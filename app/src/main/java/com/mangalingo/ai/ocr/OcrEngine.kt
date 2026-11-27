package com.mangalingo.ai.ocr

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.mangalingo.core.image.ArgbImage
import com.mangalingo.core.image.ColumnSplitter
import com.mangalingo.core.ocr.BubbleGrouper
import kotlin.math.max
import kotlin.math.min
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions
import com.google.mlkit.vision.text.japanese.JapaneseTextRecognizerOptions
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.mangalingo.core.model.Box
import com.mangalingo.core.model.OcrLine
import com.mangalingo.core.model.ScriptHint
import com.mangalingo.core.text.TextUtils
import kotlinx.coroutines.tasks.await

/**
 * OCR on-device com ML Kit Text Recognition v2 (modelos embutidos no APK).
 * Suporte verificado na biblioteca: latim (EN/ES/FR/PT...), japonês, coreano e chinês.
 * Os reconhecedores de JA/KO/ZH também reconhecem caracteres latinos.
 */
class OcrEngine {
    private val recognizers = HashMap<ScriptHint, TextRecognizer>()

    @Synchronized
    private fun recognizer(script: ScriptHint): TextRecognizer = recognizers.getOrPut(script) {
        when (script) {
            ScriptHint.LATIN -> TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            ScriptHint.JAPANESE -> TextRecognition.getClient(JapaneseTextRecognizerOptions.Builder().build())
            ScriptHint.KOREAN -> TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build())
            ScriptHint.CHINESE -> TextRecognition.getClient(ChineseTextRecognizerOptions.Builder().build())
        }
    }

    /** Executa OCR e devolve linhas em coordenadas do bitmap. */
    suspend fun recognize(bitmap: Bitmap, script: ScriptHint): List<OcrLine> {
        val t0 = android.os.SystemClock.elapsedRealtime()
        val rec = recognizer(script)
        val t1 = android.os.SystemClock.elapsedRealtime()
        val text: Text = rec.process(InputImage.fromBitmap(bitmap, 0)).await()
        if (com.mangalingo.ai.BuildConfig.DEBUG) android.util.Log.d("OcrEngine", "${script.name} ${bitmap.width}x${bitmap.height} init=${t1 - t0}ms process=${android.os.SystemClock.elapsedRealtime() - t1}ms thread=${Thread.currentThread().name}")
        val out = ArrayList<OcrLine>()
        for (block in text.textBlocks) for (line in block.lines) {
            val r = line.boundingBox ?: continue
            out.add(
                OcrLine(
                    text = line.text,
                    box = Box(r.left.toFloat(), r.top.toFloat(), r.right.toFloat(), r.bottom.toFloat()),
                    confidence = line.confidence,
                    angle = line.angle,
                    language = line.recognizedLanguage.takeIf { it.isNotBlank() && it != "und" },
                )
            )
        }
        return out
    }

    /**
     * OCR com refinamento de texto vertical (japonês/chinês): o ML Kit costuma misturar
     * colunas vizinhas; aqui cada coluna é isolada por perfil de projeção e reconhecida
     * separadamente, depois montada da direita para a esquerda.
     */
    suspend fun recognizeRefined(bitmap: Bitmap, script: ScriptHint): List<OcrLine> {
        val lines = recognize(bitmap, script)
        if (script == ScriptHint.LATIN || script == ScriptHint.KOREAN) return lines
        return runCatching { refineVertical(bitmap, lines, script) }.getOrDefault(lines)
    }

    private suspend fun refineVertical(bmp: Bitmap, lines: List<OcrLine>, script: ScriptHint): List<OcrLine> {
        val grouper = BubbleGrouper()
        val verticals = lines.filter { grouper.isVertical(it) }
        if (verticals.isEmpty()) return lines
        val consumed = HashSet<OcrLine>()
        val added = ArrayList<OcrLine>()
        for (v in verticals) {
            if (v in consumed) continue
            val colW = v.box.width
            var region = v.box
            var members = listOf(v)
            repeat(3) {
                members = lines.filter { l ->
                    TextUtils.cjkRatio(l.text) > 0.5f && l.box.verticalOverlap(region) > 0f && l.box.horizontalGap(region) < colW * 1.5f
                }
                region = members.map { it.box }.reduce(Box::union)
            }
            val pad = colW * 0.5f
            val l = max(0, (region.left - pad).toInt()); val t = max(0, (region.top - pad).toInt())
            val r = min(bmp.width, (region.right + pad).toInt()); val b = min(bmp.height, (region.bottom + pad).toInt())
            if (r - l < 8 || b - t < 8) continue
            val crop = Bitmap.createBitmap(bmp, l, t, r - l, b - t)
            val img = ArgbImage(crop.width, crop.height).also { crop.getPixels(it.pixels, 0, crop.width, 0, 0, crop.width, crop.height) }
            val cols = ColumnSplitter.split(img, minGap = max(3, (colW * 0.2f).toInt()), minWidth = max(4, (colW * 0.3f).toInt()))
            if (cols.size < 1) { crop.recycle(); continue }
            val newLines = ArrayList<OcrLine>()
            for (c in cols) {
                val cx0 = max(0, c.first - 3); val cx1 = min(crop.width, c.last + 4)
                val margin = 24
                val canvasBmp = Bitmap.createBitmap(cx1 - cx0 + margin * 2, crop.height + margin * 2, Bitmap.Config.ARGB_8888)
                Canvas(canvasBmp).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(Bitmap.createBitmap(crop, cx0, 0, cx1 - cx0, crop.height), margin.toFloat(), margin.toFloat(), null)
                }
                val res = recognize(canvasBmp, script).sortedBy { it.box.top }
                canvasBmp.recycle()
                val text = res.joinToString("") { it.text.replace(" ", "") }
                if (text.isBlank() || TextUtils.cjkRatio(text) < 0.5f) continue
                val box = res.map { it.box }.reduce(Box::union).translate((l + cx0 - margin).toFloat(), (t - margin).toFloat())
                val conf = res.map { it.confidence }.filter { it >= 0 }.average().toFloat().takeIf { !it.isNaN() } ?: -1f
                // Garante a orientação vertical da caixa para o agrupamento.
                val fixed = if (box.height < box.width * 1.7f) Box(box.left, box.top, box.right, max(box.bottom, box.top + box.width * 1.8f)) else box
                newLines.add(OcrLine(text, fixed, conf))
            }
            crop.recycle()
            if (newLines.isNotEmpty()) { consumed.addAll(members); added.addAll(newLines) }
        }
        return lines.filter { it !in consumed } + added
    }

    fun close() { synchronized(this) { recognizers.values.forEach { it.close() }; recognizers.clear() } }

    companion object {
        fun scriptFor(language: String?): ScriptHint? = when (language) {
            "ja" -> ScriptHint.JAPANESE
            "ko" -> ScriptHint.KOREAN
            "zh" -> ScriptHint.CHINESE
            null, "", "auto" -> null
            else -> ScriptHint.LATIN
        }

        /** Pontuação de qualidade de um resultado: caracteres úteis ponderados pela confiança. */
        fun score(lines: List<OcrLine>): Float = lines.sumOf { l ->
            val useful = l.text.count { Character.isLetter(it) }
            (useful * (if (l.confidence < 0) 0.6f else l.confidence)).toDouble()
        }.toFloat()

        /** Idioma provável a partir da escrita do texto reconhecido. */
        fun languageFromText(text: String, script: ScriptHint): String? {
            val hangul = text.count { TextUtils.isHangul(it) }
            val kana = text.count { TextUtils.isKana(it) }
            val cjk = text.count { TextUtils.isCjk(it) }
            return when {
                hangul > 0 && hangul >= kana -> "ko"
                kana > 0 -> "ja"
                cjk > 0 -> if (script == ScriptHint.JAPANESE) "ja" else "zh"
                else -> null
            }
        }
    }
}
