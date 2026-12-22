import Foundation
import CryptoKit

struct CountryInfo: Identifiable, Hashable {
    let isoCode: String
    let name: String
    let dialCode: String
    var id: String { isoCode }

    var flagEmoji: String {
        isoCode.uppercased().unicodeScalars.reduce("") { partial, scalar in
            guard let regional = UnicodeScalar(127397 + scalar.value) else { return partial }
            return partial + String(regional)
        }
    }
}

enum CountryCatalog {
    static let allCountries: [CountryInfo] = {
        let dialCodes: [String: String] = [
            "AF":"+93","AL":"+355","DZ":"+213","AD":"+376","AO":"+244","AR":"+54","AM":"+374",
            "AU":"+61","AT":"+43","AZ":"+994","BS":"+1242","BH":"+973","BD":"+880","BB":"+1246",
            "BY":"+375","BE":"+32","BZ":"+501","BJ":"+229","BT":"+975","BO":"+591","BA":"+387",
            "BW":"+267","BR":"+55","BN":"+673","BG":"+359","BF":"+226","BI":"+257","KH":"+855",
            "CM":"+237","CA":"+1","CV":"+238","CF":"+236","TD":"+235","CL":"+56","CN":"+86",
            "CO":"+57","KM":"+269","CG":"+242","CD":"+243","CR":"+506","CI":"+225","HR":"+385",
            "CU":"+53","CY":"+357","CZ":"+420","DK":"+45","DJ":"+253","DO":"+1809","EC":"+593",
            "EG":"+20","SV":"+503","GQ":"+240","ER":"+291","EE":"+372","SZ":"+268","ET":"+251",
            "FJ":"+679","FI":"+358","FR":"+33","GA":"+241","GM":"+220","GE":"+995","DE":"+49",
            "GH":"+233","GR":"+30","GT":"+502","GN":"+224","GW":"+245","GY":"+592","HT":"+509",
            "HN":"+504","HK":"+852","HU":"+36","IS":"+354","IN":"+91","ID":"+62","IR":"+98",
            "IQ":"+964","IE":"+353","IL":"+972","IT":"+39","JM":"+1876","JP":"+81","JO":"+962",
            "KZ":"+7","KE":"+254","KW":"+965","KG":"+996","LA":"+856","LV":"+371","LB":"+961",
            "LS":"+266","LR":"+231","LY":"+218","LI":"+423","LT":"+370","LU":"+352","MO":"+853",
            "MG":"+261","MW":"+265","MY":"+60","MV":"+960","ML":"+223","MT":"+356","MR":"+222",
            "MU":"+230","MX":"+52","MD":"+373","MC":"+377","MN":"+976","ME":"+382","MA":"+212",
            "MZ":"+258","MM":"+95","NA":"+264","NP":"+977","NL":"+31","NZ":"+64","NI":"+505",
            "NE":"+227","NG":"+234","KP":"+850","MK":"+389","NO":"+47","OM":"+968","PK":"+92",
            "PS":"+970","PA":"+507","PG":"+675","PY":"+595","PE":"+51","PH":"+63","PL":"+48",
            "PT":"+351","PR":"+1787","QA":"+974","RO":"+40","RU":"+7","RW":"+250","SA":"+966",
            "SN":"+221","RS":"+381","SC":"+248","SL":"+232","SG":"+65","SK":"+421","SI":"+386",
            "SO":"+252","ZA":"+27","KR":"+82","SS":"+211","ES":"+34","LK":"+94","SD":"+249",
            "SR":"+597","SE":"+46","CH":"+41","SY":"+963","TW":"+886","TJ":"+992","TZ":"+255",
            "TH":"+66","TG":"+228","TT":"+1868","TN":"+216","TR":"+90","TM":"+993","UG":"+256",
            "UA":"+380","AE":"+971","GB":"+44","US":"+1","UY":"+598","UZ":"+998","VE":"+58",
            "VN":"+84","YE":"+967","ZM":"+260","ZW":"+263"
        ]
        let locale = Locale(identifier: "en_US")
        return dialCodes.compactMap { iso, dial in
            let name = locale.localizedString(forRegionCode: iso) ?? iso
            return CountryInfo(isoCode: iso, name: name, dialCode: dial)
        }.sorted { $0.name < $1.name }
    }()

    static func detectDeviceCountries() -> [CountryInfo] {
        var codes: [String] = []
        if let region = Locale.current.region?.identifier.uppercased() {
            codes.append(region)
        }
        let matches = codes.compactMap { code in allCountries.first { $0.isoCode == code } }
        if matches.isEmpty, let ke = allCountries.first(where: { $0.isoCode == "KE" }) {
            return [ke]
        }
        return matches
    }

    static func defaultCountry() -> CountryInfo {
        detectDeviceCountries().first ?? allCountries.first { $0.isoCode == "KE" }!
    }

    static func search(_ query: String, suggested: [CountryInfo]) -> [CountryInfo] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !q.isEmpty else { return allCountries }
        let digits = q.hasPrefix("+") ? String(q.dropFirst()) : q
        let suggestedSet = Set(suggested.map(\.isoCode))
        return allCountries.filter {
            $0.name.lowercased().contains(q) ||
            $0.isoCode.lowercased().contains(q) ||
            $0.dialCode.lowercased().contains(q) ||
            (!digits.isEmpty && $0.dialCode.dropFirst().hasPrefix(digits))
        }.sorted { a, b in
            let aSug = suggestedSet.contains(a.isoCode)
            let bSug = suggestedSet.contains(b.isoCode)
            if aSug != bSug { return aSug }
            return a.name < b.name
        }
    }

    static func normalizeToE164(country: CountryInfo, rawInput: String) -> String? {
        let digits = rawInput.filter(\.isNumber)
        guard !digits.isEmpty else { return nil }
        let dialDigits = String(country.dialCode.dropFirst())
        let national: String
        if rawInput.trimmingCharacters(in: .whitespaces).hasPrefix("+"), digits.hasPrefix(dialDigits) {
            national = String(digits.dropFirst(dialDigits.count))
        } else if digits.hasPrefix("0") && country.isoCode != "IT" && country.isoCode != "CI" {
            national = String(digits.drop(while: { $0 == "0" }))
        } else {
            national = digits
        }
        let combined = dialDigits + national
        guard (7...15).contains(combined.count), national.count >= 4 else { return nil }
        return "+\(combined)"
    }

    static func formatDisplay(e164: String, country: CountryInfo) -> String {
        let dialDigits = String(country.dialCode.dropFirst())
        let raw = e164.filter(\.isNumber)
        let local = raw.hasPrefix(dialDigits) ? String(raw.dropFirst(dialDigits.count)) : raw
        if local.count == 9 {
            return "\(country.dialCode) \(local.prefix(3)) \(local.dropFirst(3))"
        }
        return "\(country.dialCode) \(local)"
    }

    static func sha256Hex(_ input: String) -> String {
        let hash = SHA256.hash(data: Data(input.utf8))
        return hash.map { String(format: "%02x", $0) }.joined()
    }
}
