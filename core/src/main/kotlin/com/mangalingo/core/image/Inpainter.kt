package com.mangalingo.core.image

import com.mangalingo.core.model.RenderMode
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Imagem ARGB mutável simples (independente do Android) para permitir testes na JVM.
 */
class ArgbImage(val width: Int, val height: Int, val pixels: IntArray = IntArray(width * height)) {
    init { require(pixels.size == width * height) }
    operator fun get(x: Int, y: Int) = pixels[y * width + x]
    operator fun set(x: Int, y: Int, v: Int) { pixels[y * width + x] = v }

    fun crop(x0: Int, y0: Int, w: Int, h: Int): ArgbImage {
        val out = ArgbImage(w, h)
        for (y in 0 until h) System.arraycopy(pixels, (y0 + y) * width + x0, out.pixels, y * w, w)
        return out
    }

    fun copy() = ArgbImage(width, height, pixels.copyOf())
}

fun argb(a: Int, r: Int, g: Int, b: Int) = (a shl 24) or (r shl 16) or (g shl 8) or b
fun red(c: Int) = (c shr 16) and 0xFF
fun green(c: Int) = (c shr 8) and 0xFF
fun blue(c: Int) = c and 0xFF

fun colorDistance(a: Int, b: Int): Float {
    val dr = red(a) - red(b); val dg = green(a) - green(b); val db = blue(a) - blue(b)
    return sqrt((dr * dr + dg * dg + db * db).toFloat())
}

fun luminance(c: Int): Float = (0.2126f * red(c) + 0.7152f * green(c) + 0.0722f * blue(c)) / 255f

fun toHex(c: Int): String = String.format("#%02x%02x%02x", red(c), green(c), blue(c))

data class BackgroundInfo(
    val color: Int,
    /** Desvio médio da cor no anel ao redor do texto (0 = fundo perfeitamente liso). */
    val deviation: Float,
    /** Fração dos pixels do anel próximos da cor de fundo. */
    val uniformity: Float,
) {
    val textColor: Int get() = if (luminance(color) > 0.5f) argb(255, 17, 17, 17) else argb(255, 250, 250, 250)
}

data class InpaintResult(
    val patch: ArgbImage,
    val mode: RenderMode,
    val background: BackgroundInfo,
    /** Fração da área do patch marcada como texto. */
    val maskCoverage: Float,
)

/**
 * Remoção local de texto para fundos simples (balões lisos/gradientes suaves):
 * 1. estima a cor do fundo pelo anel ao redor da caixa do texto;
 * 2. gera máscara de pixels que divergem do fundo (traços do texto) e a dilata;
 * 3. preenche a máscara por difusão em camadas ("onion peel"), interpolando vizinhos conhecidos.
 * Para fundos complexos recomenda o modo CARD (sobreposição) em vez de restauração destrutiva.
 * A imagem de entrada nunca é alterada: o resultado é uma cópia recortada.
 */
object Inpainter {

    fun analyzeBackground(img: ArgbImage, x0: Int, y0: Int, x1: Int, y1: Int, ring: Int = 3): BackgroundInfo {
        val l = max(0, x0); val t = max(0, y0); val r = min(img.width - 1, x1); val b = min(img.height - 1, y1)
        if (r < l || b < t) return BackgroundInfo(argb(255, 255, 255, 255), 255f, 0f)
        // Amostras do anel em arrays primitivos (sem boxing).
        val cap = 2 * ring * ((r - l + 1) + (b - t + 1)) + 16
        var samples = IntArray(cap); var n = 0
        for (y in t..b) for (x in l..r) {
            val inRing = x - l < ring || r - x < ring || y - t < ring || b - y < ring
            if (inRing) { if (n == samples.size) samples = samples.copyOf(n * 2); samples[n++] = img[x, y] }
        }
        if (n == 0) return BackgroundInfo(argb(255, 255, 255, 255), 255f, 0f)
        val rs = IntArray(n) { red(samples[it]) }.also { it.sort() }
        val gs = IntArray(n) { green(samples[it]) }.also { it.sort() }
        val bs = IntArray(n) { blue(samples[it]) }.also { it.sort() }
        val median = argb(255, rs[n / 2], gs[n / 2], bs[n / 2])
        var dev = 0f; var close = 0
        for (i in 0 until n) {
            val d = colorDistance(samples[i], median)
            dev += d
            if (d < 40f) close++
        }
        return BackgroundInfo(median, dev / n, close.toFloat() / n)
    }

