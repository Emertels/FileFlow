package com.fileflow.app.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fileflow.app.AppLog
import com.fileflow.app.FileFlowApp
import com.fileflow.core.data.AppSettings
import com.fileflow.core.model.DeviceInfo
import com.fileflow.core.model.DiscoveredDevice
import com.fileflow.core.model.DuplicatePolicy
import com.fileflow.core.model.FileMeta
import com.fileflow.core.model.HistoryEntry
import com.fileflow.core.model.TrustedDevice
import com.fileflow.core.pairing.PairingCodec
import com.fileflow.core.pairing.PairingPayload
import com.fileflow.core.storage.UriSendSource
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Dispositivo alvo de um envio, com o método de autenticação escolhido. */
data class SendTarget(
    val host: String,
    val port: Int,
    val name: String,
    /** Impressão do certificado quando o aparelho já é confiável. */
    val pinFingerprint: String? = null,
    /** Token lido do QR code (pareamento direto). */
    val token: String? = null,
    /** Código numérico digitado manualmente. */
    val pairCode: String? = null,
)

/** Item da galeria/coleções para envio a partir da TV. */
data class MediaEntry(
    val uri: Uri,
    val name: String,
    val size: Long,
)

/**
 * Estado compartilhado por celular e TV. As interfaces adaptam a apresentação;
 * a lógica vive aqui.
 */
