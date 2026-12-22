import SwiftUI

struct TelefamLogoBadge: View {
    var size: CGFloat = 86

    var body: some View {
        Image("TelefamLogo3D")
            .resizable()
            .scaledToFill()
            .frame(width: size, height: size)
            .clipShape(RoundedRectangle(cornerRadius: size * 0.25, style: .continuous))
            .shadow(color: Color.telefamRed.opacity(0.45), radius: 14, y: 6)
            .accessibilityLabel("Telefam logo")
    }
}

struct TelefamWordmark: View {
    var size: CGFloat = 44

    var body: some View {
        HStack(spacing: 0) {
            Text("Tele")
                .foregroundColor(.primary)
            Text("fam")
                .foregroundColor(.telefamRed)
        }
        .font(.inter(size, weight: .heavy))
        .tracking(-0.9)
    }
}

struct TelefamTagline: View {
    var body: some View {
        HStack(spacing: 10) {
            Rectangle().fill(Color.telefamRed.opacity(0.85)).frame(width: 24, height: 1.5)
            Text("Connect • Learn • Grow")
                .font(.inter(14, weight: .semibold))
                .foregroundColor(.primary.opacity(0.82))
            Rectangle().fill(Color.telefamRed.opacity(0.85)).frame(width: 24, height: 1.5)
        }
    }
}

struct TelefamGlossyButton: View {
    let title: String
    var systemIcon: String? = nil
    var isLoading: Bool = false
    var isEnabled: Bool = true
    var height: CGFloat = 56
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            ZStack {
                RoundedRectangle(cornerRadius: height / 2, style: .continuous)
                    .fill(
                        LinearGradient(
                            colors: [.telefamRedBright, .telefamRed, .telefamRedDeep],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                    )
                    .opacity(isEnabled ? 1 : 0.55)
                    .shadow(color: Color.telefamRed.opacity(isEnabled ? 0.42 : 0), radius: 10, y: 4)

                if isLoading {
                    ProgressView().tint(.white)
                } else {
                    HStack(spacing: 8) {
                        Text(title)
                            .font(.inter(18, weight: .bold))
                            .foregroundColor(.white)
                        if let systemIcon {
                            Image(systemName: systemIcon)
                                .font(.system(size: 17, weight: .bold))
                                .foregroundColor(.white)
                        }
                    }
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: height)
        }
        .disabled(!isEnabled || isLoading)
    }
}

struct TelefamAuthBackdrop<Content: View>: View {
    @Environment(\.colorScheme) private var scheme
    let showFlyingPlane: Bool
    @ViewBuilder let content: () -> Content

    var body: some View {
        ZStack {
            GeometryReader { geo in
                let w = geo.size.width
                let h = geo.size.height
                ZStack {
                    LinearGradient(
                        colors: scheme == .dark
                            ? [Color(red: 0.04, green: 0.04, blue: 0.05), Color(red: 0.08, green: 0.025, blue: 0.04), Color(red: 0.04, green: 0.04, blue: 0.05)]
                            : [.white, Color.telefamLightBg, .white],
                        startPoint: .top,
                        endPoint: .bottom
                    )

                    // Top-left diagonal crimson ribbon
                    Path { p in
                        p.move(to: .zero)
                        p.addLine(to: CGPoint(x: w * 0.46, y: 0))
                        p.addCurve(
                            to: CGPoint(x: 0, y: h * 0.09),
                            control1: CGPoint(x: w * 0.28, y: h * 0.048),
                            control2: CGPoint(x: w * 0.14, y: h * 0.072)
                        )
                        p.closeSubpath()
                    }
                    .fill(LinearGradient(colors: [.telefamRedBright, .telefamRed, .telefamRedDeep], startPoint: .topLeading, endPoint: .bottomTrailing))

                    // Subtle bottom layered crimson waves
                    Path { p in
                        p.move(to: CGPoint(x: 0, y: h * 0.895))
                        p.addCurve(
                            to: CGPoint(x: w, y: h * 0.87),
                            control1: CGPoint(x: w * 0.28, y: h * 0.835),
                            control2: CGPoint(x: w * 0.56, y: h * 0.945)
                        )
                        p.addLine(to: CGPoint(x: w, y: h))
                        p.addLine(to: CGPoint(x: 0, y: h))
                        p.closeSubpath()
                    }
                    .fill(LinearGradient(colors: [.telefamRedBright, .telefamWaveTop, .telefamRed], startPoint: .leading, endPoint: .trailing))

                    Path { p in
                        p.move(to: CGPoint(x: 0, y: h * 0.93))
                        p.addCurve(
                            to: CGPoint(x: w, y: h * 0.90),
                            control1: CGPoint(x: w * 0.30, y: h * 0.875),
                            control2: CGPoint(x: w * 0.65, y: h * 0.97)
                        )
                        p.addLine(to: CGPoint(x: w, y: h))
                        p.addLine(to: CGPoint(x: 0, y: h))
                        p.closeSubpath()
                    }
                    .fill(LinearGradient(colors: [.telefamWaveMid, .telefamWaveDeep], startPoint: .leading, endPoint: .trailing))

                    if showFlyingPlane {
                        Image(systemName: "paperplane.fill")
                            .font(.system(size: 28))
                            .foregroundColor(.telefamRed)
                            .rotationEffect(.degrees(-14))
                            .position(x: w * 0.54, y: h * 0.81)
                    }
                }
            }
            .ignoresSafeArea()

            content()
        }
    }
}
