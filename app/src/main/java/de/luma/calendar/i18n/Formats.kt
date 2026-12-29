package de.luma.calendar.i18n

import android.content.Context
import android.text.format.DateFormat
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object Formats {
    private val cache = ConcurrentHashMap<Pair<Locale, String>, DateTimeFormatter>()
    fun pattern(locale: Locale, skeleton: String): DateTimeFormatter = cache.getOrPut(locale to skeleton) {
        runCatching { DateTimeFormatter.ofPattern(supported(DateFormat.getBestDateTimePattern(locale, skeleton)), locale) }.getOrElse {
            val time = skeleton.any { it in "Hhjk" }
            val date = skeleton.any { it in "yMLdE" }
            when {
                time && date -> DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                time -> DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            }.withLocale(locale)
        }
    }
    fun supported(pattern: String): String {
        val result = StringBuilder()
        var quoted = false
        pattern.forEach { char ->
            if (char == '\'') quoted = !quoted
            result.append(if (!quoted && (char == 'B' || char == 'b')) 'a' else char)
        }
        return result.toString().replace(Regex("a{2,}"), "a")
    }
    fun is24Hour(context: Context): Boolean = android.provider.Settings.System.getString(context.contentResolver, android.provider.Settings.System.TIME_12_24)?.let { it == "24" }
        ?: DateFormat.getBestDateTimePattern(AppLocale.systemLocales(context).firstOrNull() ?: Locale.getDefault(), "jm").contains('H')
    private fun clock(context: Context) = if (is24Hour(context)) "Hm" else "hm"
    fun monthTitle(locale: Locale) = pattern(locale, "yMMMM")
    fun dayTitle(locale: Locale) = pattern(locale, "MMMMEEEEd")
    fun fullDate(locale: Locale) = pattern(locale, "yMMMMEEEEd")
    fun mediumDate(locale: Locale) = pattern(locale, "yMMMd")
    fun shortDay(locale: Locale) = pattern(locale, "MMMEd")
    fun numericDay(locale: Locale) = pattern(locale, "ddMM")
    fun time(context: Context, locale: Locale) = pattern(locale, clock(context))
    fun timeText(context: Context, locale: Locale, value: String): String = runCatching { LocalTime.parse(value).format(time(context, locale)) }.getOrDefault(value)
    fun hour(context: Context, locale: Locale) = pattern(locale, if (is24Hour(context)) "Hm" else "ha")
    fun dayTime(context: Context, locale: Locale) = pattern(locale, "MMMd" + clock(context))
    fun dateTime(context: Context, locale: Locale) = pattern(locale, "yMMMd" + clock(context))
}
