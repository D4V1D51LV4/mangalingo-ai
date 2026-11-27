package com.mangalingo.ai.translation

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import com.mangalingo.core.translation.Glossary
import com.mangalingo.core.translation.TranslationContext
import com.mangalingo.core.translation.TranslationOptions
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import com.google.mlkit.nl.translate.Translator as MlTranslator

class TranslationException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** Contrato independente de provedor. Retorna uma tradução por texto, na mesma ordem. */
interface Translator {
    val id: String
    /** Indica se o provedor usa o contexto (balões vizinhos, glossário) de forma nativa. */
    val contextual: Boolean
    suspend fun translate(texts: List<String>, opts: TranslationOptions, ctx: TranslationContext): List<String>
}

/**
 * Tradução on-device com ML Kit. Os modelos (~30 MB por idioma) são baixados do Google na
 * primeira utilização e depois funcionam offline. Nenhum texto sai do aparelho.
 */
class MlKitTranslator(private val wifiOnly: () -> Boolean) : Translator {
    override val id = "mlkit"
    override val contextual = false
    private val clients = HashMap<String, MlTranslator>()
    private val ready = HashSet<String>()
    private val mutex = Mutex()
    /** Mensagem de progresso do download de modelos (null quando nada está sendo baixado). */
    val modelStatus = MutableStateFlow<String?>(null)

    fun mlCode(code: String): String? = when (code) {
        "zh" -> TranslateLanguage.CHINESE
        else -> TranslateLanguage.fromLanguageTag(code)
    }

    private suspend fun client(source: String, target: String): MlTranslator = mutex.withLock {
        val s = mlCode(source) ?: throw TranslationException("Idioma de origem não suportado pelo tradutor no aparelho: $source")
        val t = mlCode(target) ?: throw TranslationException("Idioma de destino não suportado: $target")
        val key = "$s>$t"
        val c = clients.getOrPut(key) {
            Translation.getClient(TranslatorOptions.Builder().setSourceLanguage(s).setTargetLanguage(t).build())
        }
        if (key !in ready && modelsPresent(s, t)) ready.add(key)
        if (key !in ready) {
            val cond = DownloadConditions.Builder().apply { if (wifiOnly()) requireWifi() }.build()
            modelStatus.value = "Baixando modelo de tradução $source→$target (~30 MB, só na primeira vez)…"
            try {
                withTimeout(DOWNLOAD_TIMEOUT_MS) { c.downloadModelIfNeeded(cond).await() }
            } catch (e: TimeoutCancellationException) {
                throw TranslationException("O download do modelo de tradução ($source→$target) não concluiu. Verifique a internet e tente de novo.", e)
            } catch (e: Exception) {
                throw TranslationException(
                    "Não foi possível baixar o modelo de tradução ($source→$target). Verifique a conexão" +
                        (if (wifiOnly()) " Wi‑Fi (opção 'somente Wi‑Fi' ativa)" else "") + ".", e
                )
            }
            finally { modelStatus.value = null }
            ready.add(key)
        }
        c
    }

    override suspend fun translate(texts: List<String>, opts: TranslationOptions, ctx: TranslationContext): List<String> {
        val c = client(opts.source, opts.target)
        val glossary = Glossary(ctx.glossary)
        return texts.map { text ->
            val p = glossary.protect(text)
            val out = try { c.translate(p.text).await() } catch (e: Exception) {
                throw TranslationException("Falha na tradução no aparelho: ${e.message}", e)
            }
            glossary.restore(out, p.slots)
        }
    }

    /** Verifica localmente (sem rede) se os modelos de origem e destino já estão no aparelho. */
    private suspend fun modelsPresent(vararg langs: String): Boolean = runCatching {
        val mgr = RemoteModelManager.getInstance()
        langs.filter { it != TranslateLanguage.ENGLISH }.all { l ->
            mgr.isModelDownloaded(TranslateRemoteModel.Builder(l).build()).await()
        }
    }.getOrDefault(false)

    suspend fun downloadedModels(): List<String> = runCatching {
        RemoteModelManager.getInstance().getDownloadedModels(TranslateRemoteModel::class.java).await().map { it.language }
    }.getOrDefault(emptyList())

    suspend fun deleteModel(lang: String) {
        runCatching {
            RemoteModelManager.getInstance().deleteDownloadedModel(TranslateRemoteModel.Builder(lang).build()).await()
        }
        mutex.withLock { ready.clear() }
    }

    companion object { const val DOWNLOAD_TIMEOUT_MS = 4 * 60_000L }

    fun close() { clients.values.forEach { it.close() }; clients.clear(); ready.clear() }
}
