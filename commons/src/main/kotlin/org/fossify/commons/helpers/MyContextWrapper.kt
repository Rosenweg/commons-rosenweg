package org.fossify.commons.helpers

import android.content.Context
import android.content.ContextWrapper
import java.util.Locale

// language forcing used at "Use english language", taken from https://stackoverflow.com/a/40704077/1967672
// minSdk 26: der frühere Zweig für Android < 7 (Configuration.locale) ist entfallen.
class MyContextWrapper(context: Context) : ContextWrapper(context) {

    fun wrap(context: Context, language: String): ContextWrapper {
        var newContext = context
        val config = newContext.resources.configuration
        val sysLocale: Locale? = config.locales.get(0)

        if (language != "" && sysLocale!!.language != language) {
            // Aufrufer übergeben einen reinen Sprachcode ("en");
            // forLanguageTag ergibt dafür dasselbe wie Locale(language).
            val locale = Locale.forLanguageTag(language)
            Locale.setDefault(locale)
            config.setLocale(locale)
        }

        newContext = newContext.createConfigurationContext(config)
        return MyContextWrapper(newContext)
    }
}
