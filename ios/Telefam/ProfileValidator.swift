import Foundation

enum ProfileGender: String, CaseIterable, Identifiable {
    case male = "male"
    case female = "female"
    case nonBinary = "non_binary"
    case preferNotToSay = "prefer_not_to_say"

    var id: String { rawValue }

    var label: String {
        switch self {
        case .male: return "Male"
        case .female: return "Female"
        case .nonBinary: return "Non-binary"
        case .preferNotToSay: return "Prefer not to say"
        }
    }

    static func fromCode(_ code: String?) -> ProfileGender? {
        guard let normalized = code?.trimmingCharacters(in: .whitespacesAndNewlines).lowercased() else {
            return nil
        }
        return ProfileGender(rawValue: normalized)
    }
}

enum ProfileValidationError: Error, Equatable {
    case invalidName
    case invalidUsername(String)
    case underage
    case invalidDob
    case invalidGender
    case invalidBio

    var message: String {
        switch self {
        case .invalidName: return "Name must be 2 to 50 characters."
        case .invalidUsername(let reason): return reason
        case .underage: return "You must be at least 13 years old."
        case .invalidDob: return "Enter a valid date of birth."
        case .invalidGender: return "Select a gender."
        case .invalidBio: return "Bio must be 160 characters or fewer."
        }
    }
}

enum ProfileValidator {
    static let nameMinLength = 2
    static let nameMaxLength = 50
    static let usernameMinLength = 3
    static let usernameMaxLength = 24
    static let bioMaxLength = 160
    static let minAgeYears = 13
    static let maxAgeYears = 120

    private static let reservedUsernames: Set<String> = [
        "admin", "administrator", "root", "system", "support", "help", "security",
        "telefam", "forrum", "official", "staff", "moderator", "mod", "owner",
        "api", "auth", "login", "signup", "profile", "settings", "billing",
        "payments", "stars", "verified", "null", "undefined", "me", "home"
    ]

    private static let isoFormatter: DateFormatter = {
        let df = DateFormatter()
        df.locale = Locale(identifier: "en_US_POSIX")
        df.timeZone = TimeZone(secondsFromGMT: 0)
        df.dateFormat = "yyyy-MM-dd"
        return df
    }()

    private static let displayFormatter: DateFormatter = {
        let df = DateFormatter()
        df.locale = Locale.current
        df.timeZone = TimeZone(secondsFromGMT: 0)
        df.dateStyle = .medium
        df.timeStyle = .none
        return df
    }()

    static func stripControlAndBidi(_ raw: String) -> String {
        var result = ""
        result.reserveCapacity(raw.count)
        for scalar in raw.unicodeScalars {
            let v = scalar.value
            let isControl = (v < 0x20 && v != 0x0A) || (v >= 0x7F && v <= 0x9F)
            let isBidiOrZeroWidth = (v >= 0x200B && v <= 0x200F)
                || (v >= 0x202A && v <= 0x202E)
                || (v >= 0x2066 && v <= 0x2069)
            if !isControl && !isBidiOrZeroWidth {
                result.unicodeScalars.append(scalar)
            }
        }
        return result
    }

    static func sanitizeName(_ raw: String) -> String {
        let cleaned = stripControlAndBidi(raw)
            .replacingOccurrences(of: "<", with: "")
            .replacingOccurrences(of: ">", with: "")
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return String(cleaned.prefix(nameMaxLength))
    }

    static func sanitizeUsername(_ raw: String) -> String {
        var cleaned = stripControlAndBidi(raw)
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .lowercased()
        if cleaned.hasPrefix("@") {
            cleaned.removeFirst()
        }
        cleaned = cleaned.filter { ch in
            (ch >= "a" && ch <= "z") || (ch >= "0" && ch <= "9") || ch == "." || ch == "_"
        }
        return String(cleaned.prefix(usernameMaxLength))
    }

