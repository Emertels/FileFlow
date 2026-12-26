package com.fileflow.core.discovery

/** Portas padrão do FileFlow na rede local. */
object DiscoveryDefaults {
    /** TCP/TLS do serviço de transferência. */
    const val PORT_TCP: Int = 41747

    /** UDP de descoberta por broadcast. */
    const val PORT_UDP: Int = 41748

    /** Tipo de serviço mDNS. */
    const val SERVICE_TYPE: String = "_fileflow._tcp."
}
