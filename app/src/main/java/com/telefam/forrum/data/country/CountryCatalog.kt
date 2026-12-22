package com.telefam.forrum.data.country

import android.content.Context
import android.telephony.TelephonyManager
import java.util.Locale

data class CountryInfo(
    val isoCode: String,
    val name: String,
    val dialCode: String
) {
    val flagEmoji: String
        get() {
            if (isoCode.length != 2) return ""
            val upper = isoCode.uppercase(Locale.US)
            val first = Character.codePointAt(upper, 0) - 0x41 + 0x1F1E6
            val second = Character.codePointAt(upper, 1) - 0x41 + 0x1F1E6
            return String(Character.toChars(first)) + String(Character.toChars(second))
        }
}

object CountryCatalog {

    // Full global ISO-3166 country calling code directory (sorted alphabetically)
    val allCountries: List<CountryInfo> by lazy {
        listOf(
            CountryInfo("AF", "Afghanistan", "+93"),
            CountryInfo("AL", "Albania", "+355"),
            CountryInfo("DZ", "Algeria", "+213"),
            CountryInfo("AS", "American Samoa", "+1684"),
            CountryInfo("AD", "Andorra", "+376"),
            CountryInfo("AO", "Angola", "+244"),
            CountryInfo("AI", "Anguilla", "+1264"),
            CountryInfo("AG", "Antigua and Barbuda", "+1268"),
            CountryInfo("AR", "Argentina", "+54"),
            CountryInfo("AM", "Armenia", "+374"),
            CountryInfo("AW", "Aruba", "+297"),
            CountryInfo("AU", "Australia", "+61"),
            CountryInfo("AT", "Austria", "+43"),
            CountryInfo("AZ", "Azerbaijan", "+994"),
            CountryInfo("BS", "Bahamas", "+1242"),
            CountryInfo("BH", "Bahrain", "+973"),
            CountryInfo("BD", "Bangladesh", "+880"),
            CountryInfo("BB", "Barbados", "+1246"),
            CountryInfo("BY", "Belarus", "+375"),
            CountryInfo("BE", "Belgium", "+32"),
            CountryInfo("BZ", "Belize", "+501"),
            CountryInfo("BJ", "Benin", "+229"),
            CountryInfo("BM", "Bermuda", "+1441"),
            CountryInfo("BT", "Bhutan", "+975"),
            CountryInfo("BO", "Bolivia", "+591"),
            CountryInfo("BA", "Bosnia and Herzegovina", "+387"),
            CountryInfo("BW", "Botswana", "+267"),
            CountryInfo("BR", "Brazil", "+55"),
            CountryInfo("IO", "British Indian Ocean Territory", "+246"),
            CountryInfo("VG", "British Virgin Islands", "+1284"),
            CountryInfo("BN", "Brunei", "+673"),
            CountryInfo("BG", "Bulgaria", "+359"),
            CountryInfo("BF", "Burkina Faso", "+226"),
            CountryInfo("BI", "Burundi", "+257"),
            CountryInfo("KH", "Cambodia", "+855"),
            CountryInfo("CM", "Cameroon", "+237"),
            CountryInfo("CA", "Canada", "+1"),
            CountryInfo("CV", "Cape Verde", "+238"),
            CountryInfo("KY", "Cayman Islands", "+1345"),
            CountryInfo("CF", "Central African Republic", "+236"),
            CountryInfo("TD", "Chad", "+235"),
            CountryInfo("CL", "Chile", "+56"),
            CountryInfo("CN", "China", "+86"),
            CountryInfo("CO", "Colombia", "+57"),
            CountryInfo("KM", "Comoros", "+269"),
            CountryInfo("CG", "Congo", "+242"),
            CountryInfo("CD", "Congo (DRC)", "+243"),
            CountryInfo("CK", "Cook Islands", "+682"),
            CountryInfo("CR", "Costa Rica", "+506"),
            CountryInfo("CI", "Cote d'Ivoire", "+225"),
            CountryInfo("HR", "Croatia", "+385"),
            CountryInfo("CU", "Cuba", "+53"),
            CountryInfo("CW", "Curacao", "+599"),
            CountryInfo("CY", "Cyprus", "+357"),
            CountryInfo("CZ", "Czech Republic", "+420"),
            CountryInfo("DK", "Denmark", "+45"),
            CountryInfo("DJ", "Djibouti", "+253"),
            CountryInfo("DM", "Dominica", "+1767"),
            CountryInfo("DO", "Dominican Republic", "+1809"),
            CountryInfo("EC", "Ecuador", "+593"),
            CountryInfo("EG", "Egypt", "+20"),
            CountryInfo("SV", "El Salvador", "+503"),
            CountryInfo("GQ", "Equatorial Guinea", "+240"),
            CountryInfo("ER", "Eritrea", "+291"),
            CountryInfo("EE", "Estonia", "+372"),
            CountryInfo("SZ", "Eswatini", "+268"),
            CountryInfo("ET", "Ethiopia", "+251"),
            CountryInfo("FK", "Falkland Islands", "+500"),
            CountryInfo("FO", "Faroe Islands", "+298"),
            CountryInfo("FJ", "Fiji", "+679"),
            CountryInfo("FI", "Finland", "+358"),
            CountryInfo("FR", "France", "+33"),
            CountryInfo("GF", "French Guiana", "+594"),
            CountryInfo("PF", "French Polynesia", "+689"),
            CountryInfo("GA", "Gabon", "+241"),
            CountryInfo("GM", "Gambia", "+220"),
            CountryInfo("GE", "Georgia", "+995"),
            CountryInfo("DE", "Germany", "+49"),
            CountryInfo("GH", "Ghana", "+233"),
            CountryInfo("GI", "Gibraltar", "+350"),
            CountryInfo("GR", "Greece", "+30"),
            CountryInfo("GL", "Greenland", "+299"),
            CountryInfo("GD", "Grenada", "+1473"),
            CountryInfo("GP", "Guadeloupe", "+590"),
            CountryInfo("GU", "Guam", "+1671"),
            CountryInfo("GT", "Guatemala", "+502"),
            CountryInfo("GN", "Guinea", "+224"),
            CountryInfo("GW", "Guinea-Bissau", "+245"),
            CountryInfo("GY", "Guyana", "+592"),
            CountryInfo("HT", "Haiti", "+509"),
            CountryInfo("HN", "Honduras", "+504"),
            CountryInfo("HK", "Hong Kong", "+852"),
            CountryInfo("HU", "Hungary", "+36"),
            CountryInfo("IS", "Iceland", "+354"),
            CountryInfo("IN", "India", "+91"),
            CountryInfo("ID", "Indonesia", "+62"),
            CountryInfo("IR", "Iran", "+98"),
            CountryInfo("IQ", "Iraq", "+964"),
            CountryInfo("IE", "Ireland", "+353"),
            CountryInfo("IL", "Israel", "+972"),
            CountryInfo("IT", "Italy", "+39"),
            CountryInfo("JM", "Jamaica", "+1876"),
            CountryInfo("JP", "Japan", "+81"),
            CountryInfo("JO", "Jordan", "+962"),
            CountryInfo("KZ", "Kazakhstan", "+7"),
            CountryInfo("KE", "Kenya", "+254"),
            CountryInfo("KI", "Kiribati", "+686"),
            CountryInfo("XK", "Kosovo", "+383"),
            CountryInfo("KW", "Kuwait", "+965"),
            CountryInfo("KG", "Kyrgyzstan", "+996"),
            CountryInfo("LA", "Laos", "+856"),
            CountryInfo("LV", "Latvia", "+371"),
            CountryInfo("LB", "Lebanon", "+961"),
            CountryInfo("LS", "Lesotho", "+266"),
            CountryInfo("LR", "Liberia", "+231"),
            CountryInfo("LY", "Libya", "+218"),
            CountryInfo("LI", "Liechtenstein", "+423"),
            CountryInfo("LT", "Lithuania", "+370"),
            CountryInfo("LU", "Luxembourg", "+352"),
            CountryInfo("MO", "Macau", "+853"),
            CountryInfo("MG", "Madagascar", "+261"),
            CountryInfo("MW", "Malawi", "+265"),
            CountryInfo("MY", "Malaysia", "+60"),
            CountryInfo("MV", "Maldives", "+960"),
            CountryInfo("ML", "Mali", "+223"),
            CountryInfo("MT", "Malta", "+356"),
            CountryInfo("MH", "Marshall Islands", "+692"),
            CountryInfo("MQ", "Martinique", "+596"),
            CountryInfo("MR", "Mauritania", "+222"),
            CountryInfo("MU", "Mauritius", "+230"),
            CountryInfo("YT", "Mayotte", "+262"),
            CountryInfo("MX", "Mexico", "+52"),
            CountryInfo("FM", "Micronesia", "+691"),
            CountryInfo("MD", "Moldova", "+373"),
            CountryInfo("MC", "Monaco", "+377"),
            CountryInfo("MN", "Mongolia", "+976"),
            CountryInfo("ME", "Montenegro", "+382"),
            CountryInfo("MS", "Montserrat", "+1664"),
            CountryInfo("MA", "Morocco", "+212"),
            CountryInfo("MZ", "Mozambique", "+258"),
            CountryInfo("MM", "Myanmar", "+95"),
            CountryInfo("NA", "Namibia", "+264"),
            CountryInfo("NR", "Nauru", "+674"),
            CountryInfo("NP", "Nepal", "+977"),
            CountryInfo("NL", "Netherlands", "+31"),
            CountryInfo("NC", "New Caledonia", "+687"),
            CountryInfo("NZ", "New Zealand", "+64"),
            CountryInfo("NI", "Nicaragua", "+505"),
            CountryInfo("NE", "Niger", "+227"),
            CountryInfo("NG", "Nigeria", "+234"),
            CountryInfo("NU", "Niue", "+683"),
            CountryInfo("KP", "North Korea", "+850"),
            CountryInfo("MK", "North Macedonia", "+389"),
            CountryInfo("MP", "Northern Mariana Islands", "+1670"),
            CountryInfo("NO", "Norway", "+47"),
            CountryInfo("OM", "Oman", "+968"),
            CountryInfo("PK", "Pakistan", "+92"),
            CountryInfo("PW", "Palau", "+680"),
            CountryInfo("PS", "Palestine", "+970"),
            CountryInfo("PA", "Panama", "+507"),
            CountryInfo("PG", "Papua New Guinea", "+675"),
            CountryInfo("PY", "Paraguay", "+595"),
            CountryInfo("PE", "Peru", "+51"),
            CountryInfo("PH", "Philippines", "+63"),
            CountryInfo("PL", "Poland", "+48"),
            CountryInfo("PT", "Portugal", "+351"),
            CountryInfo("PR", "Puerto Rico", "+1787"),
            CountryInfo("QA", "Qatar", "+974"),
            CountryInfo("RE", "Reunion", "+262"),
            CountryInfo("RO", "Romania", "+40"),
            CountryInfo("RU", "Russia", "+7"),
            CountryInfo("RW", "Rwanda", "+250"),
            CountryInfo("KN", "Saint Kitts and Nevis", "+1869"),
            CountryInfo("LC", "Saint Lucia", "+1758"),
            CountryInfo("VC", "Saint Vincent and the Grenadines", "+1784"),
            CountryInfo("WS", "Samoa", "+685"),
            CountryInfo("SM", "San Marino", "+378"),
            CountryInfo("ST", "Sao Tome and Principe", "+239"),
            CountryInfo("SA", "Saudi Arabia", "+966"),
            CountryInfo("SN", "Senegal", "+221"),
            CountryInfo("RS", "Serbia", "+381"),
            CountryInfo("SC", "Seychelles", "+248"),
            CountryInfo("SL", "Sierra Leone", "+232"),
            CountryInfo("SG", "Singapore", "+65"),
            CountryInfo("SX", "Sint Maarten", "+1721"),
            CountryInfo("SK", "Slovakia", "+421"),
            CountryInfo("SI", "Slovenia", "+386"),
            CountryInfo("SB", "Solomon Islands", "+677"),
            CountryInfo("SO", "Somalia", "+252"),
            CountryInfo("ZA", "South Africa", "+27"),
            CountryInfo("KR", "South Korea", "+82"),
            CountryInfo("SS", "South Sudan", "+211"),
            CountryInfo("ES", "Spain", "+34"),
            CountryInfo("LK", "Sri Lanka", "+94"),
            CountryInfo("SD", "Sudan", "+249"),
            CountryInfo("SR", "Suriname", "+597"),
            CountryInfo("SE", "Sweden", "+46"),
            CountryInfo("CH", "Switzerland", "+41"),
            CountryInfo("SY", "Syria", "+963"),
            CountryInfo("TW", "Taiwan", "+886"),
            CountryInfo("TJ", "Tajikistan", "+992"),
            CountryInfo("TZ", "Tanzania", "+255"),
            CountryInfo("TH", "Thailand", "+66"),
            CountryInfo("TL", "Timor-Leste", "+670"),
            CountryInfo("TG", "Togo", "+228"),
            CountryInfo("TO", "Tonga", "+676"),
            CountryInfo("TT", "Trinidad and Tobago", "+1868"),
            CountryInfo("TN", "Tunisia", "+216"),
            CountryInfo("TR", "Turkey", "+90"),
            CountryInfo("TM", "Turkmenistan", "+993"),
            CountryInfo("TC", "Turks and Caicos Islands", "+1649"),
            CountryInfo("TV", "Tuvalu", "+688"),
            CountryInfo("UG", "Uganda", "+256"),
            CountryInfo("UA", "Ukraine", "+380"),
            CountryInfo("AE", "United Arab Emirates", "+971"),
            CountryInfo("GB", "United Kingdom", "+44"),
            CountryInfo("US", "United States", "+1"),
            CountryInfo("UY", "Uruguay", "+598"),
            CountryInfo("UZ", "Uzbekistan", "+998"),
            CountryInfo("VU", "Vanuatu", "+678"),
            CountryInfo("VA", "Vatican City", "+379"),
            CountryInfo("VE", "Venezuela", "+58"),
            CountryInfo("VN", "Vietnam", "+84"),
            CountryInfo("VI", "US Virgin Islands", "+1340"),
            CountryInfo("YE", "Yemen", "+967"),
            CountryInfo("ZM", "Zambia", "+260"),
            CountryInfo("ZW", "Zimbabwe", "+263")
        ).sortedBy { it.name }
    }

