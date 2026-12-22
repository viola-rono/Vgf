package com.telefam.forrum.data.contacts

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale
import java.util.TimeZone

data class DeviceDiscoverySignals(
    val countryIso: String?,
    val timezoneId: String?,
    val languageTag: String?
)

/**
 * Reads coarse, zero-permission device signals (SIM/network country, locale, timezone)
 * to rank nearby registered users without requesting precise GPS location permissions.
 */
object DeviceSignalsProvider {

    private val isoRegex = Regex("^[A-Z]{2}$")
    private val langRegex = Regex("^[a-z]{2,3}(-[A-Za-z0-9]{2,8})?$")

    fun collect(context: Context): DeviceDiscoverySignals {
        val tm = runCatching {
            context.applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        }.getOrNull()

        val countryCandidate = listOfNotNull(
            runCatching { tm?.simCountryIso }.getOrNull(),
            runCatching { tm?.networkCountryIso }.getOrNull(),
            runCatching { Locale.getDefault().country }.getOrNull()
        )
            .map { it.trim().uppercase(Locale.ROOT) }
            .firstOrNull { isoRegex.matches(it) }

        val tzCandidate = runCatching { TimeZone.getDefault().id?.trim() }
            .getOrNull()
            ?.takeIf { it.length in 2..64 }

        val locale = Locale.getDefault()
        val langRaw = runCatching {
            val lang = locale.language.trim().lowercase(Locale.ROOT)
            val region = locale.country.trim().uppercase(Locale.ROOT)
            if (lang.isEmpty()) null else if (region.length == 2) "$lang-$region" else lang
        }.getOrNull()
        val langCandidate = langRaw?.takeIf { langRegex.matches(it) }

        return DeviceDiscoverySignals(
            countryIso = countryCandidate,
            timezoneId = tzCandidate,
            languageTag = langCandidate
        )
    }
}
