package com.mangalingo.core

import com.mangalingo.core.image.ArgbImage
import com.mangalingo.core.image.Inpainter
import com.mangalingo.core.image.argb
import com.mangalingo.core.layout.TextFitter
import com.mangalingo.core.model.Box
import com.mangalingo.core.model.OcrLine
import com.mangalingo.core.model.RenderMode
import com.mangalingo.core.ocr.BubbleGrouper
import com.mangalingo.core.ocr.Coordinates
import com.mangalingo.core.ocr.PageAnalyzer
import com.mangalingo.core.ocr.ReadingDirection
import com.mangalingo.core.ocr.ReadingOrder
import com.mangalingo.core.ocr.Tiling
import com.mangalingo.core.text.TextUtils
import com.mangalingo.core.translation.CacheKeys
import com.mangalingo.core.translation.Glossary
import com.mangalingo.core.translation.Languages
import com.mangalingo.core.translation.LlmPrompt
import com.mangalingo.core.translation.TranslationContext
import com.mangalingo.core.translation.TranslationOptions
import com.mangalingo.core.translation.TranslationStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleGrouperTest {
    private fun line(t: String, l: Float, top: Float, r: Float, b: Float, c: Float = 0.9f) = OcrLine(t, Box(l, top, r, b), c)

    @Test fun groupsStackedLinesOfOneBubbleAndSeparatesDistantBubble() {
        val lines = listOf(
            line("WHERE ARE", 100f, 100f, 220f, 120f),
            line("YOU GOING?", 95f, 124f, 225f, 144f),
            line("HOME.", 600f, 400f, 660f, 420f),
        )
        val blocks = BubbleGrouper().group(lines)
        assertEquals(2, blocks.size)
        val big = blocks.first { it.lines.size == 2 }
        assertEquals("WHERE ARE YOU GOING?", big.text)
        assertEquals(Box(95f, 100f, 225f, 144f), big.box)
    }

    @Test fun doesNotMergeLinesWithVeryDifferentFontSizes() {
        val lines = listOf(line("BOOM", 100f, 100f, 400f, 200f), line("small text", 120f, 205f, 220f, 220f))
        assertEquals(2, BubbleGrouper().group(lines).size)
    }

    @Test fun verticalJapaneseColumnsReadRightToLeft() {
        val lines = listOf(
            line("ありがとう", 100f, 100f, 120f, 220f), // coluna da esquerda (lida por último)
            line("本当に", 125f, 100f, 145f, 175f),      // coluna da direita (lida primeiro)
        )
        val blocks = BubbleGrouper().group(lines)
        assertEquals(1, blocks.size)
        assertTrue(blocks[0].vertical)
        assertEquals("本当にありがとう", blocks[0].text)
    }

    @Test fun mergesDuplicatedLinesFromOverlappingTiles() {
        val lines = listOf(line("HELLO THERE", 10f, 10f, 110f, 30f), line("HELLO THERE", 11f, 11f, 111f, 31f))
        assertEquals(1, Tiling.dedupe(lines).size)
    }
}

class LayoutTest {
    private fun block(id: Int, l: Float, t: Float) = com.mangalingo.core.model.TextBlock(id, emptyList(), Box(l, t, l + 50f, t + 30f), false, "x$id", 0.9f)

    @Test fun mangaOrderIsRightToLeftWithinRows() {
        val blocks = listOf(block(0, 10f, 10f), block(1, 300f, 15f), block(2, 100f, 300f))
        val order = ReadingOrder.sort(blocks, ReadingDirection.RTL).map { it.id }
        assertEquals(listOf(1, 0, 2), order)
    }

    @Test fun webtoonOrderIsLeftToRight() {
        val blocks = listOf(block(0, 300f, 10f), block(1, 10f, 12f))
        assertEquals(listOf(1, 0), ReadingOrder.sort(blocks, ReadingDirection.LTR).map { it.id })
    }

    @Test fun normalizeAndDenormalizeRoundTrip() {
        val b = Box(100f, 50f, 300f, 150f)
        val n = Coordinates.normalize(b, 1000, 500)
        assertEquals(0.1f, n.x, 1e-6f); assertEquals(0.1f, n.y, 1e-6f)
        assertEquals(0.2f, n.w, 1e-6f); assertEquals(0.2f, n.h, 1e-6f)
        assertEquals(b, Coordinates.denormalize(n, 1000, 500))
        val css = Coordinates.toCss(n, 10f, 20f, 500f, 250f)
        assertEquals(Box(60f, 45f, 160f, 95f), css)
    }

    @Test fun normalizeClampsOutOfBounds() {
        val n = Coordinates.normalize(Box(-10f, -10f, 2000f, 600f), 1000, 500)
        assertEquals(0f, n.x); assertEquals(1f, n.w); assertEquals(1f, n.h)
    }

