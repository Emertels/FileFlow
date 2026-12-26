package com.fileflow.core.discovery

import com.fileflow.core.model.DiscoveredDevice
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Descoberta por broadcast UDP — fallback para redes onde o mDNS é bloqueado
 * (isolamento de cliente em redes de hóspedes, alguns repetidores).
 *
 * Cada aparelho FileFlow escuta na porta [DiscoveryDefaults.PORT_UDP] e
 * responde a um ping com sua identidade. O interrogador faz broadcast em
 * todas as interfaces e coleta as respostas.
 */
class BroadcastDiscovery(private val scope: CoroutineScope) {

    @Serializable
    data class IdentityReply(val id: String, val name: String, val port: Int, val tv: Boolean)

    private val json = Json { ignoreUnknownKeys = true }
    private var listenJob: Job? = null
    private var announceJob: Job? = null
    private var listenSocket: DatagramSocket? = null

    /** Escuta pings e responde com a identidade local. */
    fun startResponder(selfId: String, selfName: String, transferPort: Int, isTv: Boolean) {
        stopResponder()
        listenJob = scope.launch {
            val socket = DatagramSocket(null).apply {
                reuseAddress = true
                bind(InetSocketAddress(DiscoveryDefaults.PORT_UDP))
            }
            listenSocket = socket
            val buf = ByteArray(256)
            while (isActive) {
                try {
                    val packet = DatagramPacket(buf, buf.size)
                    socket.receive(packet)
                    val msg = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    if (msg != PING_MESSAGE) continue
                    val reply = json.encodeToString(
                        IdentityReply.serializer(),
                        IdentityReply(selfId, selfName, transferPort, isTv),
                    ).toByteArray(Charsets.UTF_8)
                    socket.send(
                        DatagramPacket(reply, reply.size, packet.address, packet.port)
                    )
                } catch (e: Exception) {
                    if (isActive) delay(500)
                }
            }
        }
    }

    fun stopResponder() {
        listenJob?.cancel()
        listenJob = null
        runCatching { listenSocket?.close() }
        listenSocket = null
    }

    /** Inicia a varredura periódica; retorna o job para cancelamento. */
    fun startSweeping(selfId: String, onFound: (DiscoveredDevice) -> Unit): Job {
        stopSweeping()
        return scope.launch {
            while (isActive) {
                sweep(selfId, onFound)
                delay(SWEEP_INTERVAL_MS)
            }
        }
    }

    fun stopSweeping(job: Job? = null) {
        job?.cancel()
    }

    private fun sweep(selfId: String, onFound: (DiscoveredDevice) -> Unit) {
        val sockets = ArrayList<DatagramSocket>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            for (ni in interfaces) {
                if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
                for (ia in ni.interfaceAddresses) {
                    val target = ia.broadcast ?: continue
                    val socket = DatagramSocket(null).apply {
                        reuseAddress = true
                        soTimeout = SWEEP_TIMEOUT_MS
                        bind(InetSocketAddress(0))
                        setBroadcast(true)
                    }
                    sockets.add(socket)
                    val payload = PING_MESSAGE.toByteArray(Charsets.UTF_8)
                    socket.send(DatagramPacket(payload, payload.size, target, DiscoveryDefaults.PORT_UDP))
                }
            }
            // 255.255.255.255 global, para interfaces que não expõem endereço
            // de broadcast (algumas pilhas de TV).
            val global = DatagramSocket(null).apply {
                reuseAddress = true
                soTimeout = SWEEP_TIMEOUT_MS
                bind(InetSocketAddress(0))
                setBroadcast(true)
            }
            sockets.add(global)
            val payload = PING_MESSAGE.toByteArray(Charsets.UTF_8)
            global.send(
                DatagramPacket(
                    payload, payload.size,
                    InetAddress.getByName("255.255.255.255"), DiscoveryDefaults.PORT_UDP,
                )
            )

            // Coleta respostas dentro da janela de varredura.
            val deadline = System.currentTimeMillis() + SWEEP_TIMEOUT_MS
            for (socket in sockets) {
                val buf = ByteArray(1024)
                while (System.currentTimeMillis() < deadline) {
                    try {
                        val packet = DatagramPacket(buf, buf.size)
                        socket.receive(packet)
                        val reply = json.decodeFromString(
                            IdentityReply.serializer(),
                            String(packet.data, 0, packet.length, Charsets.UTF_8),
                        )
                        if (reply.id == selfId) continue // nunca listar a si mesmo
                        onFound(
                            DiscoveredDevice(
                                id = reply.id,
                                name = reply.name,
                                address = packet.address.hostAddress ?: continue,
                                port = reply.port,
                                isTv = reply.tv,
                            )
                        )
                    } catch (e: SocketTimeoutException) {
                        break
                    } catch (e: Exception) {
                        continue
                    }
                }
            }
        } catch (e: Exception) {
            // Sem rede disponível — próxima varredura tenta de novo.
        } finally {
            sockets.forEach { runCatching { it.close() } }
        }
    }

    companion object {
        const val PING_MESSAGE = "FILEFLOW_PING_v1"
        const val SWEEP_INTERVAL_MS = 3000L
        const val SWEEP_TIMEOUT_MS = 1200
    }
}