class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val graph = FileFlowApp.graph

    val settings = MutableStateFlow(AppSettings())
    val transfers = graph.engine.transfers

    /**
     * Tag de idioma em vigor, lida sincronamente da preferência espelhada
     * (LocaleHelper) e atualizada ao vivo. A UI observa este fluxo e aplica
     * o idioma em tempo real, sem recriar a tela.
     */
    private val _languageTag = MutableStateFlow(com.fileflow.app.LocaleHelper.getLanguage(application))
    val languageTag = _languageTag.asStateFlow()
    val incomingRequest = graph.incoming.request
    val savedFiles = graph.incoming.savedFiles

    private val _devices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())
    val devices = _devices.asStateFlow()

    private val _trusted = MutableStateFlow<List<TrustedDevice>>(emptyList())
    val trusted = _trusted.asStateFlow()

    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val history = _history.asStateFlow()

    private val _isReceiving = MutableStateFlow(false)
    val isReceiving = _isReceiving.asStateFlow()

    /** Payload do QR e código numérico quando o receptor está aguardando. */
    private val _pairingInfo = MutableStateFlow<PairingPayload?>(null)
    val pairingInfo = _pairingInfo.asStateFlow()

    private val _networkOnline = MutableStateFlow(true)
    val networkOnline = _networkOnline.asStateFlow()

    private var discoveryJob: Job? = null
    private var sweepJob: Job? = null

    /** URIs pendentes vindas do menu Compartilhar. */
    var pendingShareUris: List<Uri>? = null

    /** Fluxo do compartilhamento: a UI navega para o envio ao receber. */
    private val _sharedUris = MutableStateFlow<List<Uri>?>(null)
    val sharedUris = _sharedUris.asStateFlow()

    /** Chamado pela Activity ao receber SEND/SEND_MULTIPLE (frio ou onNewIntent). */
    fun intakeShare(uris: List<Uri>) {
        if (uris.isNotEmpty()) _sharedUris.value = uris
    }

    fun consumeSharedUris(): List<Uri>? {
        val value = _sharedUris.value
        _sharedUris.value = null
        return value
    }

    /** Alvo definido pela leitura do QR (usado no fluxo de envio). */
    private val _qrTarget = MutableStateFlow<SendTarget?>(null)
    val qrTarget = _qrTarget.asStateFlow()

    init {
        viewModelScope.launch {
            graph.settingsStore.settings.collect {
                settings.value = it
                _languageTag.value = it.language
                _pairingInfo.value = _pairingInfo.value?.copy(name = graph.displayName)
            }
        }
        // Histórico ao vivo: cada transferência concluída aparece na hora,
        // acumulando com data/hora — sem precisar reabrir a tela.
        viewModelScope.launch {
            graph.engine.historyEvents.collect {
                _history.value = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    graph.historyStore.recent()
                }
            }
        }
        viewModelScope.launch {
            graph.linkMonitor.addListener(object : com.fileflow.core.discovery.LinkMonitor.Listener {
                override fun onNetworkChanged() {
                    _networkOnline.value = graph.linkMonitor.isOnline()
                    if (_networkOnline.value) refreshDevices()
                }
            })
            _networkOnline.value = graph.linkMonitor.isOnline()
        }
        viewModelScope.launch { refreshAll() }
    }

    suspend fun refreshAll() {
        _trusted.value = withContext(Dispatchers.IO) { graph.trustedStore.all() }
        _history.value = withContext(Dispatchers.IO) { graph.historyStore.recent() }
    }

    // ------------------------------------------------------------ descoberta

    fun startDiscovery() {
        if (discoveryJob != null) return
        refreshDevices()
        discoveryJob = viewModelScope.launch {
            graph.nsd.startDiscovery(
                selfId = graph.deviceId,
                onFound = { upsertDevice(it) },
                onLost = { id -> _devices.value = _devices.value.filterNot { it.id == id || it.name == id } },
            )
        }
        sweepJob = graph.broadcast.startSweeping(graph.deviceId) { upsertDevice(it) }
    }

    fun stopDiscovery() {
        discoveryJob?.cancel()
        discoveryJob = null
        graph.broadcast.stopSweeping(sweepJob)
        sweepJob = null
    }

    fun refreshDevices() {
        viewModelScope.launch(Dispatchers.IO) {
            // "Dispositivos disponíveis" = só quem está de fato na rede agora
            // (com IP). Confiáveis offline não aparecem como disponíveis.
            val discovered = _devices.value.filter { it.address.isNotBlank() }
            _devices.value = discovered.distinctBy { it.id }
        }
    }

    /** Botão de atualizar: re-varre a rede imediatamente (a automática continua). */
    fun refreshDevicesNow() {
        refreshDevices()
        sweepJob?.cancel()
        sweepJob = graph.broadcast.startSweeping(graph.deviceId) { upsertDevice(it) }
    }

    /** Identidade deste aparelho para exibição separada na Home. */
    val selfName: String get() = graph.displayName
    val selfIsTv: Boolean get() = graph.isTvDevice()

    private fun upsertDevice(device: DiscoveredDevice) {
        val current = _devices.value.toMutableList()
        val idx = current.indexOfFirst { it.id == device.id }
        if (idx >= 0) current[idx] = device else current.add(device)
        _devices.value = current
    }

    /**
     * Aparelho adicionado manualmente por IP/porta — entra na lista de
     * disponíveis na hora e envia como qualquer outro.
     */
    fun addManualDevice(host: String, port: Int) {
        upsertDevice(
            DiscoveredDevice(
                id = "manual-$host:$port",
                name = host,
                address = host,
                port = port,
                isTv = false,
            )
        )
        com.fileflow.app.AppLog.log("NET", "Aparelho manual adicionado: $host:$port")
    }

    // ------------------------------------------------------------- recepção

    fun startReceiving(onResult: (Int) -> Unit) {
        // Fora da thread de UI: o 1º acesso gera a identidade (RSA) — pesado.
        viewModelScope.launch(Dispatchers.Default) {
            val port = runCatching { graph.startReceiving() }.getOrDefault(-1)
            if (port > 0) {
                _isReceiving.value = true
                val self = graph.self
                _pairingInfo.value = PairingPayload(
                    v = 1,
                    id = self.id,
                    name = self.name,
                    host = graph.linkMonitor.localAddresses().firstOrNull() ?: "",
                    port = port,
                    token = graph.engine.pairingState.token ?: "",
                    tv = self.platform == "tv",
                )
            }
            onResult(port)
        }
    }

    fun stopReceiving() {
        graph.stopReceiving()
        _isReceiving.value = false
        _pairingInfo.value = null
    }

    fun respondIncoming(accept: Boolean, policy: DuplicatePolicy = DuplicatePolicy.RENAME) {
        val id = incomingRequest.value?.transferId ?: return
        graph.incoming.respond(id, accept, policy)
    }

    // ---------------------------------------------------------------- envio

    /** Resolve metadados dos URIs escolhidos e devolve os pares meta+uri. */
    suspend fun resolveFiles(uris: List<Uri>): List<Pair<FileMeta, Uri>> =
        withContext(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            uris.mapNotNull { uri ->
                val name = uri.queryName(resolver) ?: "arquivo"
                val size = uri.querySize(resolver) ?: 0L
                FileMeta(
                    id = "f-" + UUID.randomUUID().toString().take(12),
                    name = name,
                    size = size,
                    lastModified = 0L,
                ) to uri
            }
        }

    fun send(target: SendTarget, files: List<Pair<FileMeta, Uri>>) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            runCatching {
                AppLog.log(
                    "SEND",
                    "Envio para ${target.host}:${target.port} (${target.name}): " +
                        "${files.size} arquivo(s), ${files.sumOf { it.first.size }} bytes",
                )
                val pin = target.pinFingerprint
                    ?: graph.trustedStore.all().firstOrNull { it.deviceId == deviceIdGuess(target) }?.fingerprint
                graph.engine.enqueueSend(
                    host = target.host,
                    port = target.port,
                    peerName = target.name,
                    files = files.map { it.first },
                    source = UriSendSource(getApplication(), files.associate { it.first.id to it.second }),
                    pinFingerprint = pin,
                    token = target.token,
                    pairCode = target.pairCode,
                )
            }.onFailure { e ->
                android.util.Log.e("FileFlow", "Falha ao iniciar envio", e)
            }
        }
    }

    /** Envio a partir da TV: converte itens de mídia em metadados e envia. */
    fun sendTv(target: SendTarget, entries: List<MediaEntry>) {
        val pairs = entries.map { entry ->
            FileMeta(
                id = "f-" + UUID.randomUUID().toString().take(12),
                name = entry.name,
                size = entry.size,
            ) to entry.uri
        }
        send(target, pairs)
    }

    private suspend fun deviceIdGuess(target: SendTarget): String = target.name

    fun pauseTransfer(id: String) = graph.engine.pause(id)
    fun resumeTransfer(id: String) = graph.engine.resume(id)
    fun cancelTransfer(id: String) = graph.engine.cancel(id)

    // ----------------------------------------------------------- histórico

    fun clearHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            graph.historyStore.clear()
            _history.value = emptyList()
        }
    }

    /** Limpa itens encerrados da lista + o histórico de uma vez. */
    fun clearTransfers() {
        graph.engine.clearFinished()
        clearHistory()
    }

    /**
     * Instala um APK recebido: resolve o arquivo no destino (MediaStore no
     * Android 10+, pasta pública no 9) e chama o instalador do sistema.
     */
    fun installReceivedApk(name: String): Boolean {
        val context = getApplication<Application>()
        return runCatching {
            kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                val uri: Uri? = if (android.os.Build.VERSION.SDK_INT >= 29) {
                    context.contentResolver.query(
                        android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        arrayOf(android.provider.MediaStore.MediaColumns._ID),
                        "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} = ? AND " +
                            "${android.provider.MediaStore.MediaColumns.IS_PENDING} = 0",
                        arrayOf(name),
                        null,
                    )?.use { c ->
                        if (c.moveToFirst()) android.content.ContentUris.withAppendedId(
                            android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(0),
                        ) else null
                    }
                } else {
                    null
                }
                val target = uri
                    ?: graph.destination.appFallbackDir().let { dir ->
                        java.io.File(dir, name).takeIf { it.exists() }
                    }?.let { file ->
                        // Android 9: file:// exposto derruba o app — usa FileProvider.
                        if (android.os.Build.VERSION.SDK_INT >= 24) {
                            androidx.core.content.FileProvider.getUriForFile(
                                context, context.packageName + ".files", file,
                            )
                        } else {
                            android.net.Uri.fromFile(file)
                        }
                    }
                target != null && com.fileflow.core.storage.FileActions.installApk(context, target).also {
                    AppLog.log("INSTALL", if (it) "Instalador aberto para $name" else "Falha ao abrir instalador para $name")
                }
            }
        }.getOrDefault(false)
    }

    // ------------------------------------------------------- confiáveis

    fun removeTrusted(deviceId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            graph.trustedStore.remove(deviceId)
            _trusted.value = graph.trustedStore.all()
        }
    }

    fun setFavorite(deviceId: String, favorite: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            graph.trustedStore.setFavorite(deviceId, favorite)
            _trusted.value = graph.trustedStore.all()
        }
    }

    fun renameTrusted(deviceId: String, name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            graph.trustedStore.rename(deviceId, name)
            _trusted.value = graph.trustedStore.all()
        }
    }

    // ------------------------------------------------------ configurações

    fun setThemeMode(value: String) = viewModelScope.launch {
        graph.settingsStore.setThemeMode(value)
    }

    fun setLanguage(value: String) {
        // GRAVAÇÃO SÍNCRONA PRIMEIRO: a UI chama recreate() logo depois do
        // clique, e a Activity recriada lê esta preferência em
        // attachBaseContext. Se gravar dentro da coroutine, o recreate
        // ganha a corrida e aplica o idioma antigo (precisaria de 2 toques).
        com.fileflow.app.LocaleHelper.setLanguage(getApplication(), value)
        _languageTag.value = value
        viewModelScope.launch {
            graph.settingsStore.setLanguage(value)
        }
    }

    fun setDeviceName(value: String?) = viewModelScope.launch {
        graph.settingsStore.setDeviceName(value)
    }

    fun setDestination(uri: Uri?) {
        viewModelScope.launch {
            if (uri != null) {
                runCatching {
                    getApplication<Application>().contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
            }
            graph.destination.setDestination(uri)
            graph.settingsStore.setDestinationUri(uri?.toString())
        }
    }

    fun setDuplicatePolicy(value: String) = viewModelScope.launch {
        graph.settingsStore.setDuplicatePolicy(value)
    }

    fun setAutoAcceptTrusted(value: Boolean) = viewModelScope.launch {
        graph.settingsStore.setAutoAcceptTrusted(value)
    }

    /** Decodifica o conteúdo escaneado do QR; nulo se não for FileFlow. */
    fun decodeQr(text: String): PairingPayload? = PairingCodec.decode(text)

    /** Chamado quando um QR válido foi escaneado na câmera. */
    fun onQrScanned(text: String) {
        val payload = PairingCodec.decode(text) ?: return
        _qrTarget.value = SendTarget(
            host = payload.host,
            port = payload.port,
            name = payload.name,
            token = payload.token,
        )
    }

    /** Código numérico de pareamento exibido no receptor atual. */
    fun currentPairCode(): String? = graph.engine.pairingState.code

    /** Endereços IP locais, para exibição na tela de recepção. */
    fun localAddresses(): List<String> = graph.linkMonitor.localAddresses()

    /** Texto de diagnóstico (crash.log) para o botão de relatório. */
    fun diagnosticsText(): String = runCatching {
        val ctx = getApplication<Application>()
        val currentSettings = settings.value
        val build = StringBuilder()
        build.appendLine("=== FileFlow — diagnóstico ===")
        build.appendLine("App: v" + com.fileflow.app.BuildConfig.VERSION_NAME)
        build.appendLine("Aparelho: " + android.os.Build.MODEL +
            " (Android " + android.os.Build.VERSION.RELEASE + ", SDK " + android.os.Build.VERSION.SDK_INT + ")")
        build.appendLine("Data/hora: " + java.text.SimpleDateFormat(
            "dd/MM/yy HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date()))
        build.appendLine("Idioma: ${currentSettings.language} · Tema: ${currentSettings.themeMode}")
        build.appendLine("Rede: " + (if (graph.linkMonitor.isOnline()) "online" else "sem rede") +
            " · IPs: " + graph.linkMonitor.localAddresses().joinToString(", "))
        build.appendLine("Recepção ativa: " + graph.engine.isServerRunning())
        build.appendLine("Detectados agora: ${_devices.value.size} · Confiáveis: ${_trusted.value.size}")
        val hist = graph.historyStore.recent(10)
        build.appendLine()
        build.appendLine("--- Últimas transferências (${hist.size}) ---")
        hist.forEach { h ->
            build.appendLine(
                "${java.text.SimpleDateFormat("dd/MM/yy HH:mm", java.util.Locale.getDefault())
                    .format(java.util.Date(h.finishedAt))} · ${h.direction} · ${h.peerName} · " +
                    "${h.state} · ${h.fileCount} arquivo(s) · ${h.totalBytes} bytes"
            )
        }
        build.appendLine()
        build.appendLine("--- Registro interno ---")
        build.appendLine(com.fileflow.app.AppLog.dump())
        val crash = java.io.File(ctx.filesDir, "crash.log")
        if (crash.exists() && crash.length() > 0) {
            build.appendLine()
            build.appendLine("--- Crash ---")
            build.appendLine(crash.readText().take(6000))
        }
        build.toString()
    }.getOrDefault("FileFlow — falha ao gerar o diagnóstico")

    /** Rótulo da pasta de destino atual. */
    fun destinationLabel(): String = graph.destination.describeDestination()

    /** Impressão TLS registrada para um aparelho confiável, se houver. */
    fun fingerprintFor(deviceId: String): String? =
        trusted.value.firstOrNull { it.deviceId == deviceId }?.fingerprint

    private fun Uri.queryName(resolver: android.content.ContentResolver): String? =
        runCatching {
            resolver.query(this, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()

    private fun Uri.querySize(resolver: android.content.ContentResolver): Long? =
        runCatching {
            resolver.query(this, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getLong(0) else null
            }
        }.getOrNull()
}