    @Test fun tilesCoverWholeHeightWithOverlap() {
        val tiles = Tiling.tiles(5000, 2000, 200)
        assertEquals(0, tiles.first().top)
        assertEquals(5000, tiles.last().bottom)
        for (i in 1 until tiles.size) assertEquals(tiles[i - 1].bottom - 200, tiles[i].top)
        assertEquals(listOf(Tiling.Tile(0, 800)), Tiling.tiles(800, 2000, 200))
    }

    @Test fun textFitterShrinksLongTextAndRespectsBox() {
        val f = TextFitter(TextFitter::estimatedMeasure)
        val short = f.fit("Oi", 200f, 100f, 6f, 40f)
        val long = f.fit("Esta é uma tradução bem mais longa que precisa caber no balão", 200f, 100f, 6f, 40f)
        assertTrue(short.fits && long.fits)
        assertTrue(long.fontSize < short.fontSize)
        assertTrue(long.lines.size * long.fontSize * 1.18f <= 100f)
        long.lines.forEach { assertTrue(TextFitter.estimatedMeasure(it, long.fontSize) <= 200.5f) }
    }

    @Test fun pageAnalyzerFiltersNoiseAndFlagsLowConfidence() {
        val lines = listOf(
            OcrLine("I CAN'T BELIEVE IT", Box(50f, 50f, 250f, 70f), 0.95f),
            OcrLine("12", Box(480f, 960f, 500f, 980f), 0.99f),
            OcrLine("blurry", Box(50f, 600f, 150f, 620f), 0.2f),
        )
        val res = PageAnalyzer().analyze(lines, 500, 1000, "en", 0.5f)
        assertEquals(2, res.size)
        assertEquals("I can't believe it", res[0].sourceText)
        assertFalse(res[0].lowConfidence)
        assertTrue(res[1].lowConfidence)
    }
}

class TextUtilsTest {
    @Test fun joinLatinWithHyphenation() {
        assertEquals("translation is hard", TextUtils.joinLines(listOf("trans-", "lation is", "hard")))
    }

    @Test fun joinCjkWithoutSpaces() {
        assertEquals("今日はいい天気", TextUtils.joinLines(listOf("今日は", "いい天気")))
    }

    @Test fun joinKoreanWithSpaces() {
        assertEquals("안녕하세요 반갑습니다", TextUtils.joinLines(listOf("안녕하세요", "반갑습니다")))
    }

    @Test fun capsNormalization() {
        assertEquals("What? I'm here. Are you ok?", TextUtils.normalizeCaps("WHAT? I'M HERE. ARE YOU OK?"))
        assertEquals("Mixed Case stays", TextUtils.normalizeCaps("Mixed Case stays"))
    }

    @Test fun meaningful() {
        assertFalse(TextUtils.isMeaningful("!!"))
        assertFalse(TextUtils.isMeaningful("a"))
        assertTrue(TextUtils.isMeaningful("ok"))
        assertTrue(TextUtils.isMeaningful("え"))
    }

    @Test fun whitespaceSplit() {
        assertEquals(Triple("  ", "Hello world", "\n"), TextUtils.splitWhitespace("  Hello world\n"))
    }
}

class TranslationCoreTest {
    @Test fun cacheKeyDependsOnAllInputs() {
        val a = CacheKeys.text("hi", "en", "pt", TranslationStyle.NATURAL, "mlkit")
        assertEquals(a, CacheKeys.text("hi", "en", "pt", TranslationStyle.NATURAL, "mlkit"))
        assertNotEquals(a, CacheKeys.text("hi", "en", "pt", TranslationStyle.FAITHFUL, "mlkit"))
        assertNotEquals(a, CacheKeys.text("hi", "ja", "pt", TranslationStyle.NATURAL, "mlkit"))
        assertNotEquals(a, CacheKeys.text("hi", "en", "pt", TranslationStyle.NATURAL, "claude"))
        assertEquals(64, a.length)
    }

    @Test fun glossaryProtectsAndRestores() {
        val g = Glossary(mapOf("Luffy" to "Luffy", "Straw Hat" to "Chapéu de Palha"))
        val p = g.protect("Straw Hat Luffy is here")
        assertFalse(p.text.contains("Luffy"))
        assertEquals(2, p.slots.size)
        val restored = g.restore(p.text.replace("is here", "está aqui"), p.slots)
        assertEquals("Chapéu de Palha Luffy está aqui", restored)
    }

    @Test fun glossaryParse() {
        assertEquals(mapOf("Senpai" to "Veterano", "鬼" to "Oni"), Glossary.parse("Senpai = Veterano\n\ninvalid\n鬼=Oni"))
    }

