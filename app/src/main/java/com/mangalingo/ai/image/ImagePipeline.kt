package com.mangalingo.ai.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.Build
import android.util.Base64
import android.util.Log
import com.mangalingo.ai.ocr.OcrEngine
import com.mangalingo.ai.storage.AppSettings
import com.mangalingo.ai.storage.ResultCache
import com.mangalingo.ai.translation.TranslationService
import com.mangalingo.core.image.ArgbImage
import com.mangalingo.core.image.Inpainter
import com.mangalingo.core.image.toHex
import com.mangalingo.core.model.Box
import com.mangalingo.core.model.OcrLine
import com.mangalingo.core.model.RenderMode
import com.mangalingo.core.model.ScriptHint
import com.mangalingo.core.ocr.Coordinates
import com.mangalingo.core.ocr.PageAnalyzer
import com.mangalingo.core.ocr.Tiling
import com.mangalingo.core.translation.CacheKeys
import com.mangalingo.core.translation.Languages
import com.mangalingo.core.translation.TranslationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Serializable
data class BlockOut(
    val i: Int,
    val x: Float, val y: Float, val w: Float, val h: Float,
    val src: String,
    val tr: String? = null,
    val conf: Float,
    /** inpaint | card | low */
    val mode: String,
    val bg: String,
    val fg: String,
    val v: Boolean = false,
    val patch: String? = null,
)

@Serializable
data class ImageResult(
    val w: Int,
    val h: Int,
    val lang: String? = null,
    val script: String? = null,
    val blocks: List<BlockOut> = emptyList(),
    val ms: Long = 0,
    val cached: Boolean = false,
    /** Erro de tradução: o OCR foi exibido, mas sem tradução (não é guardado em cache). */
    val error: String? = null,
)

/** Estado de uma página aberta (por aba), usado para contexto e escolha do reconhecedor. */
class PageContext(val url: String, val title: String, val langHint: String?) {
    @Volatile var script: ScriptHint? = null
    @Volatile var language: String? = null
    val previous = ArrayList<Pair<String, String>>()
    @Synchronized fun addContext(pairs: List<Pair<String, String>>) {
        previous.addAll(pairs); while (previous.size > 24) previous.removeAt(0)
    }
    @Synchronized fun contextSnapshot(): List<Pair<String, String>> = previous.toList()
}

data class Timings(var load: Long = 0, var ocr: Long = 0, var translate: Long = 0, var inpaint: Long = 0)

/**
 * Pipeline de imagem: bytes -> (cache) -> decodificação em faixas -> OCR -> agrupamento em
 * balões -> tradução contextual -> restauração local do fundo -> JSON para a camada visual.
 * Nunca altera a imagem original; produz apenas recortes derivados.
 */
