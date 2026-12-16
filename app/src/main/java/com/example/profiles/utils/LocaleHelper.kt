package com.example.profiles.utils

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import java.util.Locale

/** Applies the language chosen in Settings ("system", "en" or "ru"). */
object LocaleHelper {
    fun wrap(context: Context, language: String): Context {
        if (language == "system") {
            Locale.setDefault(Resources.getSystem().configuration.locales[0])
            return context
        }
        val locale = Locale.forLanguageTag(language)
        Locale.setDefault(locale)
        val config = Configuration(context.resources.configuration)
        config.setLocale(locale)
        return context.createConfigurationContext(config)
    }
}
