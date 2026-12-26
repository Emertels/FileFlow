package com.fileflow.core.transport

import com.fileflow.core.model.DeviceInfo
import com.fileflow.core.model.FileMeta
import com.fileflow.core.model.TransferState
import com.fileflow.core.pairing.IdentityFactory
import com.fileflow.core.pairing.PairingCode
import com.fileflow.core.pairing.Tokens
import com.fileflow.core.protocol.ControlMsg
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Testes de integração com TLS real em localhost: pareamento por código,
 * transferência verificada por SHA-256, retomada e cancelamento.
 */
class TransferEndToEndTest {

    private lateinit var tmp: File
    private lateinit var senderIdentity: com.fileflow.core.pairing.DeviceIdentity
    private lateinit var receiverIdentity: com.fileflow.core.pairing.DeviceIdentity
    private lateinit var server: IncomingServer
    private var serverPort = -1

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Before
    fun setUp() {
        tmp = Files.createTempDirectory("ff-e2e").toFile()
        senderIdentity = IdentityFactory.loadOrCreate(File(tmp, "sender"), "Celular Teste")
        receiverIdentity = IdentityFactory.loadOrCreate(File(tmp, "receiver"), "TV Teste")
    }

    @After
    fun tearDown() {
        server?.stop()
        tmp.deleteRecursively()
    }

    // ------------------------------------------------------------ utilitários

    private fun makeFile(dir: File, name: String, size: Int, seed: Byte = 7): File {
        val f = File(dir, name)
        FileOutputStream(f).use { out ->
            val buf = ByteArray(64 * 1024)
            var written = 0
            while (written < size) {
                val n = minOf(buf.size, size - written)
                for (i in 0 until n) buf[i] = (seed + i).toByte()
                out.write(buf, 0, n)
                written += n
            }
        }
        return f
    }

    private class MemTrustedStore : TrustedStore {
        val map = HashMap<String, com.fileflow.core.model.TrustedDevice>()
        override fun all() = map.values.toList()
        override fun upsert(device: com.fileflow.core.model.TrustedDevice) { map[device.deviceId] = device }
        override fun findByFingerprint(fp: String) = map.values.firstOrNull { it.fingerprint.equals(fp, true) }
        override fun remove(deviceId: String) { map.remove(deviceId) }
    }

    private class MemPendingStore : PendingStore {
        val map = HashMap<String, PendingState>()
        override fun save(state: PendingState) { map[state.transferId] = state }
        override fun get(transferId: String) = map[transferId]
        override fun remove(transferId: String) { map.remove(transferId) }
    }

    /** Destino em arquivo real com política RENAME e parcial .part. */
    private class FileTarget(dir: File, meta: FileMeta, resumeBytes: Long) : TargetStream {
        private val final = File(dir, meta.name)
        private val part = File(dir, final.name + ".part")
        override val effectiveResume: Long
        override val output: OutputStream

        init {
            if (resumeBytes > 0 && part.exists()) {
                // Trunca o parcial no ponto confirmado e anexa a partir daí.
                java.io.RandomAccessFile(part, "rw").use { it.setLength(resumeBytes) }
                output = FileOutputStream(part, true)
                effectiveResume = resumeBytes
            } else {
                output = FileOutputStream(part, false)
                effectiveResume = 0L
            }
        }

        override val finalName: String = meta.name

        override fun bytesWritten(): Long = part.length()
        override fun fullHash(): String? =
            com.fileflow.core.protocol.Hashing.sha256(part)

        override fun commit() {
            output.close()
            if (final.exists()) final.delete()
            assertTrue(part.renameTo(final))
        }

        override fun discard() {
            runCatching { output.close() }
            part.delete()
        }

        override fun close() {
            runCatching { output.close() }
        }
    }

    private class FileSource(val files: Map<String, File>) : SendSource {
        override fun open(fileId: String, offset: Long): InputStream? {
            val f = files[fileId] ?: return null
            val input = FileInputStream(f)
            var toSkip = offset
            while (toSkip > 0) {
                val s = input.skip(toSkip)
                if (s <= 0) break
                toSkip -= s
            }
            return input
        }

        override fun hashAll(fileId: String): String? =
            files[fileId]?.let { com.fileflow.core.protocol.Hashing.sha256(it) }
    }

    private class RecordingListener : IncomingListener, com.fileflow.core.transport.OutgoingListener {
        val states = mutableListOf<Triple<String, TransferState, String?>>()
        val latch = CountDownLatch(1)
        @Volatile var finalState: TransferState? = null
        override fun onSessionState(transferId: String, state: TransferState, message: String?) {
            synchronized(states) { states.add(Triple(transferId, state, message)) }
            if (state in setOf(TransferState.COMPLETED, TransferState.FAILED, TransferState.CANCELED)) {
                finalState = state
                latch.countDown()
            }
        }
        override fun onProgress(transferId: String, fileId: String, done: Long, speed: Long, eta: Long) {}
        override fun onState(transferId: String, state: TransferState, message: String?) =
            onSessionState(transferId, state, message)
        override fun onFileDone(transferId: String, fileId: String, ok: Boolean) {}
        override fun onPairComplete(peer: DeviceInfo, fingerprint: String) {}
    }

