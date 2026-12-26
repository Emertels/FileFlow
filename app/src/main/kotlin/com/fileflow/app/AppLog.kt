package com.fileflow.app

import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * Registro interno de eventos do app (anel de ~400 linhas): recepção,
 * envios, decisões, rede e crashes. É a fonte do "Enviar relatório do
 * problema" — nunca mais relatório vazio.
 */
object AppLog {

    private const val MAX_LINES = 400
    private val lines = ArrayDeque<String>()
    private val fmt = SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault())

    @Synchronized
    fun log(tag: String, message: String) {
        lines.addLast("${fmt.format(Date())} [$tag] $message")
        while (lines.size > MAX_LINES) lines.removeFirst()
    }

    @Synchronized
    fun dump(): String = if (lines.isEmpty()) "(sem eventos registrados)" else lines.joinToString("\n")
}
