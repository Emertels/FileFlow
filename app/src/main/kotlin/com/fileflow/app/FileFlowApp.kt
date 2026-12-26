package com.fileflow.app

import android.app.Application
import java.io.File

class FileFlowApp : Application() {

    companion object {
        lateinit var graph: AppGraph
            private set
    }

    override fun onCreate() {
        super.onCreate()
        // Deixa rastro de qualquer crash em disco para diagnóstico remoto
        // (o usuário não tem adb à mão) e segue o fluxo normal de encerramento.
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                AppLog.log("CRASH", "Fechamento inesperado: $e")
                File(filesDir, "crash.log").appendText(
                    "[${System.currentTimeMillis()}] v1.0.0 lang=${LocaleHelper.getLanguage(this)} " +
                        "${thread.name}: $e\n" + e.stackTraceToString() + "\n\n"
                )
            }
            previous?.uncaughtException(thread, e)
        }
        graph = AppGraph(this)
        graph.init()
    }
}