    private class FakeDelegate(
        private val targetDir: File,
        private val pending: MemPendingStore,
        private val onPair: () -> Unit = {},
    ) : IncomingDelegate {
        val savedFiles = mutableListOf<Pair<String, Boolean>>() // name to verified

        override suspend fun onOffer(
            sender: DeviceInfo,
            senderIp: String,
            senderFingerprint: String,
            offer: ControlMsg.Offer,
        ): OfferDecision {
            val targets = HashMap<String, TargetStream>()
            val resumes = HashMap<String, Long>()
            for (file in offer.files) {
                val confirmed = pending.get(offer.transferId)?.confirmed?.get(file.id) ?: 0L
                val target = FileTarget(targetDir, file, confirmed)
                targets[file.id] = target
                resumes[file.id] = target.effectiveResume
            }
            // Fluxo de consentimento: aceitar a oferta É o pareamento.
            onPair()
            return OfferDecision(accept = true, targets = targets, resumes = resumes)
        }

        override suspend fun onFileResult(transferId: String, file: FileMeta, savedName: String?, verified: Boolean) {
            savedFiles.add((savedName ?: file.name) to verified)
        }
        override suspend fun onSessionDone(transferId: String, sender: DeviceInfo, success: Boolean, message: String?) {}
        override suspend fun onPairComplete(sender: DeviceInfo, fingerprint: String) = onPair()
    }

    private fun startServer(store: MemTrustedStore, pending: MemPendingStore, delegate: IncomingDelegate): Int {
        val self = DeviceInfo("tv-1", "TV Teste", "tv", 1)
        server = IncomingServer(
            port = 0,
            identity = receiverIdentity,
            self = self,
            delegate = delegate,
            trustedStore = store,
            pendingStore = pending,
            pairingState = PairingState().apply { code = PairingCode.generate() },
            listener = RecordingListener(),
        )
        serverPort = server.start()
        server.acceptLoop(scope)
        return serverPort
    }

    // ---------------------------------------------------------------- testes

    @Test
    fun `pareamento por código e transferência verificada ponta a ponta`() {
        val receiverTrusted = MemTrustedStore()
        val receiverPending = MemPendingStore()
        val senderTrusted = MemTrustedStore()
        val senderPending = MemPendingStore()

        val outDir = File(tmp, "out").apply { mkdirs() }
        val delegate = FakeDelegate(outDir, receiverPending, onPair = {
            receiverTrusted.upsert(
                com.fileflow.core.model.TrustedDevice(
                    "phone-1", "Celular Teste", senderIdentity.fingerprint,
                    System.currentTimeMillis(), System.currentTimeMillis(), false,
                )
            )
        })
        val port = startServer(receiverTrusted, receiverPending, delegate)

        val src1 = makeFile(tmp, "filme.mp4", 3 * 1024 * 1024)
        val src2 = makeFile(tmp, "legenda.srt", 4096, seed = 99)
        val files = listOf(
            FileMeta("f1", "filme.mp4", size = src1.length()),
            FileMeta("f2", "legenda.srt", size = src2.length()),
        )

        val engine = TransferEngine(
            scope = scope,
            identityProvider = { senderIdentity },
            selfProvider = { DeviceInfo("phone-1", "Celular Teste", "phone", 1) },
            trustedStore = senderTrusted,
            pendingStore = senderPending,
        )
        var paired: Pair<DeviceInfo, String>? = null
        engine.onPairComplete = { dev, fp ->
            paired = dev to fp
            senderTrusted.upsert(
                com.fileflow.core.model.TrustedDevice(
                    dev.id, dev.name, fp, System.currentTimeMillis(), System.currentTimeMillis(), false,
                )
            )
        }

        engine.enqueueSend(
            host = "127.0.0.1",
            port = port,
            peerName = "TV Teste",
            files = files,
            source = FileSource(mapOf("f1" to src1, "f2" to src2)),
            pinFingerprint = null,
            token = null,
            pairCode = server.pairingState.code,
        )

        // Aguarda estado final do item de envio.
        runBlocking {
            withTimeout(30_000) {
                while (true) {
                    val item = engine.transfers.value.firstOrNull()
                    if (item != null && item.state in setOf(
                            TransferState.COMPLETED, TransferState.FAILED, TransferState.CANCELED
                        )
                    ) {
                        assertEquals(TransferState.COMPLETED, item.state)
                        break
                    }
                    kotlinx.coroutines.delay(100)
                }
            }
        }

        // Arquivos recebidos e idênticos aos originais.
        assertEquals(listOf("filme.mp4" to true, "legenda.srt" to true), delegate.savedFiles)
        assertTrue(src1.readBytes().contentEquals(File(outDir, "filme.mp4").readBytes()))
        assertTrue(src2.readBytes().contentEquals(File(outDir, "legenda.srt").readBytes()))

        // Pareamento registrado nos dois lados (impressões trocadas).
        assertNotNull(paired)
        assertEquals(1, receiverTrusted.map.size)
        assertEquals(1, senderTrusted.map.size)
    }

