package de.luma.calendar.i18n

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import de.luma.calendar.data.SettingsStore
import java.util.Locale

enum class AppLanguage(val tag: String, val label: String) {
    SYSTEM("", "Systemsprache"), GERMAN("de", "Deutsch"), ENGLISH("en", "Englisch");
    companion object {
        fun fromTag(tag: String): AppLanguage {
            if (tag.isBlank()) return SYSTEM
            val locale = Locale.forLanguageTag(tag)
            return entries.firstOrNull { it.tag.isNotBlank() && it.tag == locale.language } ?: SYSTEM
        }
    }
}

object AppLocale {
    fun language(context: Context): AppLanguage = if (Build.VERSION.SDK_INT >= 33)
        AppLanguage.fromTag(context.getSystemService(LocaleManager::class.java).applicationLocales[0]?.toLanguageTag().orEmpty())
    else SettingsStore(context).storedLanguage()

    fun systemLocale(): Locale = Resources.getSystem().configuration.locales[0]
    fun systemLocales(): List<Locale> = Resources.getSystem().configuration.locales.toList()
    fun systemLocales(context: Context): List<Locale> = (if (Build.VERSION.SDK_INT >= 33) runCatching { context.getSystemService(LocaleManager::class.java).systemLocales.toList() }.getOrNull()?.ifEmpty { null } else null) ?: systemLocales()
    private fun LocaleList.toList() = (0 until size()).map { get(it) }
    fun firstSupported(locales: List<Locale>, selected: AppLanguage = AppLanguage.SYSTEM): Locale = locales.firstOrNull { selected != AppLanguage.SYSTEM && AppLanguage.fromTag(it.toLanguageTag()) == selected }
        ?: locales.firstOrNull { AppLanguage.fromTag(it.toLanguageTag()) != AppLanguage.SYSTEM } ?: locales.firstOrNull() ?: Locale.ENGLISH
    fun locale(context: Context): Locale {
        val selected = language(context)
        return resolve(selected, firstSupported(systemLocales(context), selected))
    }
    fun resolve(selected: AppLanguage, system: Locale): Locale {
        val supported = AppLanguage.fromTag(system.toLanguageTag())
        if (selected != AppLanguage.SYSTEM) return if (supported == selected) system else Locale.forLanguageTag(selected.tag)
        return if (supported == AppLanguage.SYSTEM) Locale.ENGLISH else system
    }
    fun wrap(context: Context): Context {
        val config = Configuration()
        config.setLocales(LocaleList(locale(context)))
        return context.createConfigurationContext(config)
    }
    fun set(context: Context, language: AppLanguage) {
        if (Build.VERSION.SDK_INT >= 33) context.getSystemService(LocaleManager::class.java)
            .applicationLocales = LocaleList.forLanguageTags(language.tag)
    }
}
