import SwiftUI

enum TelefamChatTheme: String, CaseIterable, Identifiable {
    case classic
    case ember
    case rose
    case aurora

    var id: String { rawValue }

    var label: String {
        switch self {
        case .classic: return "Classic"
        case .ember: return "Ember"
        case .rose: return "Rose"
        case .aurora: return "Aurora"
        }
    }

    var imageName: String {
        switch self {
        case .classic: return "ChatBackground"
        case .ember: return "ChatBgEmber"
        case .rose: return "ChatBgRose"
        case .aurora: return "ChatBgAurora"
        }
    }

    func needsDarkHueInvert(isDark: Bool) -> Bool {
        self == .aurora && isDark
    }

    func palette(isDark: Bool) -> ChatThemePalette {
        switch self {
        case .classic:
            return ChatThemePalette(
                stops: [
                    RGBStop(1.00, 0.30, 0.55), // #FF4D8D
                    RGBStop(0.85, 0.21, 0.66), // #D936A8
                    RGBStop(0.48, 0.26, 0.96), // #7B42F6
                    RGBStop(0.18, 0.50, 0.98)  // #2D7FF9
                ],
                incomingSurface: isDark ? Color(red: 0.122, green: 0.122, blue: 0.149) : .white,
                incomingText: isDark ? Color(red: 0.961, green: 0.961, blue: 0.969) : Color(red: 0.078, green: 0.078, blue: 0.094),
                accent: Color(red: 0.482, green: 0.259, blue: 0.965)
            )
        case .ember:
            return ChatThemePalette(
                stops: isDark ? [
                    RGBStop(1.00, 0.584, 0.000), // #FF9500
                    RGBStop(1.00, 0.416, 0.000), // #FF6A00
                    RGBStop(0.941, 0.267, 0.000), // #F04400
                    RGBStop(0.788, 0.165, 0.000)  // #C92A00
                ] : [
                    RGBStop(1.00, 0.478, 0.000), // #FF7A00
                    RGBStop(1.00, 0.369, 0.000), // #FF5E00
                    RGBStop(0.961, 0.259, 0.000), // #F54200
                    RGBStop(0.851, 0.212, 0.000)  // #D93600
                ],
                incomingSurface: isDark ? Color(red: 0.118, green: 0.086, blue: 0.063) : Color(red: 1.000, green: 0.961, blue: 0.925),
                incomingText: isDark ? Color(red: 1.000, green: 0.957, blue: 0.922) : Color(red: 0.110, green: 0.082, blue: 0.063),
                accent: Color(red: 1.000, green: 0.416, blue: 0.000)
            )
        case .rose:
            return ChatThemePalette(
                stops: isDark ? [
                    RGBStop(1.000, 0.176, 0.573), // #FF2D92
                    RGBStop(0.902, 0.090, 0.478), // #E6177A
                    RGBStop(0.780, 0.082, 0.522), // #C71585
                    RGBStop(0.608, 0.078, 0.420)  // #9B146B
                ] : [
                    RGBStop(1.000, 0.231, 0.604), // #FF3B9A
                    RGBStop(0.941, 0.114, 0.494), // #F01D7E
                    RGBStop(0.863, 0.078, 0.427), // #DC146D
                    RGBStop(0.722, 0.063, 0.369)  // #B8105E
                ],
                incomingSurface: isDark ? Color(red: 0.122, green: 0.071, blue: 0.094) : Color(red: 1.000, green: 0.949, blue: 0.969),
                incomingText: isDark ? Color(red: 1.000, green: 0.941, blue: 0.965) : Color(red: 0.118, green: 0.067, blue: 0.090),
                accent: Color(red: 1.000, green: 0.176, blue: 0.573)
            )
        case .aurora:
            return ChatThemePalette(
                stops: isDark ? [
                    RGBStop(0.541, 0.169, 0.886), // #8A2BE2
                    RGBStop(0.424, 0.231, 0.961), // #6C3BF5
                    RGBStop(0.267, 0.333, 0.969), // #4455F7
                    RGBStop(0.118, 0.486, 1.000)  // #1E7CFF
                ] : [
                    RGBStop(0.576, 0.200, 0.918), // #9333EA
                    RGBStop(0.427, 0.157, 0.851), // #6D28D9
                    RGBStop(0.145, 0.388, 0.922), // #2563EB
                    RGBStop(0.008, 0.518, 0.780)  // #0284C7
                ],
                incomingSurface: isDark ? Color(red: 0.082, green: 0.086, blue: 0.149) : Color(red: 0.957, green: 0.961, blue: 1.000),
                incomingText: isDark ? Color(red: 0.949, green: 0.957, blue: 1.000) : Color(red: 0.075, green: 0.078, blue: 0.141),
                accent: Color(red: 0.424, green: 0.231, blue: 0.961)
            )
        }
    }

