package com.mangalingo.core.text

object TextUtils {

    fun isCjk(c: Char): Boolean {
        val b = Character.UnicodeBlock.of(c) ?: return false
        return b == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
            b == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
            b == Character.UnicodeBlock.CJK_SYMBOLS_AND_PUNCTUATION ||
            b == Character.UnicodeBlock.HIRAGANA ||
            b == Character.UnicodeBlock.KATAKANA ||
            b == Character.UnicodeBlock.KATAKANA_PHONETIC_EXTENSIONS ||
            b == Character.UnicodeBlock.HALFWIDTH_AND_FULLWIDTH_FORMS ||
            b == Character.UnicodeBlock.HANGUL_SYLLABLES ||
            b == Character.UnicodeBlock.HANGUL_JAMO ||
            b == Character.UnicodeBlock.HANGUL_COMPATIBILITY_JAMO ||
            b == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
    }

    fun isHangul(c: Char): Boolean {
        val b = Character.UnicodeBlock.of(c)
        return b == Character.UnicodeBlock.HANGUL_SYLLABLES || b == Character.UnicodeBlock.HANGUL_JAMO ||
            b == Character.UnicodeBlock.HANGUL_COMPATIBILITY_JAMO
    }

    fun isKana(c: Char): Boolean {
        val b = Character.UnicodeBlock.of(c)
        return b == Character.UnicodeBlock.HIRAGANA || b == Character.UnicodeBlock.KATAKANA ||
            b == Character.UnicodeBlock.KATAKANA_PHONETIC_EXTENSIONS
    }

    /** Proporção de caracteres CJK entre os caracteres "de letra". */
    fun cjkRatio(s: String): Float {
        var letters = 0; var cjk = 0
        for (c in s) {
            if (Character.isLetter(c)) {
                letters++
                if (isCjk(c)) cjk++
            }
        }
        return if (letters == 0) 0f else cjk.toFloat() / letters
    }

    /**
     * Junta linhas de um balão. Para CJK não insere espaços; para escrita latina
     * insere espaço e recompõe palavras hifenizadas no fim da linha.
     */
    fun joinLines(lines: List<String>): String {
        val cleaned = lines.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleaned.isEmpty()) return ""
        val sb = StringBuilder(cleaned[0])
        for (i in 1 until cleaned.size) {
            val next = cleaned[i]
            val prevLast = sb.last()
            val nextFirst = next.first()
            when {
                (isCjk(prevLast) || isCjk(nextFirst)) && !isHangul(prevLast) && !isHangul(nextFirst) -> sb.append(next)
                prevLast == '-' && sb.length >= 2 && Character.isLetter(sb[sb.length - 2]) && Character.isLetter(nextFirst) -> {
                    sb.setLength(sb.length - 1); sb.append(next)
                }
                else -> sb.append(' ').append(next)
            }
        }
        return collapseSpaces(sb.toString())
    }

    fun collapseSpaces(s: String): String = s.replace(Regex("[ \\t\\u00A0]+"), " ").trim()

    /** Converte texto todo em MAIÚSCULAS (típico de balões em inglês) em caixa de frase. */
    fun normalizeCaps(s: String): String {
        var letters = 0; var upper = 0
        for (c in s) if (Character.isLetter(c) && !isCjk(c)) { letters++; if (Character.isUpperCase(c)) upper++ }
        if (letters < 4 || upper.toFloat() / letters < 0.8f) return s
        val lower = s.lowercase()
        val sb = StringBuilder(lower.length)
        var capitalizeNext = true
        for (i in lower.indices) {
            val c = lower[i]
            if (capitalizeNext && Character.isLetter(c)) { sb.append(c.uppercaseChar()); capitalizeNext = false }
            else sb.append(c)
            if (c == '.' || c == '!' || c == '?' || c == '…') capitalizeNext = true
        }
        // Pronome "I" do inglês e contrações (I'm, I'll...).
        return sb.toString().replace(Regex("(?<![\\p{L}])i(?=(['’][a-z]+)?(?![\\p{L}]))")) { "I" }
    }

    /**
     * Indica se o texto parece conteúdo legível que vale a pena traduzir
     * (descarta ruído de OCR, números de página, pontuação isolada).
     */
    fun isMeaningful(s: String): Boolean {
        val t = s.trim()
        if (t.isEmpty()) return false
        var latin = 0; var cjk = 0
        for (c in t) {
            if (Character.isLetter(c)) { if (isCjk(c)) cjk++ else latin++ }
        }
        if (cjk >= 1) return true
        return latin >= 2
    }

    /** Remove acentos (útil para erros de OCR em textos em inglês, ex.: "CITÝ"). */
    fun stripDiacritics(s: String): String =
        java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /** Separa espaços iniciais/finais para que a substituição preserve o layout HTML. */
    fun splitWhitespace(s: String): Triple<String, String, String> {
        val start = s.indexOfFirst { !it.isWhitespace() }
        if (start < 0) return Triple(s, "", "")
        val end = s.indexOfLast { !it.isWhitespace() }
        return Triple(s.substring(0, start), s.substring(start, end + 1), s.substring(end + 1))
    }
}
