package com.mangalingo.ai

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mangalingo.ai.ocr.OcrEngine
import com.mangalingo.core.model.ScriptHint
import com.mangalingo.core.ocr.PageAnalyzer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Executa o OCR real (ML Kit, no aparelho) nas imagens da página de teste embutida e valida
 * texto, agrupamento em balões e ordem de leitura.
 */
@RunWith(AndroidJUnit4::class)
class OcrInstrumentedTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val ocr = OcrEngine()

    private fun bitmap(name: String) = ctx.assets.open("demo/$name").use { BitmapFactory.decodeStream(it) }

    private fun analyze(name: String, script: ScriptHint, lang: String) = runBlocking {
        val bmp = bitmap(name)
        val t0 = System.currentTimeMillis()
        val lines = ocr.recognizeRefined(bmp, script)
        val ms = System.currentTimeMillis() - t0
        lines.forEach { Log.i(TAG, "$name line '${it.text}' box=${it.box} conf=${it.confidence}") }
        val blocks = PageAnalyzer().analyze(lines, bmp.width, bmp.height, lang, 0.3f)
        blocks.forEach { Log.i(TAG, "$name block#${it.block.id} v=${it.block.vertical} '${it.sourceText}' conf=${it.block.confidence}") }
        Log.i(TAG, "$name OCR ${ms}ms, ${lines.size} linhas, ${blocks.size} blocos")
        blocks
    }

    @Test fun englishBubblesAreRecognizedAndGrouped() {
        val blocks = analyze("page_en.png", ScriptHint.LATIN, "en")
        val texts = blocks.map { it.sourceText.lowercase() }
        assertTrue(texts.toString(), texts.any { it.contains("where do you think you") && it.contains("going") })
        assertTrue(texts.toString(), texts.any { it.contains("told you") && it.contains("already") })
        assertTrue(texts.toString(), texts.any { it.contains("find her before") })
        assertTrue(texts.toString(), texts.any { it.contains("meanwhile") })
    }

    @Test fun japaneseHorizontalAndVertical() {
        val blocks = analyze("page_ja.png", ScriptHint.JAPANESE, "ja")
        val texts = blocks.map { it.sourceText }
        assertTrue(texts.toString(), texts.any { it.contains("いい天気") })
        assertTrue(texts.toString(), texts.any { it.contains("学校") })
        // Texto vertical: as duas colunas devem formar um único bloco, lido da direita para a esquerda.
        assertTrue(texts.toString(), texts.any { it.contains("本当に") && it.contains("ありがと") && it.indexOf("本当に") < it.indexOf("ありがと") })
    }

    @Test fun koreanWebtoonStrip() {
        val blocks = analyze("webtoon_ko.png", ScriptHint.KOREAN, "ko")
        val texts = blocks.map { it.sourceText }
        assertTrue(texts.toString(), texts.any { it.contains("안녕하세요") })
        assertTrue(texts.toString(), texts.any { it.contains("도와줄게") })
        assertTrue(texts.toString(), blocks.size >= 4)
    }

    companion object { const val TAG = "OcrTest" }
}
