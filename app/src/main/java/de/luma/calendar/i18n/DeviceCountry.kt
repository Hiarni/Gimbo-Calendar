package de.luma.calendar.i18n

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

object DeviceCountry {
    private val CODE = Regex("[A-Z]{2}")
    fun first(vararg sources: () -> String?): String? = sources.firstNotNullOfOrNull { source ->
        runCatching(source).getOrNull()?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.matches(CODE) && it != "ZZ" }
    }
    fun find(context: Context): String? {
        val phone = runCatching { context.getSystemService(TelephonyManager::class.java) }.getOrNull()
        return first({ phone?.simCountryIso }, { phone?.networkCountryIso }, { android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id) },
            { AppLocale.systemLocales(context).firstOrNull { it.country.length == 2 }?.country })
    }
}
