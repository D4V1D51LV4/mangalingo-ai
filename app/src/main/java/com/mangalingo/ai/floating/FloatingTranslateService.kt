package com.mangalingo.ai.floating

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.Base64
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.mangalingo.ai.MainActivity
import com.mangalingo.ai.MangaLingoApp
import com.mangalingo.ai.R
import com.mangalingo.ai.image.BlockOut
import com.mangalingo.ai.image.ImageResult
import com.mangalingo.ai.image.PageContext
import com.mangalingo.ai.translation.TranslationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Modo flutuante: serviço em primeiro plano com MediaProjection autorizada pelo usuário.
 * Ao tocar no botão flutuante, captura um quadro da tela, executa OCR + tradução localmente
 * (ou no provedor configurado) e desenha a tradução numa camada de sobreposição.
 */
class FloatingTranslateService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var wm: WindowManager
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var button: TextView? = null
    private var buttonParams: WindowManager.LayoutParams? = null
    private var resultView: ResultView? = null
    private var job: Job? = null
    private var page = PageContext("floating", "", null)
    private val handler = Handler(Looper.getMainLooper())
    private val frameLock = Any()
    // Último quadro recebido. O leitor precisa ser drenado continuamente: se a fila de 2 imagens
    // encher, o produtor para de entregar quadros e acquireLatestImage() devolve uma tela antiga.
    private var latest: Image? = null
    @Volatile private var frameSeq = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACTION_START -> {
                val code = intent.getIntExtra(EXTRA_CODE, 0)
                @Suppress("DEPRECATION") val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_DATA, Intent::class.java) else intent.getParcelableExtra(EXTRA_DATA)
                startInForeground()
                if (data == null) { stopSelf(); return START_NOT_STICKY }
                try {
                    startProjection(code, data)
                    addButton()
                    running = true
                } catch (e: Exception) {
                    Toast.makeText(this, "Não foi possível iniciar a captura de tela", Toast.LENGTH_LONG).show()
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun startInForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.floating_channel), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 1, Intent(this, FloatingTranslateService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 2, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("MangaLingo AI")
            .setContentText(getString(R.string.floating_running))
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.floating_stop), stop)
            .build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(NOTIF_ID, n)
    }

    private fun metrics(): DisplayMetrics {
        val dm = DisplayMetrics()
        if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            dm.widthPixels = b.width(); dm.heightPixels = b.height()
            dm.densityDpi = resources.displayMetrics.densityDpi
        } else @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
        return dm
    }

    @SuppressLint("WrongConstant")
    private fun startProjection(code: Int, data: Intent) {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val mp = mpm.getMediaProjection(code, data) ?: throw IllegalStateException("projeção nula")
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { handler.post { stopSelf() } }
        }, handler)
        val dm = metrics()
        val r = newReader(dm)
        display = mp.createVirtualDisplay("MangaLingoCapture", dm.widthPixels, dm.heightPixels, dm.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, handler)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Rotação: redimensiona a captura para o novo tamanho de tela.
        val d = display ?: return
        val dm = metrics()
        val old = reader
        val r = newReader(dm)
        d.resize(dm.widthPixels, dm.heightPixels, dm.densityDpi)
        d.surface = r.surface
        dropLatest()
        old?.close()
        clearResults()
    }

    @SuppressLint("WrongConstant")
    private fun newReader(dm: DisplayMetrics): ImageReader {
        val r = ImageReader.newInstance(dm.widthPixels, dm.heightPixels, PixelFormat.RGBA_8888, 2)
        r.setOnImageAvailableListener({ rd ->
            val img = runCatching { rd.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            synchronized(frameLock) {
                if (rd !== reader) { img.close(); return@synchronized }
                latest?.close(); latest = img; frameSeq++
            }
        }, handler)
        reader = r
        return r
    }

    private fun dropLatest() = synchronized(frameLock) { latest?.close(); latest = null }

    private fun overlayType() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    @SuppressLint("ClickableViewAccessibility")
    private fun addButton() {
        val size = (56 * resources.displayMetrics.density).toInt()
        val b = TextView(this).apply {
            text = "文A"
            textSize = 17f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#E6FF5C7A")) }
            elevation = 8f
            contentDescription = "Traduzir tela"
        }
        val p = WindowManager.LayoutParams(size, size, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = resources.displayMetrics.widthPixels - size - 24
            y = resources.displayMetrics.heightPixels / 3
        }
        var downX = 0f; var downY = 0f; var startX = 0; var startY = 0; var moved = false; var downTime = 0L
        b.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; startX = p.x; startY = p.y; moved = false; downTime = System.currentTimeMillis(); true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    if (moved) { p.x = startX + dx.toInt(); p.y = startY + dy.toInt(); wm.updateViewLayout(b, p) }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        if (System.currentTimeMillis() - downTime > 700) stopSelf() else onButton()
                    }
                    true
                }
                else -> false
            }
        }
        wm.addView(b, p)
        button = b; buttonParams = p
        Toast.makeText(this, "Toque no botão para traduzir a tela. Segure para encerrar.", Toast.LENGTH_LONG).show()
    }

    private fun onButton() {
        if (job?.isActive == true) return
        if (resultView != null) { clearResults(); return }
        job = scope.launch {
            val b = button ?: return@launch
            val before = frameSeq
            b.visibility = View.INVISIBLE
            // Usa somente um quadro produzido depois de esconder o botão (tela atual, sem o botão).
            delay(120)
            var waited = 120
            while (frameSeq == before && waited < 1500) { delay(40); waited += 40 }
            delay(60)
            val bmp = if (frameSeq == before) null else withCatching { capture() }
            b.visibility = View.VISIBLE
            if (bmp == null) { toast("Captura indisponível: a tela pode estar protegida ou a captura não é da tela inteira"); return@launch }
            b.text = "…"
            try {
                val graph = (application as MangaLingoApp).graph
                page = PageContext("floating", "", null).also { it.script = page.script }
                val res = graph.pipeline.processBitmap(bmp, page)
                when {
                    res.blocks.isEmpty() -> toast("Nenhum texto encontrado nesta tela")
                    res.error != null -> { showResults(res, bmp.width, bmp.height); toast(res.error) }
                    res.blocks.none { it.tr != null } -> toast("O texto desta tela já está no idioma de destino")
                    else -> showResults(res, bmp.width, bmp.height)
                }
            } catch (e: TranslationException) {
                toast(e.message ?: "Falha na tradução")
            } catch (e: Exception) {
                toast("Falha ao processar a tela")
            } finally {
                bmp.recycle()
                b.text = if (resultView != null) "✕" else "文A"
            }
        }
    }

    private inline fun <T> withCatching(f: () -> T): T? = try { f() } catch (_: Exception) { null }

    private fun capture(): Bitmap? = synchronized(frameLock) {
        val img = latest ?: return null
        latest = null
        try {
            val plane = img.planes[0]
            val pixelStride = plane.pixelStride
            val rowPadding = plane.rowStride - pixelStride * img.width
            val padded = Bitmap.createBitmap(img.width + rowPadding / pixelStride, img.height, Bitmap.Config.ARGB_8888)
            padded.copyPixelsFromBuffer(plane.buffer)
            val out = Bitmap.createBitmap(padded, 0, 0, img.width, img.height)
            if (out !== padded) padded.recycle()
            return out
        } finally {
            img.close()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showResults(res: ImageResult, capW: Int, capH: Int) {
        clearResults()
        val v = ResultView(this, res, capW, capH)
        // Camada tocável de propósito: o Android 12+ força opacidade 0,8 em sobreposições que deixam
        // o toque passar (FLAG_NOT_TOUCHABLE), e o texto original apareceria por baixo da tradução.
        // Um toque em qualquer ponto fecha a tradução e devolve a tela ao app de leitura.
        v.setOnTouchListener { _, e -> if (e.action == MotionEvent.ACTION_UP) clearResults(); true }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        wm.addView(v, p)
        resultView = v
        toast("Toque na tela para fechar a tradução")
        // Mantém o botão acima da camada de resultados.
        button?.let { b -> wm.removeView(b); wm.addView(b, buttonParams) }
    }

    private fun clearResults() {
        resultView?.let { runCatching { wm.removeView(it) } }
        resultView = null
        button?.text = "文A"
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onDestroy() {
        running = false
        job?.cancel()
        scope.cancel()
        clearResults()
        button?.let { runCatching { wm.removeView(it) } }
        button = null
        display?.release(); display = null
        dropLatest()
        reader?.close(); reader = null
        projection?.stop(); projection = null
        super.onDestroy()
    }

    /** Camada não interativa que desenha as traduções nas coordenadas capturadas. */
    private class ResultView(ctx: Context, val res: ImageResult, val capW: Int, val capH: Int) : View(ctx) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = Color.parseColor("#D9FF5C7A") }
        private val patches = HashMap<Int, Bitmap>()
        private val loc = IntArray(2)
        private val density = ctx.resources.displayMetrics.density

        init {
            res.blocks.forEach { b ->
                b.patch?.substringAfter(",")?.let { data ->
                    runCatching { Base64.decode(data, Base64.DEFAULT) }.getOrNull()?.let { bytes ->
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { patches[b.i] = it }
                    }
                }
            }
        }

        override fun onDraw(canvas: Canvas) {
            getLocationOnScreen(loc)
            canvas.save()
            canvas.translate(-loc[0].toFloat(), -loc[1].toFloat())
            for (b in res.blocks) draw(canvas, b)
            canvas.restore()
        }

        private fun draw(canvas: Canvas, b: BlockOut) {
            val rect = RectF(b.x * capW, b.y * capH, (b.x + b.w) * capW, (b.y + b.h) * capH)
            val tr = b.tr
            if (b.mode == "low") { canvas.drawRoundRect(rect, 10f, 10f, strokePaint); return }
            if (tr == null) return // já está no idioma de destino ou não traduzido: não cobre o original
            val patch = patches[b.i]
            if (b.mode == "inpaint" && patch != null) canvas.drawBitmap(patch, null, rect, null)
            else {
                bgPaint.color = (Color.parseColor(b.bg) and 0x00FFFFFF) or (0xF2 shl 24)
                canvas.drawRoundRect(rect, 14f, 14f, bgPaint)
            }
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor(b.fg); typeface = Typeface.DEFAULT_BOLD }
            val pad = 3f * density
            val w = (rect.width() - 2 * pad).toInt().coerceAtLeast(10)
            var size = (rect.height() * 0.5f).coerceIn(9f * density, 26f * density)
            var layout: StaticLayout
            while (true) {
                tp.textSize = size
                layout = StaticLayout.Builder.obtain(tr, 0, tr.length, tp, w).setAlignment(Layout.Alignment.ALIGN_CENTER).setLineSpacing(0f, 1.05f).build()
                if (layout.height <= rect.height() - 2 * pad || size <= 7f * density) break
                size *= 0.9f
            }
            canvas.save()
            canvas.translate(rect.left + pad, rect.top + (rect.height() - layout.height) / 2f)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    companion object {
        const val ACTION_START = "com.mangalingo.ai.floating.START"
        const val ACTION_STOP = "com.mangalingo.ai.floating.STOP"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        private const val CHANNEL = "floating"
        private const val NOTIF_ID = 42
        @Volatile var running = false
    }
}
