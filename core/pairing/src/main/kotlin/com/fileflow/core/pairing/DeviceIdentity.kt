package com.fileflow.core.pairing

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.math.BigInteger
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.Date
import javax.net.ssl.KeyManagerFactory
import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder

/**
 * Identidade TLS do aparelho: par de chaves RSA + certificado autoassinado,
 * guardados num keystore PKCS#12 no armazenamento privado do app.
 *
 * A impressão SHA-256 do certificado é a âncora de confiança: quem pareia
 * via QR recebe a impressão no próprio QR; quem pareia por código numérico
 * fixa a impressão na primeira conexão bem-sucedida (TOFU autenticado).
 */
class DeviceIdentity private constructor(
    private val keyStore: KeyStore,
    private val password: CharArray,
    private val alias: String,
) {
    val certificate: X509Certificate =
        keyStore.getCertificate(alias) as X509Certificate

    /** SHA-256 do certificado codificado, em hexadecimal minúsculo. */
    val fingerprint: String by lazy {
        Hashing.sha256Hex(certificate.encoded) // reuse
    }

    fun keyManagers(): Array<javax.net.ssl.KeyManager> {
        val kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
        kmf.init(keyStore, password)
        return kmf.keyManagers
    }

    fun saveTo(file: File) {
        FileOutputStream(file).use { keyStore.store(it, password) }
    }

    companion object {
        private const val ALIAS = "fileflow"

        fun load(file: File, password: CharArray): DeviceIdentity {
            val ks = KeyStore.getInstance("PKCS12")
            FileInputStream(file).use { ks.load(it, password) }
            return DeviceIdentity(ks, password, ALIAS)
        }

        /** Gera uma nova identidade (par de chaves + certificado autoassinado de 10 anos). */
        fun generate(deviceName: String, password: CharArray): DeviceIdentity {
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048)
            val keyPair: KeyPair = kpg.generateKeyPair()

            val now = System.currentTimeMillis()
            val subject = X500Name("CN=$deviceName,O=FileFlow")
            val builder = JcaX509v3CertificateBuilder(
                subject,
                BigInteger(64, SecureRandom()),
                Date(now),
                Date(now + 365L * 10 * 24 * 60 * 60 * 1000),
                subject,
                keyPair.public,
            )
            val signer = JcaContentSignerBuilder("SHA256withRSA").build(keyPair.private)
            val cert = JcaX509CertificateConverter().getCertificate(builder.build(signer))

            val ks = KeyStore.getInstance("PKCS12")
            ks.load(null, null)
            ks.setKeyEntry(ALIAS, keyPair.private, password, arrayOf(cert))
            return DeviceIdentity(ks, password, ALIAS)
        }
    }
}

private object Hashing {
    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").let {
            it.update(bytes)
            it.digest().joinToString("") { b -> "%02x".format(b) }
        }
}

/** Cria/carrega a identidade do dispositivo no diretório privado indicado. */
object IdentityFactory {
    fun loadOrCreate(dir: File, deviceName: String): DeviceIdentity {
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "identity.p12")
        val password = "fileflow-local".toCharArray()
        return if (file.exists()) {
            try {
                DeviceIdentity.load(file, password)
            } catch (e: Exception) {
                val fresh = DeviceIdentity.generate(deviceName, password)
                fresh.saveTo(file)
                fresh
            }
        } else {
            val fresh = DeviceIdentity.generate(deviceName, password)
            fresh.saveTo(file)
            fresh
        }
    }
}
