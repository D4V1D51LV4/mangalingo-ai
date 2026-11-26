package com.mangalingo.core.translation

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest

/** Idiomas suportados como origem e seus nomes em PT-BR. Código BCP-47 simples. */
object Languages {
    const val AUTO = "auto"
    val sources = linkedMapOf(
        AUTO to "Automático",
        "en" to "Inglês",
        "ja" to "Japonês",
        "ko" to "Coreano",
        "zh" to "Chinês",
        "es" to "Espanhol",
        "fr" to "Francês",
        "pt" to "Português",
    )
    val targets = linkedMapOf("pt" to "Português (Brasil)", "en" to "Inglês", "es" to "Espanhol")

    fun displayName(code: String?): String = sources[code] ?: targets[code] ?: (code ?: "?")

    /** Normaliza códigos devolvidos por detectores (ex.: "zh-Latn", "ja-Latn", "pt-BR"). */
    fun normalize(code: String?): String? {
        if (code.isNullOrBlank() || code == "und") return null
        val base = code.substringBefore('-').substringBefore('_').lowercase()
        if (code.endsWith("-Latn")) return null // romanizações não são traduzidas de forma confiável
        return base
    }
}

enum class TranslationStyle(val label: String) {
    FAITHFUL("Fiel ao original"),
    NATURAL("Leitura natural em PT-BR"),
}

data class TranslationOptions(
    val source: String,
    val target: String,
    val style: TranslationStyle = TranslationStyle.NATURAL,
    val keepHonorifics: Boolean = true,
    val translateSfx: Boolean = true,
)

/** Contexto enviado a provedores que suportam tradução contextual. */
data class TranslationContext(
    val previous: List<Pair<String, String>> = emptyList(),
    val pageTitle: String? = null,
    val glossary: Map<String, String> = emptyMap(),
)

object CacheKeys {
    const val PIPELINE_VERSION = 3

    fun sha256(s: String): String = sha256(s.toByteArray(Charsets.UTF_8))

    fun sha256(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).joinToString("") { "%02x".format(it) }
    }

    fun text(text: String, source: String, target: String, style: TranslationStyle, provider: String): String =
        sha256("t|$PIPELINE_VERSION|$provider|$source|$target|${style.name}|$text")

    fun image(imageHash: String, source: String, target: String, provider: String, quality: String): String =
        sha256("i|$PIPELINE_VERSION|$provider|$source|$target|$quality|$imageHash")
}

/**
 * Glossário: protege termos (nomes próprios etc.) substituindo-os por marcadores antes da
 * tradução e restaurando a forma desejada depois. Útil para provedores sem suporte a glossário.
 */
class Glossary(entries: Map<String, String>) {
    private val sorted = entries.filterKeys { it.isNotBlank() }.entries.sortedByDescending { it.key.length }

    data class Protected(val text: String, val slots: List<String>)

    fun protect(text: String): Protected {
        var out = text
        val slots = mutableListOf<String>()
        for ((src, dst) in sorted) {
            val regex = if (src.any { Character.isLetter(it) && it.code < 0x3000 }) {
                Regex("(?<![\\p{L}])" + Regex.escape(src) + "(?![\\p{L}])", RegexOption.IGNORE_CASE)
            } else Regex(Regex.escape(src))
            if (regex.containsMatchIn(out)) {
                out = regex.replace(out) {
                    slots.add(dst)
                    "⟦${slots.size - 1}⟧"
                }
            }
        }
        return Protected(out, slots)
    }

    fun restore(translated: String, slots: List<String>): String {
        var out = translated
        for (i in slots.indices) {
            out = out.replace(Regex("⟦\\s*$i\\s*⟧"), Regex.escapeReplacement(slots[i]))
        }
        return out
    }

    companion object {
        /** Formato de texto: uma entrada por linha, "original = tradução". */
        fun parse(text: String): Map<String, String> = text.lines().mapNotNull { line ->
            val i = line.indexOf('=')
            if (i <= 0) null else {
                val k = line.substring(0, i).trim(); val v = line.substring(i + 1).trim()
                if (k.isEmpty() || v.isEmpty()) null else k to v
            }
        }.toMap()
    }
}

