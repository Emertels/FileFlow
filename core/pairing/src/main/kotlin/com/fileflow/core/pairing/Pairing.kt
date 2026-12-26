package com.fileflow.core.pairing

import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Conteúdo do QR code exibido pela TV (ou pelo celular que recebe). */
@Serializable
data class PairingPayload(
    val v: Int,
    val id: String,
    val name: String,
    val host: String,
    val port: Int,
    /** Token opaco de pareamento; quem o apresenta recebe o status de confiável. */
    val token: String,
    val tv: Boolean,
)

/** Codifica/decodifica o payload do QR: `FF1:` + base64url(JSON). */
object PairingCodec {
    /** Prefixo mágico do payload de QR (v1 do FileFlow). */
    const val QR_PREFIX: String = "FF1:"

    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    fun encode(payload: PairingPayload): String {
        val data = json.encodeToString(PairingPayload.serializer(), payload)
            .toByteArray(Charsets.UTF_8)
        return QR_PREFIX + java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(data)
    }

    fun decode(text: String): PairingPayload? {
        if (!text.startsWith(QR_PREFIX)) return null
        return try {
            val base64 = text.removePrefix(QR_PREFIX)
            val bytes = java.util.Base64.getUrlDecoder().decode(base64)
            json.decodeFromString(PairingPayload.serializer(), bytes.toString(Charsets.UTF_8))
        } catch (e: Exception) {
            null
        }
    }
}

/** Gerador/verificador do código numérico de 6 dígitos (alternativa ao QR). */
object PairingCode {
    private val random = SecureRandom()

    fun generate(): String = "%06d".format(random.nextInt(1_000_000))

    /** Comparação em tempo constante para evitar ataque por temporização. */
    fun matches(typed: String, expected: String): Boolean {
        val a = MessageDigest.getInstance("SHA-256").digest(typed.toByteArray())
        val b = MessageDigest.getInstance("SHA-256").digest(expected.toByteArray())
        return MessageDigest.isEqual(a, b)
    }
}

/** Geradores de identificadores e tokens opacos. */
object Tokens {
    private val random = SecureRandom()

    fun deviceId(): String = randomHex(8)

    /** Token de pareamento de 32 bytes em hexadecimal. */
    fun pairingToken(): String = randomHex(32)

    fun randomHex(byteCount: Int): String {
        val bytes = ByteArray(byteCount)
        random.nextBytes(bytes)
        val sb = StringBuilder(byteCount * 2)
        for (b in bytes) sb.append("%02x".format(b))
        return sb.toString()
    }
}
