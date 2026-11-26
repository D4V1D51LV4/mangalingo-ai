package com.mangalingo.ai.translation

import com.anthropic.client.AnthropicClient
import com.anthropic.client.okhttp.AnthropicOkHttpClient
import com.anthropic.core.JsonValue
import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.anthropic.errors.PermissionDeniedException
import com.anthropic.errors.RateLimitException
import com.anthropic.errors.UnauthorizedException
import com.anthropic.models.beta.messages.MessageCreateParams
import com.fasterxml.jackson.databind.ObjectMapper
import com.mangalingo.core.translation.LlmPrompt
import com.mangalingo.core.translation.TranslationContext
import com.mangalingo.core.translation.TranslationOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Duration
import java.util.concurrent.TimeUnit

/** Converte a resposta do LLM em lista alinhada com a entrada; itens ausentes viram erro. */
internal fun alignResults(texts: List<String>, parsed: Map<Int, String>): List<String> {
    if (parsed.isEmpty()) throw TranslationException("O provedor devolveu uma resposta em formato inesperado.")
    return texts.indices.map { i -> parsed[i] ?: throw TranslationException("O provedor omitiu a tradução do item $i.") }
}

/**
 * Provedor remoto opcional: Claude (Anthropic) via SDK Java oficial.
 * A chave é do usuário (guardada no Android Keystore). Apenas o TEXTO reconhecido é enviado,
 * nunca as imagens. Traduz uma página inteira por requisição para preservar o contexto.
 */
class ClaudeTranslator(
    private val apiKey: () -> String?,
    private val model: () -> String,
) : Translator {
    override val id = "claude"
    override val contextual = true

    @Volatile private var cached: Pair<String, AnthropicClient>? = null
    private val schema: Map<*, *> by lazy { ObjectMapper().readValue(LlmPrompt.RESPONSE_SCHEMA, Map::class.java) }

    private fun client(): AnthropicClient {
        val key = apiKey()?.trim().orEmpty()
        if (key.isEmpty()) throw TranslationException("Configure sua chave de API da Anthropic em Configurações › Provedor.")
        cached?.let { if (it.first == key) return it.second }
        val c = AnthropicOkHttpClient.builder().apiKey(key).timeout(Duration.ofSeconds(90)).maxRetries(2).build()
        cached = key to c
        return c
    }

    override suspend fun translate(texts: List<String>, opts: TranslationOptions, ctx: TranslationContext): List<String> =
        withContext(Dispatchers.IO) {
            val items = texts.mapIndexed { i, t -> LlmPrompt.Item(i, t) }
            val params = MessageCreateParams.builder()
                .model(model())
                .maxTokens(16000L)
                .system(LlmPrompt.systemPrompt(opts, ctx))
                .addUserMessage(LlmPrompt.userPrompt(items, ctx))
                // Fallback no servidor caso o modelo recuse a requisição.
                .addBeta("server-side-fallback-2026-07-01")
                .putAdditionalBodyProperty("fallbacks", JsonValue.from("default"))
                // Esforço baixo: tradução é tarefa simples e sensível à latência; saída em JSON estruturado.
                .putAdditionalBodyProperty(
                    "output_config",
                    JsonValue.from(mapOf("effort" to "low", "format" to mapOf("type" to "json_schema", "schema" to schema))),
                )
                .build()
            val message = try {
                client().beta().messages().create(params)
            } catch (e: UnauthorizedException) {
                throw TranslationException("Chave de API da Anthropic inválida.", e)
            } catch (e: PermissionDeniedException) {
                throw TranslationException("A chave não tem permissão para o modelo ${model()}.", e)
            } catch (e: RateLimitException) {
                throw TranslationException("Limite de uso da API atingido. Tente novamente em instantes.", e)
            } catch (e: AnthropicServiceException) {
                throw TranslationException("Erro do serviço Claude (HTTP ${e.statusCode()}).", e)
            } catch (e: AnthropicIoException) {
                throw TranslationException("Sem conexão com o serviço Claude.", e)
            }
            val stop = message.stopReason().map { it.toString() }.orElse("")
            if (stop.equals("refusal", ignoreCase = true)) {
                throw TranslationException("O modelo recusou traduzir este trecho.")
            }
            val text = message.content().mapNotNull { b -> b.text().map { it.text() }.orElse(null) }.joinToString("")
            if (stop.equals("max_tokens", ignoreCase = true)) {
                throw TranslationException("Resposta truncada (página muito longa).")
            }
            alignResults(texts, LlmPrompt.parse(text))
        }
}

/**
 * Provedor remoto/local genérico para servidores com API Chat Completions compatível com
 * OpenAI (ex.: LM Studio ou Ollama rodando no seu computador). URL, modelo e chave são do usuário.
 */
class OpenAiCompatibleTranslator(
    private val baseUrl: () -> String,
    private val model: () -> String,
    private val apiKey: () -> String?,
    private val http: OkHttpClient = OkHttpClient.Builder().callTimeout(120, TimeUnit.SECONDS).build(),
) : Translator {
    override val id = "openai-compat"
    override val contextual = true
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun translate(texts: List<String>, opts: TranslationOptions, ctx: TranslationContext): List<String> =
        withContext(Dispatchers.IO) {
            val url = baseUrl().trim().trimEnd('/')
            if (!url.startsWith("http://") && !url.startsWith("https://")) throw TranslationException("URL do servidor inválida.")
            val m = model().trim()
            if (m.isEmpty()) throw TranslationException("Informe o nome do modelo do servidor compatível com OpenAI.")
            val items = texts.mapIndexed { i, t -> LlmPrompt.Item(i, t) }
            val body = buildJsonObject {
                put("model", m)
                put("temperature", 0.2)
                put("messages", buildJsonArray {
                    add(buildJsonObject { put("role", "system"); put("content", LlmPrompt.systemPrompt(opts, ctx)) })
                    add(buildJsonObject { put("role", "user"); put("content", LlmPrompt.userPrompt(items, ctx)) })
                })
            }.toString()
            val req = Request.Builder().url("$url/chat/completions")
                .post(body.toRequestBody("application/json".toMediaType()))
                .apply { apiKey()?.takeIf { it.isNotBlank() }?.let { header("Authorization", "Bearer $it") } }
                .build()
            val respText = try {
                http.newCall(req).execute().use { r ->
                    if (r.code == 401 || r.code == 403) throw TranslationException("Servidor recusou a chave (HTTP ${r.code}).")
                    if (!r.isSuccessful) throw TranslationException("Servidor respondeu HTTP ${r.code}.")
                    r.body?.string().orEmpty()
                }
            } catch (e: IOException) {
                throw TranslationException("Sem conexão com o servidor de tradução ($url).", e)
            }
            val content = runCatching {
                json.parseToJsonElement(respText).jsonObject["choices"]!!.jsonArray[0].jsonObject["message"]!!
                    .jsonObject["content"]!!.jsonPrimitive.contentOrNull.orEmpty()
            }.getOrElse { throw TranslationException("Resposta do servidor em formato inesperado.") }
            alignResults(texts, LlmPrompt.parse(content))
        }

    @Suppress("unused")
    private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull
}
