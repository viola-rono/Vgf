import SwiftUI

extension Color {
    static let telefamRed = Color(red: 0xE6/255, green: 0x00/255, blue: 0x23/255)
    static let telefamRedBright = Color(red: 0xFF/255, green: 0x17/255, blue: 0x3A/255)
    static let telefamRedDeep = Color(red: 0xA8/255, green: 0x00/255, blue: 0x1A/255)
    static let telefamWaveTop = Color(red: 0xF3/255, green: 0x0A/255, blue: 0x2B/255)
    static let telefamWaveMid = Color(red: 0xCC/255, green: 0x00/255, blue: 0x1E/255)
    static let telefamWaveDeep = Color(red: 0x8C/255, green: 0x00/255, blue: 0x15/255)
    static let telefamDarkBg = Color(red: 0x06/255, green: 0x06/255, blue: 0x08/255)
    static let telefamLightBg = Color(red: 0xFF/255, green: 0xF5/255, blue: 0xF6/255)
    static let telefamSuccess = Color(red: 0x16/255, green: 0xA3/255, blue: 0x4A/255)
}

enum TelefamThemeMode: String, CaseIterable, Identifiable {
    case system = "SYSTEM"
    case light = "LIGHT"
    case dark = "DARK"

    var id: String { rawValue }
    var label: String {
        switch self {
        case .system: return "System"
        case .light: return "Light"
        case .dark: return "Dark"
        }
    }
    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

extension Font {
    static func inter(_ size: CGFloat, weight: Font.Weight = .regular) -> Font {
        .custom("Inter", size: size).weight(weight)
    }
}
