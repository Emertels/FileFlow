package com.fileflow.core.pairing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.io.path.deleteRecursively

class PairingTest {

    @Test
    fun `payload de QR codifica e decodifica`() {
        val payload = PairingPayload(
            v = 1, id = "dev-123", name = "TV da Sala",
            host = "192.168.0.15", port = 41747,
            token = Tokens.pairingToken(), tv = true,
        )
        val encoded = PairingCodec.encode(payload)
        assertTrue(encoded.startsWith("FF1:"))
        assertEquals(payload, PairingCodec.decode(encoded))
    }

    @Test
    fun `texto qualquer não decodifica`() {
        assertNull(PairingCodec.decode("https://exemplo.com/abc"))
        assertNull(PairingCodec.decode("FF1:!!!invalido!!!"))
    }

    @Test
    fun `código numérico tem 6 dígitos e compara em tempo constante`() {
        val code = PairingCode.generate()
        assertTrue(code.matches(Regex("\\d{6}")))
        assertTrue(PairingCode.matches(code, code))
        assertFalse(PairingCode.matches(code, if (code == "000000") "000001" else "000000"))
    }

    @Test
    fun `identidade gera, salva e recarrega com mesma impressão`() {
        val dir = Files.createTempDirectory("ff-identity").toFile()
        try {
            val identity = IdentityFactory.loadOrCreate(dir, "TV Teste")
            val fp1 = identity.fingerprint
            assertTrue(fp1.matches(Regex("[0-9a-f]{64}")))

            val reloaded = IdentityFactory.loadOrCreate(dir, "TV Teste")
            assertEquals(fp1, reloaded.fingerprint)
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `dois aparelhos geram impressões diferentes`() {
        val a = IdentityFactory.loadOrCreate(Files.createTempDirectory("ff-a").toFile(), "A")
        val b = IdentityFactory.loadOrCreate(Files.createTempDirectory("ff-b").toFile(), "B")
        assertFalse(a.fingerprint.equals(b.fingerprint, ignoreCase = true))
    }
}
