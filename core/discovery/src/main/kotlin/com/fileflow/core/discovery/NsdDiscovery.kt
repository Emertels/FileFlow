package com.fileflow.core.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.fileflow.core.model.DeviceInfo
import com.fileflow.core.model.DiscoveredDevice

/**
 * Descoberta e anúncio via NSD (mDNS/Bonjour), o mecanismo nativo do Android
 * para redes locais. Funciona em Wi-Fi e Ethernet; roteadores que bloqueiam
 * multicast (redes de hóspedes, alguns repetidores) exigem o fallback por
 * broadcast UDP em [BroadcastDiscovery].
 *
 * Usa as APIs clássicas do NsdManager (com deprecação a partir da API 34,
 * porém funcionais) para cobrir aparelhos de TV antigos — minSdk 21.
 */
class NsdDiscovery(context: Context) {

    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager

    private var registrationListener: NsdManager.RegistrationListener? = null
    private var discoveryListener: NsdManager.DiscoveryListener? = null

    /** Sessões mDNS morrem silenciosamente no Android 9 — sempre encerrar antes de reabrir. */
    fun stopDiscovery() {
        val listener = discoveryListener ?: return
        try {
            @Suppress("DEPRECATION")
            nsd.stopServiceDiscovery(listener)
        } catch (e: Exception) {
            // Sessão já morta — nada a fazer.
        }
        discoveryListener = null
    }

    fun startAdvertising(self: DeviceInfo, port: Int) {
        stopAdvertising()
        val info = NsdServiceInfo().apply {
            serviceName = self.name
            serviceType = DiscoveryDefaults.SERVICE_TYPE
            setPort(port)
            setAttribute("id", self.id)
            setAttribute("tv", self.platform)
            setAttribute("ver", self.appVersion.toString())
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) {}
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) {}
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {}
        }
        registrationListener = listener
        @Suppress("DEPRECATION")
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    fun stopAdvertising() {
        registrationListener?.let {
            runCatching {
                @Suppress("DEPRECATION")
                nsd.unregisterService(it)
            }
        }
        registrationListener = null
    }

    /** Inicia a busca; entrega dispositivos conforme aparecem (exceto a si mesmo). */
    fun startDiscovery(
        selfId: String,
        onFound: (DiscoveredDevice) -> Unit,
        onLost: (String) -> Unit,
    ) {
        stopDiscovery() // sessões mDNS morrem silenciosamente no Android 9
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                nsd.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {}
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        val host = info.host?.hostAddress ?: return
                        val id = info.attributes["id"]?.decodeToString() ?: info.serviceName
                        if (id == selfId) return // nunca listar a si mesmo
                        val platform = info.attributes["tv"]?.decodeToString() ?: "phone"
                        onFound(
                            DiscoveredDevice(
                                id = id,
                                name = info.serviceName,
                                address = host,
                                port = info.port,
                                isTv = platform == "tv",
                            )
                        )
                    }
                })
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                onLost(serviceInfo.serviceName)
            }
        }
        @Suppress("DEPRECATION")
        nsd.discoverServices(DiscoveryDefaults.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    }
}