    @Test
    fun `transferência interrompida é retomada do ponto confirmado`() {
        val receiverTrusted = MemTrustedStore()
        val receiverPending = MemPendingStore()
        val outDir = File(tmp, "out2").apply { mkdirs() }
        val delegate = FakeDelegate(outDir, receiverPending)
        val port = startServer(receiverTrusted, receiverPending, delegate)

        val src = makeFile(tmp, "video-grande.mkv", 4 * 1024 * 1024)
        val sourceBytes = src.readBytes()

        // Parcial de uma tentativa anterior: metade do arquivo já gravada.
        val half = sourceBytes.size / 2
        FileOutputStream(File(outDir, "video-grande.mkv.part")).use { it.write(sourceBytes, 0, half) }
        receiverPending.save(
            PendingState(
                transferId = "t-resume",
                peerId = "phone-1",
                peerName = "Celular Teste",
                direction = "RECEIVED",
                files = listOf(FileMeta("f1", "video-grande.mkv", size = src.length())),
                confirmed = mapOf("f1" to half.toLong()),
                updatedAt = System.currentTimeMillis(),
            )
        )

        val listener = RecordingListener()
        val transfer = OutgoingTransfer(
            transferId = "t-resume",
            host = "127.0.0.1",
            port = port,
            identity = senderIdentity,
            self = DeviceInfo("phone-1", "Celular Teste", "phone", 1),
            files = listOf(FileMeta("f1", "video-grande.mkv", size = src.length())),
            source = FileSource(mapOf("f1" to src)),
            pinFingerprint = null,
            token = server.pairingState.token,
            pairCode = server.pairingState.code,
            listener = listener,
            pendingStore = MemPendingStore(),
            onPairComplete = { _, _ -> },
        )
        Thread { transfer.run() }.start()
        assertTrue(listener.latch.await(30, TimeUnit.SECONDS))
        println("STATES: ${listener.states}")
        assertEquals(TransferState.COMPLETED, listener.finalState)

        val received = File(outDir, "video-grande.mkv")
        assertTrue(sourceBytes.contentEquals(received.readBytes()))
        assertFalse(File(outDir, "video-grande.mkv.part").exists())
    }

    @Test
    fun `cancelamento descarta o parcial no receptor`() {
        val receiverTrusted = MemTrustedStore()
        val receiverPending = MemPendingStore()
        val outDir = File(tmp, "out3").apply { mkdirs() }
        val delegate = FakeDelegate(outDir, receiverPending)
        val port = startServer(receiverTrusted, receiverPending, delegate)

        val src = makeFile(tmp, "lento.bin", 8 * 1024 * 1024)

        val engine = TransferEngine(
            scope = scope,
            identityProvider = { senderIdentity },
            selfProvider = { DeviceInfo("phone-1", "Celular Teste", "phone", 1) },
            trustedStore = MemTrustedStore().apply {
                upsert(
                    com.fileflow.core.model.TrustedDevice(
                        "tv-1", "TV Teste", receiverIdentity.fingerprint,
                        0L, 0L, false,
                    )
                )
            },
            pendingStore = receiverPending,
        )

        val id = engine.enqueueSend(
            host = "127.0.0.1",
            port = port,
            peerName = "TV Teste",
            files = listOf(FileMeta("f1", "lento.bin", size = src.length())),
            // Fonte lenta: 80 ms por bloco de 64 KiB, para dar tempo de cancelar.
            source = object : SendSource {
                override fun open(fileId: String, offset: Long): InputStream {
                    val input = FileInputStream(src)
                    var toSkip = offset
                    while (toSkip > 0) toSkip -= input.skip(toSkip)
                    return object : FilterInputStream(input) {
                        private val buf = ByteArray(64 * 1024)
                        override fun read(b: ByteArray, off: Int, len: Int): Int {
                            Thread.sleep(80)
                            return super.read(b, off, minOf(len, buf.size))
                        }
                    }
                }
                override fun hashAll(fileId: String): String? = null
            },
            pinFingerprint = null,
            token = null,
            pairCode = server.pairingState.code,
        )

        // Cancela depois que a transferência começou a andar.
        runBlocking {
            withTimeout(30_000) {
                while (engine.transfers.value.firstOrNull()?.progress.isNullOrEmpty()) {
                    kotlinx.coroutines.delay(50)
                }
            }
        }
        engine.cancel(id)

        runBlocking {
            withTimeout(30_000) {
                while (engine.transfers.value.firstOrNull()?.state !in setOf(
                        TransferState.CANCELED, TransferState.FAILED
                    )
                ) {
                    kotlinx.coroutines.delay(100)
                }
            }
        }
        // Emissor cancelou explicitamente → estado CANCELED.
        assertEquals(TransferState.CANCELED, engine.transfers.value.first().state)
        // Parcial descartado no receptor.
        Thread.sleep(500)
        assertFalse(File(outDir, "lento.bin.part").exists())
    }

    private open class FilterInputStream(private val input: InputStream) : InputStream() {
        override fun read(): Int = input.read()
        override fun read(b: ByteArray, off: Int, len: Int): Int = input.read(b, off, len)
        override fun close() = input.close()
    }
}
