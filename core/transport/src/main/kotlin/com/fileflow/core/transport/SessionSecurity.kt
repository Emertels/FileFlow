package com.fileflow.core.transport

import com.fileflow.core.pairing.DeviceIdentity
import com.fileflow.core.pairing.PinningTrustManager
import java.security.MessageDigest
import java.security.cert.Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import java.security.cert.X509Certificate

/**
 * Montagem dos contextos TLS.
 *
 * Modelo de autenticação (mTLS frouxo + verificação na camada de aplicação):
 * ambos os lados apresentam certificado; cada lado fixa a impressão SHA-256
 * do certificado do par. Servidor tolera qualquer certificado de cliente no
 * handshake (não há como saber quem é antes do Hello) e a sessão aplica a
 * regra: fingerprint confiável, token do QR ou código numérico válido.
 */
object SessionSecurity {

    fun fingerprintOf(cert: Certificate): String =
        MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            .joinToString("") { "%02x".format(it) }

    fun peerFingerprint(socket: SSLSocket): String? {
        val certs = socket.session?.peerCertificates ?: return null
        if (certs.isEmpty()) return null
        return fingerprintOf(certs[0])
    }

    /** Contexto do servidor: apresenta a identidade local, tolera o cliente no handshake. */
    fun serverContext(identity: DeviceIdentity): SSLContext {
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(identity.keyManagers(), arrayOf(RelaxedServerTrustManager()), null)
        return ctx
    }

    /** Contexto do cliente: apresenta a identidade local e fixa o certificado do par. */
    fun clientContext(identity: DeviceIdentity, expectedFingerprint: String?): Pair<SSLContext, PinningTrustManager> {
        val pin = PinningTrustManager(expectedFingerprint)
        val ctx = SSLContext.getInstance("TLS")
        ctx.init(identity.keyManagers(), arrayOf<TrustManager>(pin), null)
        return ctx to pin
    }

    /** Aceita qualquer cliente no handshake; a regra de verdade fica no Hello. */
    private class RelaxedServerTrustManager : X509TrustManager {
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
            require(chain.isNotEmpty()) { "Cadeia vazia" }
        }

        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            require(chain.isNotEmpty()) { "Cadeia vazia" }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()
    }
}

/** Medidor de velocidade com janela deslizante de 5 segundos. */
class SpeedMeter {
    private val samples = ArrayDeque<Sample>()
    private var lastBytes = 0L

    private class Sample(val timeMs: Long, val totalBytes: Long)

    @Synchronized
    fun update(totalBytesNow: Long): Long {
        val now = System.currentTimeMillis()
        if (totalBytesNow < lastBytes) { // reinício de arquivo
            samples.clear()
            lastBytes = totalBytesNow
        }
        lastBytes = totalBytesNow
        samples.addLast(Sample(now, totalBytesNow))
        while (samples.size > 1 && now - samples.first().timeMs > 5000) samples.removeFirst()
        if (samples.size < 2) return 0
        val first = samples.first()
        val dt = (now - first.timeMs).coerceAtLeast(1)
        val dBytes = totalBytesNow - first.totalBytes
        return if (dBytes <= 0) 0 else dBytes * 1000 / dt
    }
}
