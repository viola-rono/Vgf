import SwiftUI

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

/// Reusable stationary chat doodle wallpaper layer ready for the future Chats screen.
/// Uses Xcode's luminosity-aware "ChatBackground" imageset to switch automatically
/// between the stored Light and Dark PNGs and adapts cleanly across phones, foldables,
/// tablets, and landscape layouts.
struct ChatBackgroundView: View {
    @Environment(\.colorScheme) private var scheme
    @Environment(\.colorSchemeContrast) private var contrast

    private var baseColor: Color {
        scheme == .dark ? .telefamDarkBg : .white
    }

    private var scrimOpacity: Double {
        ChatBackgroundLayout.scrimOpacity(
            isDark: scheme == .dark,
            increasedContrast: contrast == .increased
        )
    }

    var body: some View {
        GeometryReader { proxy in
            let size = proxy.size
            ZStack {
                baseColor

                if ChatBackgroundLayout.mode(for: size) == .cropToFill {
                    Image("ChatBackground")
                        .resizable()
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
    private func tiledWallpaper(in size: CGSize) -> some View {
        let tileWidth = max(1, min(size.width, ChatBackgroundLayout.referenceTileWidth))
        let tileHeight = max(1, tileWidth / ChatBackgroundLayout.sourceAspectRatio)
        let columns = max(1, Int(ceil(size.width / tileWidth)))
        let rows = max(1, Int(ceil(size.height / tileHeight)))

        VStack(spacing: 0) {
            ForEach(0..<rows, id: \.self) { row in
                HStack(spacing: 0) {
                    ForEach(0..<columns, id: \.self) { col in
                        Image("ChatBackground")
                            .resizable()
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
