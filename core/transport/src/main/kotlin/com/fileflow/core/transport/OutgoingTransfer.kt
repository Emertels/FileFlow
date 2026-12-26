package com.fileflow.core.transport

import com.fileflow.core.model.DeviceInfo
import com.fileflow.core.model.FileMeta
import com.fileflow.core.model.TransferState
import com.fileflow.core.protocol.ControlMsg
import com.fileflow.core.protocol.FrameIO
import com.fileflow.core.protocol.Hashing
import com.fileflow.core.protocol.Protocol
import com.fileflow.core.protocol.ProtocolException
import com.fileflow.core.pairing.DeviceIdentity
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket

/**
 * Sessão de envio: conecta ao receptor via TLS, apresenta token/código de
 * pareamento quando necessário, oferta os arquivos e transmite em chunks com
 * retomada a partir dos bytes confirmados pelo receptor.
 */
class OutgoingTransfer(
    val transferId: String,
    private val host: String,
    private val port: Int,
    private val identity: DeviceIdentity,
    private val self: DeviceInfo,
    private val files: List<FileMeta>,
    private val source: SendSource,
    private val pinFingerprint: String?,
    private val token: String?,
    private val pairCode: String?,
    private val listener: OutgoingListener,
    private val pendingStore: PendingStore,
    private val onPairComplete: (DeviceInfo, String) -> Unit,
) {
    @Volatile
    var paused = false
        private set

    @Volatile
    private var canceled = false

    @Volatile
    private var socket: Socket? = null

    private val meter = SpeedMeter()

    /** Executa a transferência completa. Bloqueia a coroutine chamadora (IO). */
    fun run() {
        listener.onState(transferId, TransferState.CONNECTING, null)
        try {
            socket = connect()
            val tls = socket as SSLSocket
            tls.startHandshake()
            val peerFp = SessionSecurity.peerFingerprint(tls)
                ?: throw ProtocolException("Receptor sem certificado")

            val frames = FrameIO(tls.inputStream, tls.outputStream)

            frames.writeControl(
                ControlMsg.Hello(Protocol.VERSION, self, token = token, pairCode = pairCode)
            )
            val ack = frames.readControl() as? ControlMsg.HelloAck
                ?: throw ProtocolException("Resposta inesperada do receptor")
            if (!ack.ok) {
                throw ProtocolException(ack.reason ?: "Receptor recusou a conexão")
            }
            val peer = ack.device ?: throw ProtocolException("Receptor sem identificação")
            if (pinFingerprint == null) {
                onPairComplete(peer, peerFp)
            }

            frames.writeControl(ControlMsg.Offer(transferId, files))
            val offerAck = frames.readControl() as? ControlMsg.OfferAck
                ?: throw ProtocolException("Resposta inesperada à oferta")

            persist(files, emptyMap())
            if (!offerAck.accept) {
                throw ProtocolException(offerAck.reason ?: "Receptor recusou os arquivos")
            }

            listener.onState(transferId, TransferState.TRANSFERRING, null)
            var allOk = true
            for (file in files) {
                if (canceled) break
                if (file.id in offerAck.skips) {
                    listener.onFileDone(transferId, file.id, false)
                    continue
                }
                val ok = sendFile(frames, file, offerAck.resumes[file.id] ?: 0L)
                listener.onFileDone(transferId, file.id, ok)
                if (!ok) allOk = false
            }

            if (canceled) {
                runCatching { frames.writeControl(ControlMsg.Cancel(transferId, "cancelado")) }
                listener.onState(transferId, TransferState.CANCELED, null)
            } else if (allOk) {
                pendingStore.remove(transferId)
                listener.onState(transferId, TransferState.COMPLETED, null)
            } else {
                listener.onState(transferId, TransferState.FAILED, "Um ou mais arquivos falharam")
            }
        } catch (e: java.io.InterruptedIOException) {
            listener.onState(transferId, TransferState.FAILED, "Conexão interrompida")
        } catch (e: java.net.SocketException) {
            if (canceled) {
                listener.onState(transferId, TransferState.CANCELED, null)
            } else {
                listener.onState(transferId, TransferState.FAILED, "Conexão perdida — tente novamente para retomar")
            }
        } catch (e: Exception) {
            if (canceled) {
                listener.onState(transferId, TransferState.CANCELED, null)
            } else {
                listener.onState(transferId, TransferState.FAILED, e.message ?: "Falha no envio")
            }
        } finally {
            runCatching { socket?.close() }
        }
    }

    fun pause() {
        paused = true
    }

    fun resume() {
        paused = false
    }

    fun cancel() {
        if (canceled) return
        canceled = true
        paused = false
        // Dá um intervalo para o Cancel chegar ao receptor (limpa o parcial lá),
        // depois fecha o socket para desbloquear leituras paradas.
        Thread {
            try {
                Thread.sleep(2000)
            } catch (e: InterruptedException) {
            }
            if (canceled) runCatching { socket?.close() }
        }.apply { isDaemon = true }.start()
    }

    // ------------------------------------------------------------------

    private fun connect(): Socket {
        val (ctx, _) = SessionSecurity.clientContext(identity, pinFingerprint)
        val factory = ctx.socketFactory
        val plain = Socket()
        plain.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
        plain.tcpNoDelay = true
        // Buffers maiores sustentam throughput alto em redes locais rápidas.
        runCatching {
            plain.sendBufferSize = 1024 * 1024
            plain.receiveBufferSize = 1024 * 1024
        }
        val tls = factory.createSocket(plain, host, port, true) as SSLSocket
        tls.useClientMode = true
        tls.soTimeout = READ_TIMEOUT_MS
        return tls
    }

    private fun sendFile(frames: FrameIO, file: FileMeta, offset: Long): Boolean {
        var done = offset
        var lastAcked = offset
        meter.reset()
        val stream = source.open(file.id, offset)
        if (stream == null) {
            // Sinaliza indisponibilidade e consome a resposta antes do próximo arquivo.
            frames.writeControl(ControlMsg.Begin(file.id, -1))
            while (true) {
                when (frames.readControl()) {
                    is ControlMsg.Verify -> return false
                    is ControlMsg.Progress, is ControlMsg.Pause, is ControlMsg.Resume -> Unit
                    else -> throw ProtocolException("Resposta inesperada")
                }
            }
        }
        val digest = Hashing.DigestOutputStream(NULL_OUTPUT) // hash do trecho enviado
        frames.writeControl(ControlMsg.Begin(file.id, offset))
        var firstRead = true
        try {
            val buf = ByteArray(Protocol.CHUNK_SIZE)
            while (true) {
                if (canceled) return false
                while (paused && !canceled) {
                    frames.writeControl(ControlMsg.Pause(transferId))
                    Thread.sleep(200)
                }
                val n = stream.read(buf)
                if (n <= 0) break
                // Origem vazia com tamanho anunciado > 0: aborta o arquivo
                // em vez de "verificar" um arquivo de 0 byte lá na chegada.
                if (firstRead && file.size > 0) {
                    firstRead = false
                }
                frames.writeChunk(buf, n)
                done += n
                digest.write(buf, 0, n)
                reportProgress(file, done)
            }
            if (file.size > 0 && done < file.size) {
                // Origem entregou menos bytes que o anunciado.
                listener.onFileDone(transferId, file.id, false)
                return false
            }
        } finally {
            runCatching { stream.close() }
        }

        // Hash completo: na retomada o digest incremental cobre só o trecho
        // enviado, então reler o arquivo inteiro é necessário para verificar.
        val fullHash = if (offset > 0L) source.hashAll(file.id) else digest.hexDigest()
        if (fullHash == null) {
            frames.writeControl(ControlMsg.End(file.id, ""))
            return false
        }
        frames.writeControl(ControlMsg.End(file.id, fullHash))

        // Entre End e Verify podem chegar acks de progresso e pausas — ignore-os.
        var verify: ControlMsg.Verify? = null
        while (verify == null) {
            when (val msg = frames.readControl()) {
                is ControlMsg.Verify -> verify = msg
                is ControlMsg.Progress, is ControlMsg.Pause, is ControlMsg.Resume -> Unit
                is ControlMsg.Cancel -> return false
                else -> throw ProtocolException("Resposta inesperada na verificação")
            }
        }
        return verify.ok
    }

    private fun reportProgress(file: FileMeta, done: Long) {
        val speed = meter.update(done)
        val remaining = (file.size - done).coerceAtLeast(0)
        val eta = if (speed > 0) remaining / speed else -1
        listener.onProgress(transferId, file.id, done, speed, eta)
    }

    private fun persist(files: List<FileMeta>, confirmed: Map<String, Long>) {
        pendingStore.save(
            PendingState(
                transferId = transferId,
                peerId = "",
                peerName = "",
                direction = "SENT",
                files = files,
                confirmed = confirmed,
                updatedAt = System.currentTimeMillis(),
            )
        )
    }

    private fun SpeedMeter.reset() {
        update(0)
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 8000
        private const val READ_TIMEOUT_MS = 20000

        private val NULL_OUTPUT = object : java.io.OutputStream() {
            override fun write(b: Int) {}
        }
    }
}
