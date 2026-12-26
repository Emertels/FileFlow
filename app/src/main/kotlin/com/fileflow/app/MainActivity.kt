package com.fileflow.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fileflow.app.ui.AppViewModel
import com.fileflow.app.ui.FileFlowRoot
import com.fileflow.app.ui.theme.FileFlowTheme

class MainActivity : ComponentActivity() {

    private var vmRef: AppViewModel? = null

    /** Android 9 e anteriores: salvar direto na pasta Downloads pública. */
    private val storagePermissionLauncher =
        registerForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
        ) { }

    override fun attachBaseContext(newBase: android.content.Context) {
        // O idioma escolhido é aplicado aqui — a preferência é atualizada
        // sincronamente e a Activity é recriada ao trocar de idioma.
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val vm: AppViewModel = viewModel()
            vmRef = vm
            val settings by vm.settings.collectAsState()
            FileFlowTheme(themeMode = settings.themeMode) {
                FileFlowRoot(isTv = FileFlowApp.graph.isTvDevice(), vm = vm)
            }
        }

        intent?.let { handleShareIntent(it) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    /** Arquivos vindos do menu Compartilhar (acao SEND/SEND_MULTIPLE). */
    private fun handleShareIntent(intent: Intent) {
        val uris: List<Uri> = when (intent.action) {
            Intent.ACTION_SEND ->
                @Suppress("DEPRECATION")
                listOfNotNull(intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
            Intent.ACTION_SEND_MULTIPLE ->
                @Suppress("DEPRECATION")
                intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
            else -> emptyList()
        }
        if (uris.isNotEmpty()) {
            vmRef?.intakeShare(uris) ?: run {
                // VM ainda não criada (chamada antes do setContent) — guarda
                // no intake estático para o primeiro digest da UI.
                com.fileflow.app.ui.mobile.ShareIntake.pendingUris = uris
            }
        }
    }

    /**
     * Recepção apenas em primeiro plano — nada rodando em segundo plano,
     * sem notificação fixa (decisão de produto para otimização).
     */
    override fun onStart() {
        super.onStart()
        AppLog.log("LIFE", "App em primeiro plano — recepção ligada")
        if (Build.VERSION.SDK_INT <= 28) {
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(
                this, android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                storagePermissionLauncher.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            }
        }
        FileFlowApp.graph.startReceivingSafe()
    }

    override fun onStop() {
        super.onStop()
        AppLog.log("LIFE", "App saiu de primeiro plano — recepção desligada")
        FileFlowApp.graph.stopReceiving()
    }
}
