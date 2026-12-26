package com.fileflow.core.transport

import com.fileflow.core.model.DeviceInfo
import com.fileflow.core.model.FileMeta
import com.fileflow.core.model.TransferState
import com.fileflow.core.pairing.DeviceIdentity
import com.fileflow.core.protocol.ControlMsg
import com.fileflow.core.protocol.FrameIO
import com.fileflow.core.protocol.Protocol
import com.fileflow.core.protocol.ProtocolException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/** Eventos do servidor de recebimento observados pelo app. */
interface IncomingListener {
    fun onSessionState(transferId: String, state: TransferState, message: String?)
    fun onProgress(transferId: String, fileId: String, done: Long, speed: Long, eta: Long)
}

/**
 * Estado de pareamento vigente: token do QR e código numérico, válidos até
 * serem trocados. O pareamento durável é a impressão do certificado, gravada
 * no [TrustedStore].
 */
class PairingState {
    @Volatile
    var token: String? = null

    @Volatile
    var code: String? = null
}

/**
 * Servidor TLS que aceita pareamentos e transferências de entrada.
 * Roda no aparelho que recebe arquivos (tipicamente a TV), mas também no
 * celular — o app funciona nos dois papéis.
 */
class IncomingServer(
    private val port: Int,
    private val identity: DeviceIdentity,
    private val self: DeviceInfo,
    private val delegate: IncomingDelegate,
    private val trustedStore: TrustedStore,
    private val pendingStore: PendingStore,
    val pairingState: PairingState,
    private val listener: IncomingListener,
) {
    private var serverSocket: SSLServerSocket? = null

    /** Liga o servidor; retorna a porta efetivamente aberta. */
    @Synchronized
    fun start(): Int {
        if (serverSocket != null) return serverSocket!!.localPort
        val ctx = SessionSecurity.serverContext(identity)
        val ss = ctx.serverSocketFactory.createServerSocket(port, 8) as SSLServerSocket
        ss.wantClientAuth = true
        ss.reuseAddress = true
        serverSocket = ss
        return ss.localPort
    }

    @Synchronized
    fun stop() {
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    fun isRunning(): Boolean = serverSocket != null

    /** Loop de aceitação — chamar em coroutine de IO. */
    fun acceptLoop(scope: CoroutineScope) {
        scope.launch(Dispatchers.IO) {
            while (true) {
                val ss = serverSocket ?: break
                val socket = try {
                    ss.accept() as SSLSocket
                } catch (e: Exception) {
                    break
                }
                launch(Dispatchers.IO) {
                    try {
                        handle(socket)
                    } catch (e: Exception) {
                        runCatching { socket.close() }
                    }
                }
            }
        }
    }

    private fun handle(raw: SSLSocket) {
        var offer: ControlMsg.Offer? = null
        var peer: DeviceInfo? = null
        try {
            raw.soTimeout = READ_TIMEOUT_MS
            raw.useClientMode = false
            raw.wantClientAuth = true
            raw.tcpNoDelay = true
            raw.startHandshake()
            val clientFp = SessionSecurity.peerFingerprint(raw)
                ?: throw ProtocolException("Cliente sem certificado")
            val frames = FrameIO(raw.inputStream, raw.outputStream)

            val hello = frames.readControl() as? ControlMsg.Hello
                ?: throw ProtocolException("Primeira mensagem não é um Hello")
            if (hello.protocolVersion != Protocol.VERSION) {
                frames.writeControl(
                    ControlMsg.HelloAck(false, "Versão de protocolo incompatível")
                )
                return
            }

            // Conexões de desconhecidos são aceitas neste ponto: o
            // consentimento do usuário acontece ao aceitar a OFERTA
            // (nada é gravado sem confirmação explícita).
            val knownPeer = hello.device
            peer = knownPeer
            frames.writeControl(ControlMsg.HelloAck(true, null, self))

            val receivedOffer = frames.readControl() as? ControlMsg.Offer
                ?: throw ProtocolException("Oferta não recebida")
            offer = receivedOffer
            receiveAll(frames, knownPeer, clientFp, receivedOffer, raw.inetAddress?.hostAddress ?: "")
        } catch (e: SessionCanceled) {
            runBlocking {
                delegate.onSessionDone(e.transferId, e.peer, false, "Cancelado pelo emissor")
            }
        } catch (e: Exception) {
            // Conexão caiu no meio: marca a sessão como interrompida (parcial
            // fica em disco para retomada).
            offer?.let { o ->
                peer?.let { p ->
                    listener.onSessionState(o.transferId, TransferState.FAILED, "Conexão interrompida")
                    runBlocking { delegate.onSessionDone(o.transferId, p, false, "Conexão interrompida") }
                }
            }
        } finally {
            runCatching { raw.close() }
        }
    }

    private fun receiveAll(
        frames: FrameIO,
        peer: DeviceInfo,
        clientFp: String,
        offer: ControlMsg.Offer,
        senderIp: String,
    ) {
        val decision = runBlocking { delegate.onOffer(peer, senderIp, clientFp, offer) }
        if (!decision.accept) {
            frames.writeControl(ControlMsg.OfferAck(false, decision.reason ?: "Recusado"))
            listener.onSessionState(offer.transferId, TransferState.CANCELED, decision.reason)
            runBlocking { delegate.onSessionDone(offer.transferId, peer, false, decision.reason) }
            return
        }

        // O app já resolveu por onde cada arquivo recomeça (offsets efetivos)
        // e criou os destinos posicionados; o emissor honra esses offsets.
        frames.writeControl(
            ControlMsg.OfferAck(true, null, decision.resumes, decision.skips)
        )

        listener.onSessionState(offer.transferId, TransferState.TRANSFERRING, null)
        val confirmedTotal = HashMap<String, Long>(decision.resumes)
        // Semeia o estado pendente com a lista completa de arquivos.
        pendingStore.save(
            PendingState(
                transferId = offer.transferId,
                peerId = peer.id,
                peerName = peer.name,
                direction = "RECEIVED",
                files = offer.files,
                confirmed = confirmedTotal,
                updatedAt = System.currentTimeMillis(),
            )
        )
        var success = true
        for (file in offer.files) {
            if (file.id in decision.skips) {
                runBlocking { delegate.onFileResult(offer.transferId, file, null, false) }
                continue
            }
            val target = decision.targets[file.id]
            val ok = if (target == null) {
                drainUntilEnd(frames)
                frames.writeControl(ControlMsg.Verify(file.id, false))
                false
            } else {
                receiveFile(frames, offer.transferId, peer, file, target, confirmedTotal)
            }
            if (!ok) success = false
        }

        if (success) pendingStore.remove(offer.transferId)
        listener.onSessionState(
            offer.transferId,
            if (success) TransferState.COMPLETED else TransferState.FAILED,
            null,
        )
        runBlocking { delegate.onSessionDone(offer.transferId, peer, success, null) }
    }

    /** Recebe um arquivo; retorna true se gravado e verificado. */
    private fun receiveFile(
        frames: FrameIO,
        transferId: String,
        peer: DeviceInfo,
        file: FileMeta,
        target: TargetStream,
        confirmedTotal: MutableMap<String, Long>,
    ): Boolean {
        savePending(transferId, peer, confirmedTotal)

        // Recebe Begin; um offset negativo sinaliza arquivo indisponível no emissor.
        var begin: ControlMsg.Begin? = null
        while (begin == null) {
            when (val msg = frames.readControl()) {
                is ControlMsg.Begin -> begin = msg
                is ControlMsg.Cancel -> throw SessionCanceled(transferId, peer, msg.reason)
                else -> throw ProtocolException("Esperava Begin, recebi ${msg::class.simpleName}")
            }
        }
        if (begin.fileId != file.id || begin.offset < 0) {
            frames.writeControl(ControlMsg.Verify(file.id, false))
            return false
        }

        var done = begin.offset
        var lastAck = done
        val meter = SpeedMeter()
        var canceledBySender = false
        try {
            while (true) {
                val frame = frames.readFrame()
                when (frame.type) {
                    Protocol.TYPE_CHUNK -> {
                        target.output.write(frame.payload)
                        done += frame.payload.size
                        if (done - lastAck >= Protocol.ACK_INTERVAL) {
                            frames.writeControl(ControlMsg.Progress(file.id, done))
                            lastAck = done
                            confirmedTotal[file.id] = done
                            savePending(transferId, peer, confirmedTotal)
                        }
                        val speed = meter.update(done)
                        val remaining = (file.size - done).coerceAtLeast(0)
                        listener.onProgress(
                            transferId, file.id, done, speed,
                            if (speed > 0) remaining / speed else -1,
                        )
                    }
                    Protocol.TYPE_CONTROL -> when (val msg = frames.decodeControl(frame)) {
                        is ControlMsg.End -> {
                            // Verificação dupla: tamanho recebido == anunciado
                            // E hash batendo. Sem isso, um stream vazio na
                            // origem "verificava" um arquivo de 0 byte.
                            val sizeOk = file.size <= 0 || done == file.size
                            val verified = msg.sha256.isNotBlank() && sizeOk &&
                                target.fullHash()?.equals(msg.sha256, ignoreCase = true) == true
                            if (verified) {
                                target.commit()
                                frames.writeControl(ControlMsg.Verify(file.id, true, target.finalName))
                                confirmedTotal[file.id] = file.size
                                runBlocking { delegate.onFileResult(transferId, file, target.finalName, true) }
                            } else {
                                frames.writeControl(ControlMsg.Verify(file.id, false))
                                confirmedTotal[file.id] = done
                                savePending(transferId, peer, confirmedTotal)
                            }
                            return verified
                        }
                        is ControlMsg.Cancel -> {
                            canceledBySender = true
                            target.discard()
                            return false
                        }
                        is ControlMsg.Pause, is ControlMsg.Resume, is ControlMsg.Progress -> Unit
                        else -> throw ProtocolException("Frame de controle inesperado")
                    }
                    else -> throw ProtocolException("Frame inesperado tipo ${frame.type}")
                }
            }
        } finally {
            runCatching { target.close() }
            if (canceledBySender) {
                listener.onSessionState(transferId, TransferState.CANCELED, "Cancelado pelo emissor")
            }
            // Sem finalize, o parcial permanece em disco para retomada futura.
        }
    }

    private fun drainUntilEnd(frames: FrameIO) {
        while (true) {
            val frame = frames.readFrame()
            if (frame.type == Protocol.TYPE_CONTROL) {
                when (frames.decodeControl(frame)) {
                    is ControlMsg.End -> return
                    is ControlMsg.Cancel -> throw ProtocolException("Cancelado no meio da oferta")
                    else -> Unit
                }
            }
        }
    }

    private fun savePending(
        transferId: String,
        peer: DeviceInfo,
        confirmed: Map<String, Long>,
    ) {
        val previous = pendingStore.get(transferId)
        pendingStore.save(
            PendingState(
                transferId = transferId,
                peerId = peer.id,
                peerName = peer.name,
                direction = "RECEIVED",
                files = previous?.files ?: emptyList(),
                confirmed = confirmed,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    companion object {
        private const val READ_TIMEOUT_MS = 20000
    }
}

/** Cancelamento explícito do emissor. */
class SessionCanceled(val transferId: String, val peer: DeviceInfo, val reason: String?) :
    Exception(reason ?: "Cancelado pelo emissor")
