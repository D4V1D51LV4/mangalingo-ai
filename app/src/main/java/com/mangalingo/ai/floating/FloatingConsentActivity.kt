package com.mangalingo.ai.floating

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mangalingo.ai.MangaLingoApp
import com.mangalingo.ai.ui.MangaLingoTheme

/**
 * Fluxo de consentimento do modo flutuante, sempre pelas telas oficiais do Android:
 * 1) permissão de sobreposição; 2) notificação (Android 13+); 3) autorização de captura de tela.
 */
class FloatingConsentActivity : ComponentActivity() {
    private var step by mutableIntStateOf(0)
    private var waitingOverlay by mutableStateOf(false)

    private val projection = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK && res.data != null) {
            val i = Intent(this, FloatingTranslateService::class.java)
                .setAction(FloatingTranslateService.ACTION_START)
                .putExtra(FloatingTranslateService.EXTRA_CODE, res.resultCode)
                .putExtra(FloatingTranslateService.EXTRA_DATA, res.data)
            ContextCompat.startForegroundService(this, i)
            moveTaskToBack(true)
        }
        finish()
    }

    private val notifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) { requestProjection() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        waitingOverlay = savedInstanceState?.getBoolean(KEY_WAITING) ?: false
        val autoContinue = intent.getBooleanExtra(EXTRA_RESUME, false)
        if (FloatingTranslateService.running) {
            startService(Intent(this, FloatingTranslateService::class.java).setAction(FloatingTranslateService.ACTION_STOP))
            finish(); return
        }
        val theme = (application as MangaLingoApp).graph.settings.state.value.theme
        setContent {
            MangaLingoTheme(theme) {
                AlertDialog(
                    onDismissRequest = { finish() },
                    title = { Text("Modo flutuante") },
                    text = {
                        Column {
                            Text("Um botão flutuante traduz o que está na tela de outros apps (ex.: seu navegador preferido).")
                            Spacer(Modifier.height(8.dp))
                            Text("• O Android pedirá permissão para sobrepor outros apps e para capturar a tela.")
                            Text("• A captura só ocorre quando você toca no botão; nada é gravado.")
                            Text("• Uma notificação fica visível enquanto o modo estiver ativo; toque em Parar para encerrar.")
                            Text("• Apps com tela protegida podem bloquear a captura. Áudio não é capturado.")
                        }
                    },
                    confirmButton = { TextButton(onClick = { begin() }) { Text(if (waitingOverlay) "Já permiti, continuar" else "Continuar") } },
                    dismissButton = { TextButton(onClick = { finish() }) { Text("Cancelar") } },
                )
            }
        }
        if (autoContinue && savedInstanceState == null) begin()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_WAITING, waitingOverlay)
    }

    override fun onResume() {
        super.onResume()
        // Voltou da tela de sobreposição já com a permissão: segue sem exigir outro toque.
        if (waitingOverlay && Settings.canDrawOverlays(this)) {
            waitingOverlay = false
            markPending(this, false)
            begin()
        }
    }

    private fun begin() {
        if (!Settings.canDrawOverlays(this)) {
            waitingOverlay = true
            // Algumas ROMs (ex.: HyperOS) encerram o processo ao mudar essa permissão;
            // a marca permite retomar o fluxo quando o app for reaberto.
            markPending(this, true)
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        requestProjection()
    }

    private fun requestProjection() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        // O botão traduz qualquer app, então a captura precisa ser da tela inteira. Sem isso,
        // Android 14+ permite "Um único app" e o espelho fica preso ao próprio MangaLingo.
        val intent = if (Build.VERSION.SDK_INT >= 34)
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        else mpm.createScreenCaptureIntent()
        projection.launch(intent)
    }

    companion object {
        const val EXTRA_RESUME = "resume"
        private const val KEY_WAITING = "waitingOverlay"
        private const val PREFS = "floating_consent"
        private const val KEY_PENDING_AT = "pendingOverlayAt"

        private fun markPending(ctx: Context, pending: Boolean) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .apply { if (pending) putLong(KEY_PENDING_AT, System.currentTimeMillis()) else remove(KEY_PENDING_AT) }.apply()
        }

        /** Chamado pela MainActivity: retoma o consentimento se o processo foi reiniciado no meio dele. */
        fun resumeIfPending(ctx: Context): Boolean {
            val prefs = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val at = prefs.getLong(KEY_PENDING_AT, 0L)
            if (at == 0L) return false
            prefs.edit().remove(KEY_PENDING_AT).apply()
            if (System.currentTimeMillis() - at > 10 * 60_000L || !Settings.canDrawOverlays(ctx)) return false
            ctx.startActivity(Intent(ctx, FloatingConsentActivity::class.java).putExtra(EXTRA_RESUME, true))
            return true
        }
    }
}