    static func sanitizeBio(_ raw: String) -> String {
        let normalized = raw
            .replacingOccurrences(of: "\r\n", with: "\n")
            .replacingOccurrences(of: "\r", with: "\n")
        let cleaned = stripControlAndBidi(normalized)
            .replacingOccurrences(of: "<", with: "")
            .replacingOccurrences(of: ">", with: "")
            .replacingOccurrences(of: "\\n{3,}", with: "\n\n", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return String(cleaned.prefix(bioMaxLength))
    }

    static func validateName(_ raw: String) -> Result<String, ProfileValidationError> {
        let cleaned = sanitizeName(raw)
        guard cleaned.count >= nameMinLength && cleaned.count <= nameMaxLength else {
            return .failure(.invalidName)
        }
        return .success(cleaned)
    }

    static func validateUsername(_ raw: String) -> Result<String, ProfileValidationError> {
        let cleaned = sanitizeUsername(raw)
        guard cleaned.count >= usernameMinLength && cleaned.count <= usernameMaxLength else {
            return .failure(.invalidUsername("Username must be 3 to 24 characters."))
        }
        let regex = try? NSRegularExpression(pattern: "^[a-z0-9._]{3,24}$")
        let range = NSRange(location: 0, length: cleaned.utf16.count)
        guard regex?.firstMatch(in: cleaned, range: range) != nil else {
            return .failure(.invalidUsername("Use lowercase letters, numbers, dots, or underscores."))
        }
        if cleaned.hasPrefix(".") || cleaned.hasPrefix("_") || cleaned.hasSuffix(".") || cleaned.hasSuffix("_") {
            return .failure(.invalidUsername("Username cannot start or end with a dot or underscore."))
        }
        if cleaned.contains("..") || cleaned.contains("__") || cleaned.contains("._") || cleaned.contains("_.") {
            return .failure(.invalidUsername("Username cannot contain consecutive dots or underscores."))
        }
        if reservedUsernames.contains(cleaned) {
            return .failure(.invalidUsername("This username is reserved."))
        }
        return .success(cleaned)
    }

    static func dateRangeForDob(today: Date = Date()) -> ClosedRange<Date> {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!
        let minDate = cal.date(byAdding: .year, value: -maxAgeYears, to: today) ?? Date(timeIntervalSince1970: 0)
        let maxDate = cal.date(byAdding: .year, value: -minAgeYears, to: today) ?? today
        return minDate...maxDate
    }

    static func validateDateOfBirth(_ isoDate: String, today: Date = Date()) -> Result<String, ProfileValidationError> {
        let trimmed = isoDate.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let parsed = isoFormatter.date(from: trimmed),
              isoFormatter.string(from: parsed) == trimmed else {
            return .failure(.invalidDob)
        }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!
        let todayStart = cal.startOfDay(for: today)
        if parsed > todayStart {
            return .failure(.invalidDob)
        }
        let age = cal.dateComponents([.year], from: parsed, to: todayStart).year ?? -1
        if age < minAgeYears { return .failure(.underage) }
        if age > maxAgeYears { return .failure(.invalidDob) }
        return .success(trimmed)
    }

    static func validateBio(_ raw: String) -> Result<String, ProfileValidationError> {
        let normalized = stripControlAndBidi(
            raw.replacingOccurrences(of: "\r\n", with: "\n").replacingOccurrences(of: "\r", with: "\n")
        )
        .replacingOccurrences(of: "<", with: "")
        .replacingOccurrences(of: ">", with: "")
        .replacingOccurrences(of: "\\n{3,}", with: "\n\n", options: .regularExpression)
        .trimmingCharacters(in: .whitespacesAndNewlines)
        guard normalized.count <= bioMaxLength else {
            return .failure(.invalidBio)
        }
        return .success(normalized)
    }

    static func isoString(from date: Date) -> String {
        isoFormatter.string(from: date)
    }

    static func date(from isoString: String) -> Date? {
        isoFormatter.date(from: isoString.trimmingCharacters(in: .whitespacesAndNewlines))
    }

    static func displayDate(from isoString: String) -> String {
        guard let d = date(from: isoString) else { return "" }
        return displayFormatter.string(from: d)
    }
}
