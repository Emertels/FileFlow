package com.fileflow.app

import android.content.Context
import java.util.Locale

/**
 * Aplicação do idioma escolhido nas configurações.
 *
 * O ajuste também é espelhado num SharedPreferences para leitura síncrona
 * em [attachBaseContext] (DataStore é assíncrono e chega tarde demais para
 * a primeira renderização). Ao trocar o idioma, a Activity é recriada —
 * é o [recreate] chamado pela tela de Ajustes — e o novo contexto já nasce
 * com o idioma certo, inclusive notificações e telas secundárias.
 */
object LocaleHelper {

    private const val PREFS = "fileflow_locale"
    private const val KEY = "language" // "system" | "pt-BR" | "en" | "es" | ...

    fun setLanguage(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, tag).apply()
    }

    fun getLanguage(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, "system") ?: "system"

    /** Envolve o contexto com o idioma escolhido (chamar em attachBaseContext). */
    fun wrap(context: Context): Context = wrapWith(context, getLanguage(context))

    /**
     * Envolve o contexto com uma tag específica de idioma.
     * "system" devolve o contexto original (idioma do aparelho).
     * Usado tanto no arranque (attachBaseContext) quanto ao vivo na UI,
     * via CompositionLocal — troca de idioma em tempo real, sem recriar tela.
     */
    fun wrapWith(context: Context, tag: String): Context {
        if (tag == "system" || tag.isBlank()) return context
        return try {
            val locale = Locale.forLanguageTag(tag)
            val config = android.content.res.Configuration(context.resources.configuration)
            config.setLocale(locale)
            config.setLocales(android.os.LocaleList(locale))
            context.createConfigurationContext(config)
        } catch (e: Exception) {
            context
        }
    }
}
