package com.fileflow.core.protocol

import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** Utilitários de SHA-256 para verificação de integridade. */
object Hashing {

    fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            append("0123456789abcdef"[v ushr 4])
            append("0123456789abcdef"[v and 0x0F])
        }
    }

    /** SHA-256 de um arquivo lido em blocos — nunca carrega o arquivo na memória. */
    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                digest.update(buf, 0, n)
            }
        }
        return hex(digest.digest())
    }

    fun sha256Hex(input: InputStream): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(128 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            digest.update(buf, 0, n)
        }
        return hex(digest.digest())
    }

    /** Saída que calcula o hash incremental dos bytes que passam por ela. */
    class DigestOutputStream(private val delegate: OutputStream) : OutputStream() {
        private val digest = MessageDigest.getInstance("SHA-256")

        override fun write(b: Int) {
            delegate.write(b)
            digest.update(b.toByte())
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            digest.update(b, off, len)
        }

        override fun flush() = delegate.flush()

        override fun close() = delegate.close()

        fun hexDigest(): String = hex(digest.digest())
    }
}