    fun process(
        img: ArgbImage,
        x0: Int, y0: Int, x1: Int, y1: Int,
        textThreshold: Float = 70f,
        dilate: Int = 3,
        maxDeviation: Float = 22f,
        minUniformity: Float = 0.82f,
    ): InpaintResult {
        val l = max(0, x0); val t = max(0, y0); val r = min(img.width, x1); val b = min(img.height, y1)
        val w = max(1, r - l); val h = max(1, b - t)
        val bg = analyzeBackground(img, l, t, r - 1, b - 1)
        val patch = img.crop(l, t, w, h)
        val simple = bg.deviation <= maxDeviation && bg.uniformity >= minUniformity
        if (!simple) return InpaintResult(patch, RenderMode.CARD, bg, 0f)

        // Máscara: pixels distantes da cor de fundo.
        var mask = BooleanArray(w * h)
        for (i in mask.indices) mask[i] = colorDistance(patch.pixels[i], bg.color) > textThreshold
        repeat(dilate) { mask = dilateMask(mask, w, h) }
        // Pixels intermediários (antisserrilhado) também entram para evitar halos.
        for (i in mask.indices) if (!mask[i] && colorDistance(patch.pixels[i], bg.color) > textThreshold * 0.3f) mask[i] = true
        val coverage = mask.count { it }.toFloat() / mask.size
        // Se quase tudo virou máscara, o "fundo" não é confiável (ex.: arte escura).
        if (coverage > 0.6f) return InpaintResult(patch, RenderMode.CARD, bg, coverage)

        fill(patch, mask, bg.color)
        return InpaintResult(patch, RenderMode.INPAINT, bg, coverage)
    }

    fun dilateMask(mask: BooleanArray, w: Int, h: Int): BooleanArray {
        val out = mask.copyOf()
        for (y in 0 until h) for (x in 0 until w) {
            if (mask[y * w + x]) continue
            var hit = false
            loop@ for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx; val ny = y + dy
                if (nx in 0 until w && ny in 0 until h && mask[ny * w + nx]) { hit = true; break@loop }
            }
            if (hit) out[y * w + x] = true
        }
        return out
    }

    /** Preenche a máscara por camadas a partir das bordas conhecidas (sem alocações por pixel). */
    fun fill(img: ArgbImage, mask: BooleanArray, fallback: Int) {
        val w = img.width; val h = img.height
        val unknown = mask.copyOf()
        var remaining = 0
        for (i in unknown.indices) if (unknown[i]) remaining++
        val updIdx = IntArray(remaining)
        val updColor = IntArray(remaining)
        var guard = 0
        // Índices ainda desconhecidos (lista compacta, reduzida a cada camada).
        var pending = IntArray(remaining).also { arr -> var k = 0; for (i in unknown.indices) if (unknown[i]) arr[k++] = i }
        var pendingCount = remaining
        while (pendingCount > 0 && guard++ < w + h) {
            var nu = 0
            for (p in 0 until pendingCount) {
                val idx = pending[p]
                val x = idx % w; val y = idx / w
                var sr = 0; var sg = 0; var sb = 0; var n = 0
                for (dy in -1..1) {
                    val ny = y + dy
                    if (ny < 0 || ny >= h) continue
                    for (dx in -1..1) {
                        if (dx == 0 && dy == 0) continue
                        val nx = x + dx
                        if (nx < 0 || nx >= w) continue
                        val ni = ny * w + nx
                        if (unknown[ni]) continue
                        val c = img.pixels[ni]
                        sr += (c shr 16) and 0xFF; sg += (c shr 8) and 0xFF; sb += c and 0xFF; n++
                    }
                }
                if (n > 0) { updIdx[nu] = idx; updColor[nu] = argb(255, sr / n, sg / n, sb / n); nu++ }
            }
            if (nu == 0) break
            for (k in 0 until nu) { img.pixels[updIdx[k]] = updColor[k]; unknown[updIdx[k]] = false }
            var np = 0
            for (p in 0 until pendingCount) { val idx = pending[p]; if (unknown[idx]) pending[np++] = idx }
            pendingCount = np
        }
        if (pendingCount > 0) for (p in 0 until pendingCount) img.pixels[pending[p]] = fallback
    }

    /** Diferença média absoluta de luminância entre duas imagens do mesmo tamanho (para testes/qualidade). */
    fun meanAbsDiff(a: ArgbImage, b: ArgbImage): Float {
        require(a.width == b.width && a.height == b.height)
        var s = 0f
        for (i in a.pixels.indices) s += abs(luminance(a.pixels[i]) - luminance(b.pixels[i]))
        return s / a.pixels.size
    }
}
