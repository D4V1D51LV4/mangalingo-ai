package com.mangalingo.ai.translation

import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.mangalingo.ai.storage.AppDatabase
import com.mangalingo.ai.storage.AppSettings
import com.mangalingo.ai.storage.ProviderType
import com.mangalingo.core.text.TextUtils
import com.mangalingo.core.translation.CacheKeys
import com.mangalingo.core.translation.Glossary
import com.mangalingo.core.translation.Languages
import com.mangalingo.core.translation.TranslationContext
import com.mangalingo.core.translation.TranslationOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Identificação de idioma on-device (ML Kit). */
class LanguageDetector {
    private val client = LanguageIdentification.getClient(
        LanguageIdentificationOptions.Builder().setConfidenceThreshold(0.45f).build()
    )

    suspend fun detect(text: String): String? {
        val t = text.take(1200)
        if (t.isBlank()) return null
        // Heurística por escrita: mais confiável que o modelo em textos curtos de CJK.
        val hangul = t.count { TextUtils.isHangul(it) }
        val kana = t.count { TextUtils.isKana(it) }
        val letters = t.count { Character.isLetter(it) }.coerceAtLeast(1)
        if (hangul.toFloat() / letters > 0.3f) return "ko"
        if (kana.toFloat() / letters > 0.15f) return "ja"
        return runCatching { Languages.normalize(client.identifyLanguage(t).await()) }.getOrNull()
    }
}

data class BatchResult(val translations: List<String?>, val sourceLang: String?, val fromCache: Int)

/**
 * Orquestra a tradução: resolução do idioma de origem, cache, correções manuais, glossário,
 * divisão em lotes e seleção do provedor configurado.
 */
class TranslationService(
    private val db: AppDatabase,
    private val settings: () -> AppSettings,
    private val mlkit: MlKitTranslator,
    private val claude: ClaudeTranslator,
    private val openAi: OpenAiCompatibleTranslator,
    val detector: LanguageDetector = LanguageDetector(),
) {
    fun translator(s: AppSettings = settings()): Translator = when (s.provider) {
        ProviderType.MLKIT -> mlkit
        ProviderType.CLAUDE -> claude
        ProviderType.OPENAI_COMPAT -> openAi
    }

    private fun checkConsent(s: AppSettings) {
        if (s.provider.remote && !s.remoteConsent) throw TranslationException(
            "O provedor ${s.provider.label} envia o texto reconhecido para um servidor externo. Autorize em Configurações › Provedor."
        )
    }

    fun options(s: AppSettings, source: String) = TranslationOptions(
        source = source, target = s.targetLang, style = s.style,
        keepHonorifics = s.keepHonorifics, translateSfx = s.translateSfx,
    )

    fun cacheKey(text: String, source: String, s: AppSettings = settings()) =
        CacheKeys.text(text, source, s.targetLang, s.style, translator(s).id + if (s.provider == ProviderType.CLAUDE) ":" + s.claudeModel else "")

    /** Resolve o idioma de origem de um lote. Retorna null quando não for possível determinar. */
    suspend fun resolveSource(texts: List<String>, hint: String?): String? {
        val s = settings()
        if (s.sourceLang != Languages.AUTO) return s.sourceLang
        val joined = texts.joinToString("\n").take(1500)
        return detector.detect(joined) ?: Languages.normalize(hint)
    }

    /**
     * Traduz [texts] mantendo a ordem. Itens já no idioma de destino retornam null (não alterar).
     */
    suspend fun translate(texts: List<String>, hint: String?, context: TranslationContext = TranslationContext(), perItemDetection: Boolean = true): BatchResult =
        withContext(Dispatchers.Default) {
            val s = settings()
            val batchLang = resolveSource(texts, hint)
            val langs = texts.map { t ->
                if (s.sourceLang != Languages.AUTO) s.sourceLang
                else if (perItemDetection && t.length >= 28) detector.detect(t) ?: batchLang
                else batchLang
            }
            val out = arrayOfNulls<String>(texts.size)
            var fromCache = 0
            val glossary = Glossary.parse(s.glossary)
            val ctx = context.copy(glossary = glossary + context.glossary)
            val byLang = texts.indices.filter { langs[it] != null && langs[it] != s.targetLang && TextUtils.isMeaningful(texts[it]) }
                .groupBy { langs[it]!! }
            val tr = translator(s)
            if (byLang.isNotEmpty()) checkConsent(s)
            for ((lang, idxs) in byLang) {
                val misses = mutableListOf<Int>()
                for (i in idxs) {
                    val cached = withContext(Dispatchers.IO) { db.getTranslation(cacheKey(texts[i], lang, s)) }
                    if (cached != null) { out[i] = cached; fromCache++ } else misses.add(i)
                }
                if (misses.isEmpty()) continue
                // Remove duplicados dentro do lote.
                val unique = misses.map { texts[it] }.distinct()
                val results = HashMap<String, String>()
                for (chunk in chunk(unique, if (tr.contextual) 40 else 200, if (tr.contextual) 5000 else Int.MAX_VALUE)) {
                    val translated = tr.translate(chunk, options(s, lang), ctx)
                    chunk.forEachIndexed { k, src -> results[src] = translated[k] }
                }
                withContext(Dispatchers.IO) {
                    for ((src, t) in results) db.putTranslation(cacheKey(src, lang, s), src, t)
                }
                for (i in misses) out[i] = results[texts[i]]
            }
            BatchResult(out.toList(), batchLang, fromCache)
        }

    private fun chunk(items: List<String>, maxItems: Int, maxChars: Int): List<List<String>> {
        val out = mutableListOf<List<String>>()
        var cur = mutableListOf<String>(); var chars = 0
        for (it in items) {
            if (cur.isNotEmpty() && (cur.size >= maxItems || chars + it.length > maxChars)) { out.add(cur); cur = mutableListOf(); chars = 0 }
            cur.add(it); chars += it.length
        }
        if (cur.isNotEmpty()) out.add(cur)
        return out
    }

    fun saveCorrection(original: String, source: String, translation: String) {
        db.putCorrection(cacheKey(original, source), original, translation)
    }

    fun correctionFor(original: String, source: String): String? = db.getCorrection(cacheKey(original, source))
}