    private val byIso: Map<String, CountryInfo> by lazy {
        allCountries.associateBy { it.isoCode.uppercase(Locale.US) }
    }

    /**
     * Passively detects the user's likely country from network, SIM, and locale signals
     * without requiring sensitive runtime permissions.
     */
    fun detectDeviceCountries(context: Context): List<CountryInfo> {
        val candidates = LinkedHashSet<String>()
        try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            tm?.networkCountryIso?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 2 }?.let {
                candidates.add(it)
            }
            tm?.simCountryIso?.trim()?.uppercase(Locale.US)?.takeIf { it.length == 2 }?.let {
                candidates.add(it)
            }
        } catch (_: Throwable) {
            // Gracefully fall back to locale on devices without telephony hardware
        }

        try {
            val locales = context.resources.configuration.locales
            for (i in 0 until locales.size()) {
                locales.get(i).country.trim().uppercase(Locale.US).takeIf { it.length == 2 }?.let {
                    candidates.add(it)
                }
            }
        } catch (_: Throwable) {
            Locale.getDefault().country.trim().uppercase(Locale.US).takeIf { it.length == 2 }?.let {
                candidates.add(it)
            }
        }

        val resolved = candidates.mapNotNull { byIso[it] }
        return resolved.ifEmpty { listOfNotNull(byIso["KE"] ?: byIso["US"]) }
    }

    fun defaultCountry(context: Context): CountryInfo {
        return detectDeviceCountries(context).firstOrNull()
            ?: byIso["KE"]
            ?: allCountries.first()
    }

    fun search(query: String, suggested: List<CountryInfo>): List<CountryInfo> {
        val trimmed = query.trim().lowercase(Locale.US)
        if (trimmed.isEmpty()) return allCountries

        val digitsOnly = trimmed.removePrefix("+")
        val suggestedCodes = suggested.mapTo(HashSet()) { it.isoCode }

        return allCountries.filter { country ->
            country.name.lowercase(Locale.US).contains(trimmed) ||
                country.isoCode.lowercase(Locale.US).contains(trimmed) ||
                country.dialCode.lowercase(Locale.US).contains(trimmed) ||
                (digitsOnly.isNotEmpty() && country.dialCode.removePrefix("+").startsWith(digitsOnly))
        }.sortedWith(
            compareByDescending<CountryInfo> { suggestedCodes.contains(it.isoCode) }
                .thenByDescending { it.name.lowercase(Locale.US).startsWith(trimmed) }
                .thenByDescending { it.dialCode.removePrefix("+") == digitsOnly }
                .thenBy { it.name }
        )
    }

    fun normalizeToE164(country: CountryInfo, rawInput: String): String? {
        val digits = rawInput.filter { it.isDigit() }
        if (digits.isEmpty()) return null
        val dialDigits = country.dialCode.removePrefix("+")
        val nationalDigits = when {
            rawInput.trim().startsWith("+") && digits.startsWith(dialDigits) ->
                digits.removePrefix(dialDigits)
            digits.startsWith("0") && country.isoCode !in setOf("IT", "CI") ->
                digits.trimStart('0')
            else -> digits
        }
        val combined = "$dialDigits$nationalDigits"
        if (combined.length !in 7..15 || nationalDigits.length < 4) return null
        return "+$combined"
    }

    fun formatDisplayNumber(e164: String, country: CountryInfo): String {
        val dialDigits = country.dialCode.removePrefix("+")
        val rawDigits = e164.filter { it.isDigit() }
        val local = if (rawDigits.startsWith(dialDigits)) rawDigits.removePrefix(dialDigits) else rawDigits
        val grouped = when {
            local.length == 9 -> "${local.substring(0, 3)} ${local.substring(3)}"
            local.length == 10 -> "${local.substring(0, 3)} ${local.substring(3, 6)} ${local.substring(6)}"
            local.length > 6 -> "${local.substring(0, 3)} ${local.substring(3)}"
            else -> local
        }
        return "${country.dialCode} $grouped"
    }
}