class ImagePipeline(
    private val ocr: OcrEngine,
    private val translation: TranslationService,
    private val cache: ResultCache,
    private val settings: () -> AppSettings,
) {
    private val analyzer = PageAnalyzer()
    val json = Json { encodeDefaults = true; explicitNulls = false; ignoreUnknownKeys = true }

    private fun cacheKey(hash: String, s: AppSettings): String {
        val provider = translation.translator(s).id + if (s.provider.name == "CLAUDE") ":" + s.claudeModel else ""
        val quality = "${s.ocrQuality.name}|${s.removeOriginalText}|${s.minConfidence}|${s.style}|${s.keepHonorifics}|${s.translateSfx}|${s.glossary.hashCode()}"
        return CacheKeys.image(hash, s.sourceLang, s.targetLang, provider, quality)
    }

    fun invalidate(bytesHash: String) { cache.remove(cacheKey(bytesHash, settings())) }

    /** Processa bytes de imagem completos (download/data URL). */
    suspend fun processBytes(bytes: ByteArray, page: PageContext, timings: Timings = Timings()): ImageResult = withContext(Dispatchers.Default) {
        val s = settings()
        val hash = CacheKeys.sha256(bytes)
        val key = cacheKey(hash, s)
        cache.get(key)?.let { cachedJson ->
            runCatching { json.decodeFromString(ImageResult.serializer(), cachedJson) }.getOrNull()?.let {
                return@withContext applyCorrections(it).copy(cached = true)
            }
        }
        val start = System.currentTimeMillis()
        val decoder = newDecoder(bytes) ?: throw ImageLoadException("Formato de imagem não suportado")
        try {
            val result = run(decoder, page, s, timings)
            val finalResult = result.copy(ms = System.currentTimeMillis() - start)
            if (finalResult.error == null) cache.put(key, json.encodeToString(ImageResult.serializer(), finalResult))
            applyCorrections(finalResult)
        } finally {
            decoder.recycle()
        }
    }

    /** Processa um bitmap já capturado (captura de tela da região visível). Não usa cache. */
    suspend fun processBitmap(bitmap: Bitmap, page: PageContext, timings: Timings = Timings()): ImageResult = withContext(Dispatchers.Default) {
        val s = settings()
        val start = System.currentTimeMillis()
        val src = BitmapSource(bitmap)
        applyCorrections(runWith(src, bitmap.width, bitmap.height, page, s, timings).copy(ms = System.currentTimeMillis() - start))
    }

    private fun newDecoder(bytes: ByteArray): BitmapRegionDecoder? = runCatching {
        if (Build.VERSION.SDK_INT >= 31) BitmapRegionDecoder.newInstance(bytes, 0, bytes.size)
        else @Suppress("DEPRECATION") BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
    }.getOrNull() ?: decodeFallback(bytes)

    /** GIF e alguns formatos não suportam decodificação por região: decodifica inteiro e reencoda. */
    private fun decodeFallback(bytes: ByteArray): BitmapRegionDecoder? {
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        bmp.recycle()
        val png = out.toByteArray()
        return if (Build.VERSION.SDK_INT >= 31) BitmapRegionDecoder.newInstance(png, 0, png.size)
        else @Suppress("DEPRECATION") BitmapRegionDecoder.newInstance(png, 0, png.size, false)
    }

    /** Abstração para ler regiões de uma imagem (decodificador por região ou bitmap em memória). */
    private interface RegionSource { fun region(rect: Rect, sample: Int): Bitmap? }

    private class DecoderSource(val d: BitmapRegionDecoder) : RegionSource {
        override fun region(rect: Rect, sample: Int): Bitmap? = runCatching {
            d.decodeRegion(rect, BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 })
        }.getOrNull()
    }

    private class BitmapSource(val b: Bitmap) : RegionSource {
        override fun region(rect: Rect, sample: Int): Bitmap? = runCatching {
            Bitmap.createBitmap(b, rect.left, rect.top, rect.width(), rect.height())
        }.getOrNull()
    }

    private suspend fun run(d: BitmapRegionDecoder, page: PageContext, s: AppSettings, t: Timings) =
        runWith(DecoderSource(d), d.width, d.height, page, s, t)

    private suspend fun runWith(src: RegionSource, w: Int, h: Int, page: PageContext, s: AppSettings, t: Timings): ImageResult {
        if (w < MIN_SIDE || h < MIN_SIDE) return ImageResult(w, h)
        val q = s.ocrQuality
        // Escala de trabalho: reduz imagens muito largas e amplia levemente as pequenas.
        val scale = when {
            w > q.maxWidth -> q.maxWidth.toFloat() / w
            w < 600 -> min(1.6f, 760f / w)
            else -> 1f
        }
        val tileH = (q.tileHeight / scale).roundToInt().coerceAtLeast(400)
        val overlap = (160 / scale).roundToInt()
        val tiles = Tiling.tiles(h, tileH, min(overlap, tileH / 3))

        val ocrStart = System.currentTimeMillis()
        if (com.mangalingo.ai.BuildConfig.DEBUG) android.util.Log.d(TAG, "start ${w}x$h tiles=${tiles.size} scale=$scale thread=${Thread.currentThread().name}")
        val allLines = ArrayList<OcrLine>()
        // Reconhecedor: manual (configuração) ou escolhido por imagem no modo automático.
        val manual0 = manualScript(s)
        var script: ScriptHint? = manual0
        for (tile in tiles) {
            coroutineContext.ensureActive()
            val bmp = src.region(Rect(0, tile.top, w, tile.bottom), 1) ?: continue
            val work = if (scale != 1f) Bitmap.createScaledBitmap(bmp, max(1, (bmp.width * scale).roundToInt()), max(1, (bmp.height * scale).roundToInt()), true) else bmp
            try {
                val lines = if (script == null) {
                    val (best, found, score) = chooseScript(work, page)
                    // Só fixa o reconhecedor da imagem quando há texto suficiente para decidir.
                    if (score >= SCRIPT_DECISION_SCORE) { script = best; page.script = best }
                    found
                } else ocr.recognizeRefined(work, script!!)
                for (l in lines) allLines.add(l.copy(box = l.box.scale(1f / scale).translate(0f, tile.top.toFloat())))
            } finally {
                if (work !== bmp) work.recycle()
                bmp.recycle()
            }
        }
        t.ocr = System.currentTimeMillis() - ocrStart
        val usedScript = script ?: page.script ?: ScriptHint.JAPANESE

        val joinedText = allLines.joinToString("\n") { it.text }
        val manual = s.sourceLang.takeIf { it != Languages.AUTO }
        val guess = manual ?: OcrEngine.languageFromText(joinedText, usedScript)
            ?: page.language ?: (if (usedScript == ScriptHint.LATIN || joinedText.isNotBlank()) translation.detector.detect(joinedText) else null)
        val blocks = analyzer.analyze(allLines, w, h, guess, s.minConfidence)
        if (blocks.isEmpty()) return ImageResult(w, h, guess, usedScript.name)

        coroutineContext.ensureActive()
        val trStart = System.currentTimeMillis()
        val ctx = TranslationContext(previous = page.contextSnapshot(), pageTitle = page.title.takeIf { it.isNotBlank() })
        var trError: String? = null
        val batch = try {
            translation.translate(blocks.map { it.sourceText }, guess, ctx, perItemDetection = false)
        } catch (e: com.mangalingo.ai.translation.TranslationException) {
            // Mantém o resultado do OCR visível (balões marcados) e informa o erro.
            trError = e.message ?: "Falha na tradução"
            com.mangalingo.ai.translation.BatchResult(List(blocks.size) { null }, guess, 0)
        }
        t.translate = System.currentTimeMillis() - trStart
        val lang = batch.sourceLang ?: guess
        if (lang != null) page.language = lang
        page.addContext(blocks.indices.mapNotNull { i -> batch.translations[i]?.let { blocks[i].sourceText to it } })

        val inStart = System.currentTimeMillis()
        val out = blocks.mapIndexed { i, ab ->
            coroutineContext.ensureActive()
            val b = ab.block
            val lineH = b.lines.map { if (b.vertical) it.box.width else it.box.height }.average().toFloat()
            val pad = max(5f, lineH * 0.6f)
            val expanded = b.box.expand(pad, pad, w.toFloat(), h.toFloat())
            val norm = Coordinates.normalize(expanded, w, h)
            val tr = batch.translations[i]
            var mode = if (ab.lowConfidence) RenderMode.LOW_CONFIDENCE else RenderMode.CARD
            var bg = "#ffffff"; var fg = "#111111"; var patch: String? = null
            if (!ab.lowConfidence && tr != null) {
                val r = Rect(expanded.left.toInt(), expanded.top.toInt(), expanded.right.toInt().coerceAtMost(w), expanded.bottom.toInt().coerceAtMost(h))
                if (r.width() > 2 && r.height() > 2) {
                    val sample = if (max(r.width(), r.height()) > 1400) 2 else 1
                    src.region(r, sample)?.let { crop ->
                        val img = ArgbImage(crop.width, crop.height).also { crop.getPixels(it.pixels, 0, crop.width, 0, 0, crop.width, crop.height) }
                        crop.recycle()
                        val res = Inpainter.process(img, 0, 0, img.width, img.height)
                        bg = toHex(res.background.color); fg = toHex(res.background.textColor)
                        if (res.mode == RenderMode.INPAINT && s.removeOriginalText) {
                            mode = RenderMode.INPAINT
                            patch = encodePatch(res.patch)
                        } else mode = RenderMode.CARD
                    }
                }
            }
            BlockOut(
                i = i, x = norm.x, y = norm.y, w = norm.w, h = norm.h,
                src = ab.sourceText, tr = tr, conf = b.confidence,
                mode = when (mode) { RenderMode.INPAINT -> "inpaint"; RenderMode.CARD -> "card"; RenderMode.LOW_CONFIDENCE -> "low" },
                bg = bg, fg = fg, v = b.vertical, patch = patch,
            )
        }
        t.inpaint = System.currentTimeMillis() - inStart
        return ImageResult(w, h, lang, usedScript.name, out, error = trError)
    }

    private fun manualScript(s: AppSettings): ScriptHint? = OcrEngine.scriptFor(s.sourceLang.takeIf { it != Languages.AUTO })

    /**
     * Modo automático: tenta primeiro o reconhecedor usado antes na página (ou sugerido pelo
     * atributo lang), depois alternativas, e fica com o de melhor pontuação.
     */
    private suspend fun chooseScript(bmp: Bitmap, page: PageContext): Triple<ScriptHint, List<OcrLine>, Float> {
        val candidates = linkedSetOf<ScriptHint>()
        page.script?.let { candidates.add(it) }
        OcrEngine.scriptFor(page.langHint)?.let { candidates.add(it) }
        candidates.add(ScriptHint.JAPANESE); candidates.add(ScriptHint.KOREAN)
        var best: Triple<ScriptHint, List<OcrLine>, Float>? = null
        for ((i, c) in candidates.withIndex()) {
            val lines = ocr.recognizeRefined(bmp, c)
            val sc = OcrEngine.score(lines)
            if (best == null || sc > best.third) best = Triple(c, lines, sc)
            // Primeiro candidato convincente: evita OCR extra.
            if (i == 0 && sc >= 25f) break
            if (i >= 1 && best.third >= 25f) break
        }
        return best ?: Triple(ScriptHint.JAPANESE, emptyList(), 0f)
    }

    private fun encodePatch(img: ArgbImage): String {
        val bmp = Bitmap.createBitmap(img.pixels, img.width, img.height, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        val (fmt, mime) = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY to "image/webp"
        else Bitmap.CompressFormat.JPEG to "image/jpeg"
        bmp.compress(fmt, 88, out)
        bmp.recycle()
        return "data:$mime;base64," + Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** Aplica correções manuais salvas pelo usuário. */
    private fun applyCorrections(r: ImageResult): ImageResult {
        val lang = r.lang ?: return r
        var changed = false
        val blocks = r.blocks.map { b ->
            val c = runCatching { translation.correctionFor(b.src, lang) }.getOrNull()
            if (c != null && c != b.tr) { changed = true; b.copy(tr = c) } else b
        }
        return if (changed) r.copy(blocks = blocks) else r
    }

    companion object {
        const val MIN_SIDE = 120
        const val SCRIPT_DECISION_SCORE = 8f
        private const val TAG = "ImagePipeline"
        fun logTimings(t: Timings, blocks: Int) = Log.d(TAG, "ocr=${t.ocr}ms tr=${t.translate}ms inpaint=${t.inpaint}ms blocks=$blocks")
    }
}

@Suppress("unused")
private fun Box.toRect() = Rect(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
