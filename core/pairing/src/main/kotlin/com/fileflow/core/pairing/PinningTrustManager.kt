package com.fileflow.core.pairing

import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

/**
 * TrustManager que fixa (pinning) a impressão SHA-256 do certificado do par.
 *
 * - Se [expectedFingerprint] foi informado e confere → conexão autenticada.
 * - Se confere mas não bate → conexão rejeitada (possível impostor).
 * - Se nenhum foi informado (primeiro pareamento por código) → aceita e
 *   expõe [observedFingerprint] para o chamador registrar (TOFU).
 */
class PinningTrustManager(
    private val expectedFingerprint: String?,
) : X509TrustManager {

    @Volatile
    var observedFingerprint: String? = null
        private set

    override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {
        validate(chain)
    }

    override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
        validate(chain)
    }

    override fun getAcceptedIssuers(): Array<X509Certificate> = arrayOf()

    private fun validate(chain: Array<X509Certificate>) {
        if (chain.isEmpty()) throw CertificateException("Cadeia de certificados vazia")
        val cert = chain[0]
        val observed = sha256Hex(cert.encoded)
        observedFingerprint = observed
        val expected = expectedFingerprint ?: return // modo TOFU: registrar depois
        if (!observed.equals(expected, ignoreCase = true)) {
            throw CertificateException(
                "Certificado do par não confere com a impressão registrada"
            )
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