    static func from(raw: String?) -> TelefamChatTheme {
        guard let raw, let found = TelefamChatTheme(rawValue: raw.lowercased()) else {
            return .classic
        }
        return found
    }
}

struct RGBStop {
    let r: Double
    let g: Double
    let b: Double

    init(_ r: Double, _ g: Double, _ b: Double) {
        self.r = r
        self.g = g
        self.b = b
    }

    var color: Color { Color(red: r, green: g, blue: b) }
}

struct ChatThemePalette {
    let stops: [RGBStop]
    let incomingSurface: Color
    let incomingText: Color
    let accent: Color

    func scrollColor(_ fraction: CGFloat) -> Color {
        guard !stops.isEmpty else { return accent }
        if stops.count == 1 { return stops[0].color }
        let t = Double(max(0, min(1, fraction)))
        let segments = Double(stops.count - 1)
        let scaled = t * segments
        let idx = min(Int(scaled), stops.count - 2)
        let k = max(0, min(1, scaled - Double(idx)))
        let a = stops[idx]
        let b = stops[idx + 1]
        return Color(
            red: a.r + (b.r - a.r) * k,
            green: a.g + (b.g - a.g) * k,
            blue: a.b + (b.b - a.b) * k
        )
    }
}

enum ChatBackgroundMode: Equatable {
    case cropToFill
    case mirrorTile
}

enum ChatBackgroundLayout {
    static let portraitMaxAspectRatio: CGFloat = 0.62
    static let referenceTileWidth: CGFloat = 412
    static let sourceAspectRatio: CGFloat = 841.0 / 1870.0
    static let lightScrimOpacity: Double = 0.12
    static let darkScrimOpacity: Double = 0.16
    static let highContrastScrimBoost: Double = 0.10

    static func mode(for size: CGSize) -> ChatBackgroundMode {
        guard size.width > 0, size.height > 0 else { return .cropToFill }
        return (size.width / size.height) <= portraitMaxAspectRatio ? .cropToFill : .mirrorTile
    }

    static func scrimOpacity(isDark: Bool, increasedContrast: Bool) -> Double {
        let base = isDark ? darkScrimOpacity : lightScrimOpacity
        return min(0.45, base + (increasedContrast ? highContrastScrimBoost : 0))
    }
}

/// Reusable stationary chat doodle wallpaper layer supporting Classic, Ember, Rose, and Aurora.
/// Switches automatically between Light and Dark artwork (with hue-preserving dark inversion
/// for Aurora) and adapts seamlessly across phones, foldables, iPads, and landscape layouts.
struct ChatBackgroundView: View {
    var theme: TelefamChatTheme = .classic
    @Environment(\.colorScheme) private var scheme
    @Environment(\.colorSchemeContrast) private var contrast

    private var isDark: Bool { scheme == .dark }

    private var baseColor: Color {
        isDark ? .telefamDarkBg : .white
    }

    private var scrimOpacity: Double {
        ChatBackgroundLayout.scrimOpacity(
            isDark: isDark,
            increasedContrast: contrast == .increased
        )
    }

    var body: some View {
        GeometryReader { proxy in
            let size = proxy.size
            ZStack {
                baseColor

                if ChatBackgroundLayout.mode(for: size) == .cropToFill {
                    themedImage()
                        .scaledToFill()
                        .frame(width: size.width, height: size.height)
                        .clipped()
                } else {
                    tiledWallpaper(in: size)
                }

                baseColor.opacity(scrimOpacity)
            }
            .frame(width: size.width, height: size.height)
            .clipped()
        }
        .ignoresSafeArea(.all)
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private func themedImage() -> some View {
        if theme.needsDarkHueInvert(isDark: isDark) {
            Image(theme.imageName)
                .resizable()
                .colorInvert()
                .hueRotation(.degrees(180))
                .brightness(-0.08)
        } else {
            Image(theme.imageName)
                .resizable()
        }
    }

    @ViewBuilder
    private func tiledWallpaper(in size: CGSize) -> some View {
        let tileWidth = max(1, min(size.width, ChatBackgroundLayout.referenceTileWidth))
        let tileHeight = max(1, tileWidth / ChatBackgroundLayout.sourceAspectRatio)
        let columns = max(1, Int(ceil(size.width / tileWidth)))
        let rows = max(1, Int(ceil(size.height / tileHeight)))

        VStack(spacing: 0) {
            ForEach(0..<rows, id: \.self) { row in
                HStack(spacing: 0) {
                    ForEach(0..<columns, id: \.self) { col in
                        themedImage()
                            .frame(width: tileWidth, height: tileHeight)
                            .scaleEffect(
                                x: col.isMultiple(of: 2) ? 1 : -1,
                                y: row.isMultiple(of: 2) ? 1 : -1
                            )
                    }
                }
            }
        }
        .frame(width: size.width, height: size.height, alignment: .topLeading)
        .clipped()
    }
}
