package com.fileflow.core.transport

import com.fileflow.core.model.DeviceInfo
import com.fileflow.core.model.FileMeta
import com.fileflow.core.model.HistoryEntry
import com.fileflow.core.model.TransferDirection
import com.fileflow.core.model.TransferItem
import com.fileflow.core.model.TransferState
import com.fileflow.core.pairing.DeviceIdentity
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex

/**
 * Orquestra transferências de ambos os lados e expõe o estado observável
 * para a interface: lista de itens com progresso, velocidade e ETA.
 *
 * Enfileira por destino (host:porta): um envio por vez para cada aparelho,
 * os demais ficam PENDING até a vez deles.
 */
class TransferEngine(
    private val scope: CoroutineScope,
    private val identityProvider: () -> DeviceIdentity,
    private val selfProvider: () -> DeviceInfo,
    private val trustedStore: TrustedStore,
    private val pendingStore: PendingStore,
) : OutgoingListener, IncomingListener {

    private val _transfers = MutableStateFlow<List<TransferItem>>(emptyList())
    val transfers: StateFlow<List<TransferItem>> = _transfers.asStateFlow()

    /** Eventos de histórico gerados ao final de cada transferência. */
    val historyEvents = MutableSharedFlow<HistoryEntry>(extraBufferCapacity = 32)

    /** Chamado quando um pareamento novo acontece (registrar no armazenamento). */
    var onPairComplete: ((DeviceInfo, String) -> Unit)? = null

    val pairingState = PairingState()
    private var server: IncomingServer? = null
    private var serverPort = -1

    private val outgoing = ConcurrentHashMap<String, OutgoingTransfer>()
    private val destinationLocks = ConcurrentHashMap<String, Mutex>()
    private val startedAt = ConcurrentHashMap<String, Long>()
    private val lastActivity = ConcurrentHashMap<String, Long>()

    init {
        // Vigia transferências paradas — sem isso, itens ficariam eternamente
        // "Transferindo" quando o outro aparelho sumisse no meio do caminho.
        scope.launch {
            while (true) {
                kotlinx.coroutines.delay(1000)
                expireStale()
            }
        }
    }

    /**
     * Marca como FAILED transferências paradas há [timeoutMs] sem progresso —
     * evita item eternamente "Transferindo" e notificação congelada quando o
     * outro aparelho não responde.
     */
    fun expireStale(timeoutMs: Long = 30_000) {
        val now = System.currentTimeMillis()
        _transfers.value.forEach { item ->
            val stuck = (item.state == TransferState.CONNECTING || item.state == TransferState.TRANSFERRING) &&
                (now - (lastActivity[item.transferId] ?: now)) > timeoutMs
            if (stuck) {
                outgoing[item.transferId]?.cancel()
                update(item.transferId) {
                    it.copy(
                        state = TransferState.FAILED,
                        message = "Tempo esgotado aguardando o outro aparelho",
                    )
                }
                emitHistory(item.transferId, TransferState.FAILED)
            }
        }
    }

    // -------------------------------------------------------------- envio

    fun enqueueSend(
        host: String,
        port: Int,
        peerName: String,
        files: List<FileMeta>,
        source: SendSource,
        pinFingerprint: String?,
        token: String?,
        pairCode: String?,
    ): String {
        val transferId = newTransferId()
        val lock = destinationLocks.getOrPut("$host:$port") { Mutex() }
        val start = System.currentTimeMillis()
        startedAt[transferId] = start
        // Insere o item na fila (estado inicial PENDING).
        _transfers.value = _transfers.value + TransferItem(
            transferId = transferId,
            direction = TransferDirection.SENT,
            peerName = peerName.ifBlank { host },
            files = files,
            state = TransferState.PENDING,
            peerIp = host,
            startedAt = start,
        )
        scope.launch(Dispatchers.IO) {
            lock.lock()
            try {
                val transfer = OutgoingTransfer(
                    transferId = transferId,
                    host = host,
                    port = port,
                    identity = identityProvider(),
                    self = selfProvider(),
                    files = files,
                    source = source,
                    pinFingerprint = pinFingerprint,
                    token = token,
                    pairCode = pairCode,
                    listener = this@TransferEngine,
                    pendingStore = pendingStore,
                    onPairComplete = { peer, fp -> onPairComplete?.invoke(peer, fp) },
                )
                outgoing[transferId] = transfer
                transfer.run()
            } finally {
                outgoing.remove(transferId)
                lock.unlock()
            }
        }
        return transferId
    }

    fun pause(transferId: String) {
        outgoing[transferId]?.pause()
        update(transferId) { it.copy(state = TransferState.PAUSED) }
    }

    fun resume(transferId: String) {
        outgoing[transferId]?.resume()
        update(transferId) { it.copy(state = TransferState.TRANSFERRING) }
    }

    fun cancel(transferId: String) {
        outgoing[transferId]?.cancel()
    }

    // ------------------------------------------------------------ recepção

    /** Inicia o servidor de recebimento; retorna a porta efetiva ou -1 em erro. */
    fun startServer(port: Int, delegate: IncomingDelegate): Int {
        if (server?.isRunning() == true) return serverPort
        val srv = IncomingServer(
            port = port,
            identity = identityProvider(),
            self = selfProvider(),
            delegate = delegate,
            trustedStore = trustedStore,
            pendingStore = pendingStore,
            pairingState = pairingState,
            listener = this,
        )
        val bound = try {
            srv.start()
        } catch (e: Exception) {
            return -1
        }
        serverPort = bound
        server = srv
        srv.acceptLoop(scope)
        return bound
    }

    fun stopServer() {
        server?.stop()
        server = null
        serverPort = -1
    }

    fun isServerRunning(): Boolean = server?.isRunning() == true

    // ------------------------------------------------- OutgoingListener

    override fun onState(transferId: String, state: TransferState, message: String?) {
        if (state == TransferState.CONNECTING || state == TransferState.TRANSFERRING) {
            lastActivity[transferId] = System.currentTimeMillis()
        }
        update(transferId) { it.copy(state = state, message = message) }
        if (state == TransferState.COMPLETED || state == TransferState.FAILED ||
            state == TransferState.CANCELED
        ) {
            emitHistory(transferId, state)
        }
    }

    override fun onProgress(transferId: String, fileId: String, done: Long, speed: Long, eta: Long) {
        // Implementação única satisfaz OutgoingListener e IncomingListener.
        lastActivity[transferId] = System.currentTimeMillis()
        update(transferId) { item ->
            item.copy(progress = item.progress + (fileId to done))
        }
    }

    override fun onFileDone(transferId: String, fileId: String, ok: Boolean) = Unit

    override fun onPairComplete(peer: DeviceInfo, fingerprint: String) = Unit

    // -------------------------------------------------- IncomingListener

    override fun onSessionState(transferId: String, state: TransferState, message: String?) {
        val exists = _transfers.value.any { it.transferId == transferId }
        if (!exists) {
            _transfers.value = _transfers.value + TransferItem(
                transferId = transferId,
                direction = TransferDirection.RECEIVED,
                peerName = "",
                files = emptyList(),
                state = state,
                message = message,
            )
        } else {
            update(transferId) { it.copy(state = state, message = message) }
        }
        if (state == TransferState.COMPLETED || state == TransferState.FAILED ||
            state == TransferState.CANCELED
        ) {
            emitHistory(transferId, state)
        }
    }

    /**
     * Permite ao app enriquecer um item de recebimento (par, IP e arquivos).
     * Cria o item se ele ainda não existir — a oferta de entrada chega ANTES
     * de qualquer onSessionState, e sem isso o card nasceria sem arquivos
     * (total 0 B), o que esconde a barra e a porcentagem na recepção.
     */
    fun enrichIncoming(
        transferId: String,
        peerName: String,
        peerIp: String,
        files: List<FileMeta>,
    ) {
        val exists = _transfers.value.any { it.transferId == transferId }
        if (exists) {
            update(transferId) { it.copy(peerName = peerName, peerIp = peerIp, files = files) }
        } else {
            val start = System.currentTimeMillis()
            startedAt[transferId] = start
            _transfers.value = _transfers.value + TransferItem(
                transferId = transferId,
                direction = TransferDirection.RECEIVED,
                peerName = peerName,
                files = files,
                state = TransferState.CONNECTING,
                peerIp = peerIp,
                startedAt = start,
            )
        }
    }

    /** Remove da lista os itens encerrados (a lista de "antigas" vive no histórico). */
    fun clearFinished() {
        _transfers.value = _transfers.value.filter {
            it.state != TransferState.COMPLETED && it.state != TransferState.FAILED &&
                it.state != TransferState.CANCELED
        }
    }

    // ------------------------------------------------------------ interno

    private fun update(transferId: String, transform: (TransferItem) -> TransferItem) {
        _transfers.value = _transfers.value.map {
            if (it.transferId == transferId) transform(it) else it
        }
    }

    private fun emitHistory(transferId: String, state: TransferState) {
        val item = _transfers.value.firstOrNull { it.transferId == transferId } ?: return
        val start = startedAt.remove(transferId) ?: System.currentTimeMillis()
        val entry = HistoryEntry(
            id = transferId,
            direction = item.direction,
            peerId = "",
            peerName = item.peerName,
            fileCount = item.files.size,
            totalBytes = item.files.sumOf { it.size },
            state = state,
            startedAt = start,
            finishedAt = System.currentTimeMillis(),
            location = null,
        )
        historyEvents.tryEmit(entry)
    }

    private fun newTransferId(): String =
        "t-" + java.util.UUID.randomUUID().toString().replace("-", "").take(16)
}
