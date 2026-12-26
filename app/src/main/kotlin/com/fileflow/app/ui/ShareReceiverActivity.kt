package com.fileflow.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import com.fileflow.app.MainActivity

/**
 * Alvo do menu "Compartilhar" do Android: repassa a intenção original
 * (com os arquivos) para a MainActivity, que extrai os URIs tanto no
 * arranque a frio quanto via onNewIntent (app já aberto).
 */
class ShareReceiverActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.fileflow.app.LocaleHelper.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val forwarded = Intent(intent).setClass(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        startActivity(forwarded)
        finish()
    }
}