    @Test fun llmParseTolerant() {
        val r = LlmPrompt.parse("```json\n{\"translations\":[{\"id\":0,\"text\":\"Olá\"},{\"id\":\"1\",\"text\":\"Tchau\"}]}\n```")
        assertEquals(mapOf(0 to "Olá", 1 to "Tchau"), r)
        assertTrue(LlmPrompt.parse("sem json").isEmpty())
    }

    @Test fun promptContainsGlossaryAndContext() {
        val opts = TranslationOptions("ja", "pt", TranslationStyle.NATURAL, keepHonorifics = true)
        val ctx = TranslationContext(previous = listOf("こんにちは" to "Olá"), glossary = mapOf("鬼" to "Oni"))
        val sys = LlmPrompt.systemPrompt(opts, ctx)
        assertTrue(sys.contains("鬼 => Oni"))
        assertTrue(sys.contains("honoríficos"))
        val user = LlmPrompt.userPrompt(listOf(LlmPrompt.Item(0, "ありがとう")), ctx)
        assertTrue(user.contains("\"Olá\""))
        assertTrue(user.contains("ありがとう"))
    }

    @Test fun languageNormalize() {
        assertEquals("zh", Languages.normalize("zh-TW"))
        assertEquals(null, Languages.normalize("ja-Latn"))
        assertEquals(null, Languages.normalize("und"))
        assertEquals("pt", Languages.normalize("pt_BR"))
    }
}

class InpainterTest {
    private fun bubbleWithText(): ArgbImage {
        val img = ArgbImage(120, 60)
        val white = argb(255, 250, 250, 250)
        img.pixels.fill(white)
        // "Texto" preto: barras de 2px.
        for (y in 20..40) for (x in 30..90) if ((x / 3) % 2 == 0) img[x, y] = argb(255, 10, 10, 10)
        return img
    }

    @Test fun removesTextOnPlainBubble() {
        val img = bubbleWithText()
        val original = img.copy()
        val res = Inpainter.process(img, 10, 10, 110, 50)
        assertEquals(RenderMode.INPAINT, res.mode)
        // Original intacto.
        assertTrue(original.pixels.contentEquals(img.pixels))
        // Patch praticamente branco.
        val clean = ArgbImage(res.patch.width, res.patch.height).also { it.pixels.fill(argb(255, 250, 250, 250)) }
        assertTrue(Inpainter.meanAbsDiff(res.patch, clean) < 0.02f)
        assertTrue(res.maskCoverage > 0.05f)
    }

    @Test fun complexBackgroundFallsBackToCard() {
        val img = ArgbImage(100, 100)
        val rnd = java.util.Random(42)
        for (i in img.pixels.indices) img.pixels[i] = argb(255, rnd.nextInt(256), rnd.nextInt(256), rnd.nextInt(256))
        assertEquals(RenderMode.CARD, Inpainter.process(img, 10, 10, 90, 90).mode)
    }

    @Test fun gradientBackgroundIsInterpolated() {
        val img = ArgbImage(100, 40)
        for (y in 0 until 40) for (x in 0 until 100) { val v = 180 + x / 5; img[x, y] = argb(255, v, v, v) }
        for (y in 15..25) for (x in 40..60) img[x, y] = argb(255, 0, 0, 0)
        val res = Inpainter.process(img, 0, 0, 100, 40)
        assertEquals(RenderMode.INPAINT, res.mode)
        val mid = res.patch[50, 20]
        val expected = 180 + 50 / 5
        assertTrue("valor interpolado ${mid and 0xFF} ~ $expected", kotlin.math.abs((mid and 0xFF) - expected) <= 6)
    }
}

class ColumnSplitterTest {
    @Test fun splitsTwoVerticalColumnsRightToLeft() {
        val img = com.mangalingo.core.image.ArgbImage(100, 120)
        img.pixels.fill(argb(255, 255, 255, 255))
        // Coluna direita (x 60..80) e esquerda (x 20..40), com "traços" separados por espaços internos.
        for (y in 10..110) for (x in 60..80) if (y % 12 < 9) img[x, y] = argb(255, 0, 0, 0)
        for (y in 10..80) for (x in 20..40) if (y % 12 < 9 && (x < 27 || x > 33)) img[x, y] = argb(255, 0, 0, 0)
        val cols = com.mangalingo.core.image.ColumnSplitter.split(img, minGap = 8)
        assertEquals(2, cols.size)
        assertTrue(cols[0].first >= 59 && cols[0].last <= 81)
        assertTrue(cols[1].first >= 19 && cols[1].last <= 41)
    }
}