/** Montagem do pedido e interpretação da resposta para provedores LLM. */
object LlmPrompt {

    @Serializable
    data class Item(val id: Int, val text: String)

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun systemPrompt(opts: TranslationOptions, ctx: TranslationContext): String = buildString {
        val target = Languages.targets[opts.target] ?: opts.target
        val source = if (opts.source == Languages.AUTO) "detecte automaticamente o idioma de origem" else "idioma de origem: ${Languages.displayName(opts.source)}"
        appendLine("Você é um tradutor profissional de mangás, manhwas e webtoons. Traduza para $target ($source).")
        appendLine("Os textos são balões/caixas de uma mesma página, na ordem de leitura; use o contexto entre eles para manter coerência de sentido, gênero e tom.")
        when (opts.style) {
            TranslationStyle.FAITHFUL -> appendLine("Estilo: fiel ao original, preservando estrutura e nuances.")
            TranslationStyle.NATURAL -> appendLine("Estilo: leitura natural e fluida em português brasileiro, como uma boa tradução publicada.")
        }
        if (opts.keepHonorifics) appendLine("Mantenha honoríficos (-san, -kun, -chan, -senpai, -nim, hyung, oppa etc.).")
        else appendLine("Adapte honoríficos para equivalentes naturais em português.")
        if (opts.translateSfx) appendLine("Traduza ou adapte onomatopeias.") else appendLine("Mantenha onomatopeias no original.")
        appendLine("Os textos vêm de OCR e podem ter pequenos erros; corrija-os pelo contexto. Seja conciso: a tradução precisa caber no balão.")
        if (ctx.glossary.isNotEmpty()) {
            appendLine("Glossário obrigatório (original => tradução):")
            ctx.glossary.forEach { (k, v) -> appendLine("- $k => $v") }
        }
        appendLine("Responda SOMENTE com JSON no formato {\"translations\":[{\"id\":<número>,\"text\":\"<tradução>\"}]}, com exatamente um item por id recebido.")
    }

    fun userPrompt(items: List<Item>, ctx: TranslationContext): String = buildString {
        if (ctx.pageTitle != null) appendLine("Título da página: ${ctx.pageTitle}")
        if (ctx.previous.isNotEmpty()) {
            appendLine("Contexto anterior (já traduzido, não traduza de novo):")
            ctx.previous.takeLast(12).forEach { (o, t) -> appendLine("- \"$o\" => \"$t\"") }
        }
        appendLine("Textos a traduzir:")
        append(json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Item.serializer()), items))
    }

    /** JSON Schema da resposta (para saídas estruturadas). */
    const val RESPONSE_SCHEMA = """{"type":"object","properties":{"translations":{"type":"array","items":{"type":"object","properties":{"id":{"type":"integer"},"text":{"type":"string"}},"required":["id","text"],"additionalProperties":false}}},"required":["translations"],"additionalProperties":false}"""

    /** Interpreta a resposta do modelo de forma tolerante (texto extra, cercas de código). */
    fun parse(response: String): Map<Int, String> {
        val start = response.indexOf('{'); val end = response.lastIndexOf('}')
        if (start < 0 || end <= start) return emptyMap()
        val body = response.substring(start, end + 1)
        val root = runCatching { json.parseToJsonElement(body) }.getOrNull() ?: return emptyMap()
        val arr: JsonArray = (root as? JsonObject)?.get("translations")?.let { runCatching { it.jsonArray }.getOrNull() } ?: return emptyMap()
        val out = HashMap<Int, String>()
        for (el in arr) {
            val o = runCatching { el.jsonObject }.getOrNull() ?: continue
            val id = o["id"]?.jsonPrimitive?.intOrNull ?: o["id"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: continue
            val text = o["text"]?.jsonPrimitive?.contentOrNull ?: continue
            out[id] = text
        }
        return out
    }
}
