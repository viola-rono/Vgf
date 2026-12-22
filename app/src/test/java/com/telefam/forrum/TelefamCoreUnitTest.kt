package com.telefam.forrum

import com.telefam.forrum.data.country.CountryCatalog
import com.telefam.forrum.data.network.TelefamApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelefamCoreUnitTest {

    @Test
    fun countryCatalogContainsGlobalEntries() {
        assertTrue(CountryCatalog.allCountries.size >= 200)
        assertNotNull(CountryCatalog.allCountries.find { it.isoCode == "KE" && it.dialCode == "+254" })
        assertNotNull(CountryCatalog.allCountries.find { it.isoCode == "US" && it.dialCode == "+1" })
    }

    @Test
    fun normalizeToE164StripsLeadingZeroAndValidatesLength() {
        val kenya = CountryCatalog.allCountries.first { it.isoCode == "KE" }
        assertEquals("+254712345678", CountryCatalog.normalizeToE164(kenya, "0712 345 678"))
        assertEquals("+254712345678", CountryCatalog.normalizeToE164(kenya, "712345678"))
        assertEquals("+254712345678", CountryCatalog.normalizeToE164(kenya, "+254712345678"))
        assertNull(CountryCatalog.normalizeToE164(kenya, "12"))
        assertNull(CountryCatalog.normalizeToE164(kenya, "abc"))
    }

    @Test
    fun searchPrioritizesSuggestedCountriesAndMatchesDialCode() {
        val kenya = CountryCatalog.allCountries.first { it.isoCode == "KE" }
        val results = CountryCatalog.search("+254", listOf(kenya))
        assertTrue(results.isNotEmpty())
        assertEquals("KE", results.first().isoCode)
    }

    @Test
    fun formatDisplayGroupsDigitsCleanly() {
        val kenya = CountryCatalog.allCountries.first { it.isoCode == "KE" }
        assertEquals("+254 712 345678", CountryCatalog.formatDisplayNumber("+254712345678", kenya))
    }

    @Test
    fun sanitizeBaseUrlAppendsTrailingSlashAndDefaultsSafely() {
        assertEquals("https://api.telefam.app/", TelefamApiClient.sanitizeBaseUrl(""))
        assertEquals("https://api.telefam.app/", TelefamApiClient.sanitizeBaseUrl("api.telefam.app"))
        assertEquals("https://api.telefam.app/", TelefamApiClient.sanitizeBaseUrl("https://api.telefam.app/"))
    }
}
