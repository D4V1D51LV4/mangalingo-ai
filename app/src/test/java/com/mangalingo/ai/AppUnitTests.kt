package com.mangalingo.ai

import com.mangalingo.ai.browser.UrlUtils
import com.mangalingo.ai.translation.OpenAiCompatibleTranslator
import com.mangalingo.ai.translation.TranslationException
import com.mangalingo.ai.translation.alignResults
import com.mangalingo.core.translation.TranslationContext
import com.mangalingo.core.translation.TranslationOptions
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class UrlUtilsTest {
    @Test fun keepsFullUrls() {
        assertEquals("https://example.com/a?b=1", UrlUtils.toUrl("https://example.com/a?b=1"))
        assertEquals("http://site.test", UrlUtils.toUrl("  http://site.test "))
    }

    @Test fun addsHttpsToDomains() {
        assertEquals("https://example.com", UrlUtils.toUrl("example.com"))
        assertEquals("https://sub.example.org/path", UrlUtils.toUrl("sub.example.org/path"))
    }

    @Test fun searchesFreeText() {
        assertEquals("https://duckduckgo.com/?q=one+piece+manga", UrlUtils.toUrl("one piece manga"))
    }

    @Test fun secureFlag() {
        assertTrue(UrlUtils.isSecure("https://a.b"))
        assertTrue(!UrlUtils.isSecure("http://a.b"))
    }
}

class AlignResultsTest {
    @Test fun alignsById() {
        assertEquals(listOf("a", "b"), alignResults(listOf("x", "y"), mapOf(1 to "b", 0 to "a")))
    }

    @Test(expected = TranslationException::class)
    fun missingItemIsError() { alignResults(listOf("x", "y"), mapOf(0 to "a")) }

    @Test(expected = TranslationException::class)
    fun emptyIsError() { alignResults(listOf("x"), emptyMap()) }
}

/** Testa o provedor compatível com OpenAI contra um servidor HTTP simulado (sem rede externa). */
class OpenAiCompatibleTranslatorTest {
    private val opts = TranslationOptions("en", "pt")

    @Test fun parsesChatCompletionResponse() = runTest {
        val server = MockWebServer()
        val content = "{\\\"translations\\\":[{\\\"id\\\":0,\\\"text\\\":\\\"Olá\\\"},{\\\"id\\\":1,\\\"text\\\":\\\"Tchau\\\"}]}"
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"$content"}}]}"""))
        server.start()
        val t = OpenAiCompatibleTranslator({ server.url("/v1").toString() }, { "modelo-teste" }, { "chave" })
        val out = t.translate(listOf("Hello", "Bye"), opts, TranslationContext(glossary = mapOf("Luffy" to "Luffy")))
        assertEquals(listOf("Olá", "Tchau"), out)
        val req = server.takeRequest()
        assertEquals("/v1/chat/completions", req.path)
        assertEquals("Bearer chave", req.getHeader("Authorization"))
        val body = req.body.readUtf8()
        assertTrue(body.contains("modelo-teste") && body.contains("Luffy => Luffy"))
        server.shutdown()
    }

    @Test fun httpErrorBecomesTranslationException() = runTest {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(401))
        server.start()
        val t = OpenAiCompatibleTranslator({ server.url("/v1").toString() }, { "m" }, { "errada" })
        try {
            t.translate(listOf("Hello"), opts, TranslationContext())
            fail("deveria lançar")
        } catch (e: TranslationException) {
            assertTrue(e.message!!.contains("401"))
        }
        server.shutdown()
    }

    @Test fun invalidConfigurationIsReported() = runTest {
        val t = OpenAiCompatibleTranslator({ "ftp://x" }, { "m" }, { null })
        try { t.translate(listOf("a"), opts, TranslationContext()); fail() } catch (e: TranslationException) { assertTrue(e.message!!.contains("URL")) }
    }
}
