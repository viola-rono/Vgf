import SwiftUI
import AuthenticationServices
import BackgroundTasks

private let telefamBgRefreshId = "com.telefam.forrum.app.refresh"

@main
struct TelefamApp: App {
    @UIApplicationDelegateAdaptor(TelefamAppDelegate.self) private var appDelegate
    @AppStorage("telefam_theme_mode") private var themeRaw: String = TelefamThemeMode.system.rawValue
    @AppStorage("telefam_onboarding_done") private var onboardingDone: Bool = false

    @StateObject private var authClient: TelefamAuthClient
    private let sessionStore: KeychainSessionStore

    @State private var screen: AppScreen = .welcome
    @State private var session: StoredSession?
    @State private var profileName: String = ""
    @State private var profileUsername: String = ""
    @State private var profileAvatar: UIImage?
    @State private var homeInitialTab: MainTab = .home
    @State private var returnToProfileTab: Bool = false

    init() {
        let store = KeychainSessionStore()
        self.sessionStore = store
        _authClient = StateObject(wrappedValue: TelefamAuthClient(sessionStore: store))
    }

    private var themeMode: TelefamThemeMode {
        TelefamThemeMode(rawValue: themeRaw) ?? .system
    }

    var body: some View {
        Group {
            switch screen {
            case .welcome:
                WelcomeView {
                    onboardingDone = true
                    withAnimation(.spring()) { screen = .phoneAuth }
                }
            case .phoneAuth:
                PhoneAuthView(authClient: authClient) { phoneE164, display, challengeId, resendSec in
                    withAnimation(.spring()) {
                        screen = .otpVerify(
                            challengeId: challengeId,
                            phoneE164: phoneE164,
                            display: display,
                            resendSeconds: resendSec
                        )
                    }
                } onAuthenticated: { newSession in
                    session = newSession
                    scheduleBackgroundTokenRefresh()
                    withAnimation(.spring()) {
                        screen = newSession.profileCompleted ? .home : .profileSetup
                    }
                }
            case .otpVerify(let challengeId, let phoneE164, let display, let resendSec):
                OtpVerifyView(
                    authClient: authClient,
                    initialChallengeId: challengeId,
                    phoneE164: phoneE164,
                    phoneDisplay: display,
                    initialCountdown: resendSec,
                    onVerified: { newSession in
                        session = newSession
                        scheduleBackgroundTokenRefresh()
                        withAnimation(.spring()) {
                            screen = newSession.profileCompleted ? .home : .profileSetup
                        }
                    },
                    onChangePhone: {
                        withAnimation(.spring()) { screen = .phoneAuth }
                    }
                )
            case .profileSetup:
                ProfileSetupView(
                    authClient: authClient,
                    onBack: {
                        homeInitialTab = returnToProfileTab ? .profile : .home
                        returnToProfileTab = false
                        withAnimation(.spring()) { screen = .home }
                    },
                    onSaved: { updated, avatar in
                        profileName = updated.displayName
                        profileUsername = updated.username
                        if let avatar { profileAvatar = avatar }
                        homeInitialTab = returnToProfileTab ? .profile : .home
                        returnToProfileTab = false
                        scheduleBackgroundTokenRefresh()
                        withAnimation(.spring()) { screen = .home }
                    }
                )
            case .home:
                MainHomeView(
                    authClient: authClient,
                    ownerUserId: session?.userId ?? "",
                    profileAvatar: profileAvatar,
                    isOnline: authClient.isOnline,
                    initialTab: homeInitialTab,
                    onEditProfile: {
                        returnToProfileTab = true
                        withAnimation(.spring()) { screen = .profileSetup }
                    },
                    onAvatarUpdated: { updatedImage in
                        profileAvatar = updatedImage
                    },
                    onSignOut: {
                        Task {
                            await TelefamPushManager.shared.revokeAndClearForLogout()
                            await authClient.logout()
                            session = nil
                            profileName = ""
                            profileUsername = ""
                            profileAvatar = nil
                            homeInitialTab = .home
                            returnToProfileTab = false
                            withAnimation(.spring()) { screen = .phoneAuth }
                        }
                    }
                )
                .id(homeInitialTab)
            }
        }
        .preferredColorScheme(themeMode.colorScheme)
        .backgroundTask(.appRefresh(telefamBgRefreshId)) {
            scheduleBackgroundTokenRefresh()
            if let active = await authClient.refreshIfNeeded(minRemainingSeconds: 300) {
                await authClient.flushPendingContactsIfNeeded(ownerUserId: active.userId)
                await authClient.flushPendingProfileIfNeeded(ownerUserId: active.userId)
            }
        }
        .task {
            if let existing = await authClient.refreshIfNeeded() {
                session = existing
                scheduleBackgroundTokenRefresh()
                screen = existing.profileCompleted ? .home : .profileSetup
            } else {
                screen = onboardingDone ? .phoneAuth : .welcome
            }
        }
    }

    private func scheduleBackgroundTokenRefresh() {
        let req = BGAppRefreshTaskRequest(identifier: telefamBgRefreshId)
        req.earliestBeginDate = Date(timeIntervalSinceNow: 15 * 60)
        try? BGTaskScheduler.shared.submit(req)
    }
}

enum AppScreen {
    case welcome
    case phoneAuth
    case otpVerify(challengeId: String, phoneE164: String, display: String, resendSeconds: Int)
    case profileSetup
    case home
}

struct WelcomeView: View {
    @Environment(\.colorScheme) private var scheme
    @State private var page: Int = 0
    let onFinished: () -> Void

    var body: some View {
        ZStack {
            (scheme == .dark ? Color.telefamDarkBg : Color.telefamLightBg).ignoresSafeArea()

            VStack(spacing: 0) {
                HStack {
                    Spacer()
                    Button("Skip", action: onFinished)
                        .font(.inter(17, weight: .medium))
                        .foregroundColor(.primary.opacity(0.92))
                        .frame(minWidth: 48, minHeight: 48)
                }
                .padding(.horizontal, 16)

                TabView(selection: $page) {
                    VStack(spacing: 12) {
                        Image("WelcomeHero1")
                            .resizable()
                            .scaledToFit()
                            .frame(maxHeight: 390)
                            .background(Color.telefamDarkBg)
                            .clipShape(RoundedRectangle(cornerRadius: scheme == .dark ? 0 : 32, style: .continuous))
                        Text("Welcome to")
                            .font(.inter(30, weight: .bold))
                        TelefamWordmark(size: 52)
                        Text("Watch, share and connect\nwith amazing people.")
                            .font(.inter(18))
                            .foregroundColor(.primary.opacity(0.82))
                            .multilineTextAlignment(.center)
                    }
                    .padding(.horizontal, 24)
                    .tag(0)

                    VStack(spacing: 12) {
                        Image("WelcomeHero2")
                            .resizable()
                            .scaledToFit()
                            .frame(maxHeight: 400)
                            .background(Color.telefamDarkBg)
                            .clipShape(RoundedRectangle(cornerRadius: scheme == .dark ? 0 : 32, style: .continuous))
                        Text("Short Videos,")
                            .font(.inter(36, weight: .heavy))
                        Text("Big Moments")
                            .font(.inter(36, weight: .heavy))
                            .foregroundColor(.telefamRed)
                        Text("Discover trending content,\ncreate your own and grow.")
                            .font(.inter(18))
                            .foregroundColor(.primary.opacity(0.82))
                            .multilineTextAlignment(.center)
                    }
                    .padding(.horizontal, 24)
                    .tag(1)
                }
                .tabViewStyle(.page(indexDisplayMode: .never))

                HStack(spacing: 10) {
                    ForEach(0..<2, id: \.self) { idx in
                        Capsule()
                            .fill(idx == page ? Color.telefamRed : Color.clear)
                            .frame(width: idx == page ? 24 : 9, height: 9)
                            .overlay(
                                Capsule().stroke(idx == page ? Color.telefamRed : Color.primary.opacity(0.45), lineWidth: 1.5)
                            )
                    }
                }
                .padding(.vertical, 20)

                TelefamGlossyButton(
                    title: page == 1 ? "Get Started" : "Next",
                    systemIcon: "chevron.right",
                    height: 58
                ) {
                    if page == 1 {
                        onFinished()
                    } else {
                        withAnimation(.spring()) { page = 1 }
                    }
                }
                .padding(.horizontal, 24)
                .padding(.bottom, 24)
            }
        }
    }
}

struct PhoneAuthView: View {
    @Environment(\.colorScheme) private var scheme
    @ObservedObject var authClient: TelefamAuthClient

    @State private var selectedCountry: CountryInfo = CountryCatalog.defaultCountry()
    @State private var suggestedCountries: [CountryInfo] = CountryCatalog.detectDeviceCountries()
    @State private var showCountrySheet: Bool = false
    @State private var countryQuery: String = ""
    @State private var phoneInput: String = ""
    @State private var isSending: Bool = false
    @State private var isAppleLoading: Bool = false
    @State private var error: AuthErrorKind?
    @State private var currentAppleNonce: String = ""

    let onOtpSent: (String, String, String, Int) -> Void
    let onAuthenticated: (StoredSession) -> Void

    var body: some View {
        TelefamAuthBackdrop(showFlyingPlane: true) {
            ScrollView {
                VStack(spacing: 0) {
                    Spacer().frame(height: 20)
                    TelefamLogoBadge(size: 86)
                    Spacer().frame(height: 10)
                    TelefamWordmark(size: 44)
                    Spacer().frame(height: 4)
                    TelefamTagline()
                    Spacer().frame(height: 18)

                    Text("Join our developer community\nand be part of something bigger!")
                        .font(.inter(18, weight: .bold))
                        .multilineTextAlignment(.center)

                    Spacer().frame(height: 10)
                    RoundedRectangle(cornerRadius: 2).fill(Color.telefamRed).frame(width: 44, height: 3.5)
                    Spacer().frame(height: 18)

                    VStack(spacing: 16) {
                        HStack(spacing: 12) {
                            ZStack {
                                Circle()
                                    .fill(LinearGradient(colors: [.telefamRedBright, .telefamRed, .telefamRedDeep], startPoint: .top, endPoint: .bottom))
                                    .frame(width: 50, height: 50)
                                Image(systemName: "phone.fill")
                                    .foregroundColor(.white)
                                    .font(.system(size: 22))
                            }
                            VStack(alignment: .leading, spacing: 2) {
                                Text("Enter Your Phone Number")
                                    .font(.inter(18, weight: .bold))
                                Text("We'll send a verification code to your number")
                                    .font(.inter(13))
                                    .foregroundColor(.secondary)
                            }
                            Spacer()
                        }

                        HStack(spacing: 10) {
                            Button { showCountrySheet = true } label: {
                                HStack(spacing: 6) {
                                    Text(selectedCountry.flagEmoji).font(.system(size: 20))
                                    Text(selectedCountry.dialCode).font(.inter(15, weight: .bold)).foregroundColor(.primary)
                                    Image(systemName: "chevron.down").font(.system(size: 12, weight: .semibold)).foregroundColor(.secondary)
                                }
                                .padding(.horizontal, 12)
                                .frame(height: 52)
                                .background(scheme == .dark ? Color.white.opacity(0.08) : Color(white: 0.96))
                                .clipShape(Capsule())
                                .overlay(Capsule().stroke(Color.secondary.opacity(0.35), lineWidth: 1))
                            }

                            HStack(spacing: 8) {
                                Image(systemName: "person.fill").foregroundColor(.secondary)
                                TextField("Phone number", text: $phoneInput)
                                    .keyboardType(.phonePad)
                                    .font(.inter(15, weight: .medium))
                                    .onChange(of: phoneInput) { val in
                                        phoneInput = String(val.filter { $0.isNumber || $0 == " " }.prefix(18))
                                        error = nil
                                    }
                            }
                            .padding(.horizontal, 14)
                            .frame(height: 52)
                            .background(scheme == .dark ? Color.white.opacity(0.08) : Color(white: 0.97))
                            .clipShape(Capsule())
                            .overlay(Capsule().stroke(error != nil ? Color.red : Color.secondary.opacity(0.35), lineWidth: 1))
                        }

                        if let error {
                            Text(error.message)
                                .font(.inter(12, weight: .medium))
                                .foregroundColor(.red)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }

                        TelefamGlossyButton(
                            title: "Send OTP",
                            systemIcon: "paperplane.fill",
                            isLoading: isSending,
                            isEnabled: !isSending && !isAppleLoading,
                            height: 54
                        ) {
                            sendOtp()
                        }

                        HStack {
                            Rectangle().fill(Color.secondary.opacity(0.3)).frame(height: 1)
                            Text("OR").font(.inter(13, weight: .semibold)).foregroundColor(.secondary).padding(.horizontal, 10)
                            Rectangle().fill(Color.secondary.opacity(0.3)).frame(height: 1)
                        }

                        // Official Sign in with Apple button matching Android's outlined red button geometry
                        SignInWithAppleButton(.continue) { request in
                            let rawNonce = UUID().uuidString + UUID().uuidString
                            currentAppleNonce = rawNonce
                            request.requestedScopes = [.email]
                            request.nonce = CountryCatalog.sha256Hex(rawNonce)
                        } onCompletion: { result in
                            handleAppleResult(result)
                        }
                        .signInWithAppleButtonStyle(scheme == .dark ? .white : .black)
                        .frame(height: 52)
                        .clipShape(Capsule())
                        .overlay(Capsule().stroke(Color.telefamRed, lineWidth: 1.3))
                        .disabled(isSending || isAppleLoading)
                    }
                    .padding(20)
                    .background(scheme == .dark ? Color(red: 0.09, green: 0.09, blue: 0.11).opacity(0.96) : Color.white.opacity(0.96))
                    .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
                    .shadow(color: Color.black.opacity(scheme == .dark ? 0.45 : 0.08), radius: 18, y: 8)
                    .padding(.horizontal, 20)

                    Spacer().frame(height: 132)
                }
                .frame(maxWidth: 460)
            }
        }
        .sheet(isPresented: $showCountrySheet) {
            NavigationStack {
                List {
                    if countryQuery.isEmpty && !suggestedCountries.isEmpty {
                        Section("Suggested for your device") {
                            ForEach(suggestedCountries) { country in
                                countryRow(country)
                            }
                        }
                    }
                    Section("All countries") {
                        ForEach(CountryCatalog.search(countryQuery, suggested: suggestedCountries)) { country in
                            countryRow(country)
                        }
                    }
                }
                .searchable(text: $countryQuery, prompt: "Search country or code")
                .navigationTitle("Select country")
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("Close") { showCountrySheet = false }
                    }
                }
            }
        }
    }

    private func countryRow(_ country: CountryInfo) -> some View {
        Button {
            selectedCountry = country
            showCountrySheet = false
            countryQuery = ""
        } label: {
            HStack {
                Text(country.flagEmoji).font(.system(size: 22))
                Text(country.name).foregroundColor(.primary)
                Spacer()
                Text(country.dialCode).foregroundColor(.telefamRed).fontWeight(.semibold)
            }
        }
    }

    private func sendOtp() {
        guard let e164 = CountryCatalog.normalizeToE164(country: selectedCountry, rawInput: phoneInput) else {
            error = .invalidPhone
            return
        }
        isSending = true
        error = nil
        Task {
            let res = await authClient.sendOtp(phoneE164: e164, countryIso: selectedCountry.isoCode)
            isSending = false
            switch res {
            case .success(let data):
                let display = CountryCatalog.formatDisplay(e164: e164, country: selectedCountry)
                onOtpSent(e164, display, data.challengeId, data.resendAfterSeconds)
            case .failure(let kind):
                error = kind
            }
        }
    }

    private func handleAppleResult(_ result: Result<ASAuthorization, Error>) {
        switch result {
        case .success(let auth):
            guard let credential = auth.credential as? ASAuthorizationAppleIDCredential,
                  let tokenData = credential.identityToken,
                  let identityToken = String(data: tokenData, encoding: .utf8) else {
                error = .appleUnavailable
                return
            }
            let nonceHash = CountryCatalog.sha256Hex(currentAppleNonce)
            isAppleLoading = true
            Task {
                let res = await authClient.authenticateWithApple(identityToken: identityToken, nonceHash: nonceHash)
                isAppleLoading = false
                switch res {
                case .success(let newSession):
                    onAuthenticated(newSession)
                case .failure(let kind):
                    error = kind
                }
            }
        case .failure:
            // Ignore explicit cancellation quietly; keep errors masked.
            error = nil
        }
    }
}

struct OtpVerifyView: View {
    @Environment(\.colorScheme) private var scheme
    @ObservedObject var authClient: TelefamAuthClient

    @State private var challengeId: String
    let phoneE164: String
    let phoneDisplay: String

    @State private var otpCode: String = ""
    @State private var countdown: Int
    @State private var isVerifying: Bool = false
    @State private var isResending: Bool = false
    @State private var error: AuthErrorKind?
    @FocusState private var otpFocused: Bool

    let onVerified: (StoredSession) -> Void
    let onChangePhone: () -> Void

    init(
        authClient: TelefamAuthClient,
        initialChallengeId: String,
        phoneE164: String,
        phoneDisplay: String,
        initialCountdown: Int,
        onVerified: @escaping (StoredSession) -> Void,
        onChangePhone: @escaping () -> Void
    ) {
        self.authClient = authClient
        _challengeId = State(initialValue: initialChallengeId)
        self.phoneE164 = phoneE164
        self.phoneDisplay = phoneDisplay
        _countdown = State(initialValue: initialCountdown)
        self.onVerified = onVerified
        self.onChangePhone = onChangePhone
    }

    var body: some View {
        TelefamAuthBackdrop(showFlyingPlane: false) {
            ScrollView {
                VStack(spacing: 0) {
                    Spacer().frame(height: 22)
                    TelefamLogoBadge(size: 86)
                    Spacer().frame(height: 10)
                    TelefamWordmark(size: 44)
                    Spacer().frame(height: 4)
                    TelefamTagline()
                    Spacer().frame(height: 28)

                    Text("We've sent a verification code to")
                        .font(.inter(18, weight: .bold))
                    Spacer().frame(height: 4)
                    Text(phoneDisplay)
                        .font(.inter(24, weight: .heavy))
                        .foregroundColor(.telefamRed)

                    Spacer().frame(height: 24)

                    ZStack {
                        HStack(spacing: 8) {
                            ForEach(0..<6, id: \.self) { index in
                                let char: String? = index < otpCode.count
                                    ? String(otpCode[otpCode.index(otpCode.startIndex, offsetBy: index)])
                                    : nil
                                let focused = index == min(otpCode.count, 5)
                                RoundedRectangle(cornerRadius: 14, style: .continuous)
                                    .fill(scheme == .dark ? Color(red: 0.11, green: 0.11, blue: 0.14) : Color.white)
                                    .frame(height: 58)
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                                            .stroke(error != nil ? Color.red : (focused ? Color.telefamRed : Color.secondary.opacity(0.4)), lineWidth: focused ? 1.8 : 1.2)
                                    )
                                    .overlay(
                                        Group {
                                            if let char {
                                                Text(char).font(.inter(24, weight: .bold))
                                            } else {
                                                Circle().fill(Color.primary.opacity(0.85)).frame(width: 9, height: 9)
                                            }
                                        }
                                    )
                            }
                        }
                        TextField("", text: $otpCode)
                            .keyboardType(.numberPad)
                            .textContentType(.oneTimeCode)
                            .focused($otpFocused)
                            .opacity(0.01)
                            .onChange(of: otpCode) { val in
                                otpCode = String(val.filter(\.isNumber).prefix(6))
                                error = nil
                            }
                    }
                    .onTapGesture { otpFocused = true }

                    if let error {
                        Spacer().frame(height: 12)
                        Text(error.message).font(.inter(12, weight: .medium)).foregroundColor(.red)
                    }

                    Spacer().frame(height: 26)

                    TelefamGlossyButton(
                        title: "Verify OTP",
                        systemIcon: "checkmark",
                        isLoading: isVerifying,
                        isEnabled: !isVerifying && !isResending,
                        height: 56
                    ) {
                        verify()
                    }

                    Spacer().frame(height: 22)

                    if countdown > 0 {
                        HStack(spacing: 4) {
                            Text("Resend code in").font(.inter(17, weight: .semibold))
                            Text(String(format: "%02d:%02d", countdown / 60, countdown % 60))
                                .font(.inter(17, weight: .heavy))
                                .monospacedDigit()
                                .foregroundColor(.telefamRed)
                        }
                    } else {
                        Button("Resend code") { resend() }
                            .font(.inter(17, weight: .bold))
                            .foregroundColor(.telefamRed)
                            .frame(minHeight: 48)
                    }

                    Spacer().frame(height: 12)
                    HStack {
                        Rectangle().fill(Color.secondary.opacity(0.3)).frame(height: 1)
                        Text("OR").font(.inter(13, weight: .semibold)).foregroundColor(.secondary).padding(.horizontal, 10)
                        Rectangle().fill(Color.secondary.opacity(0.3)).frame(height: 1)
                    }

                    Button(action: onChangePhone) {
                        HStack(spacing: 10) {
                            Image(systemName: "arrow.triangle.2.circlepath").foregroundColor(.telefamRed)
                            Text("Change phone number").font(.inter(17, weight: .bold)).foregroundColor(.telefamRed)
                        }
                        .frame(minHeight: 48)
                    }

                    Spacer().frame(height: 22)

                    HStack(spacing: 12) {
                        Image(systemName: "checkmark.shield.fill")
                            .font(.system(size: 32))
                            .foregroundColor(.telefamRed)
                        Text("Your information is secure\nand never shared.")
                            .font(.inter(14, weight: .medium))
                            .foregroundColor(.primary.opacity(0.85))
                    }

                    Spacer().frame(height: 132)
                }
                .padding(.horizontal, 24)
                .frame(maxWidth: 460)
            }
        }
        .task {
            otpFocused = true
            while countdown > 0 {
                try? await Task.sleep(nanoseconds: 1_000_000_000)
                if countdown > 0 { countdown -= 1 }
            }
        }
    }

    private func verify() {
        guard otpCode.count == 6 else { error = .invalidOtp; return }
        isVerifying = true
        error = nil
        Task {
            let res = await authClient.verifyOtp(challengeId: challengeId, phoneE164: phoneE164, code: otpCode)
            isVerifying = false
            switch res {
            case .success(let session): onVerified(session)
            case .failure(let kind): error = kind
            }
        }
    }

    private func resend() {
        isResending = true
        Task {
            let res = await authClient.sendOtp(phoneE164: phoneE164, countryIso: Locale.current.region?.identifier ?? "KE")
            isResending = false
            switch res {
            case .success(let data):
                challengeId = data.challengeId
                countdown = max(15, data.resendAfterSeconds)
            case .failure(let kind):
                error = kind
            }
        }
    }
}

struct HomeView: View {
    let session: StoredSession?
    let profileName: String
    let profileUsername: String
    let profileAvatar: UIImage?
    let isOnline: Bool
    @Binding var themeMode: TelefamThemeMode
    let onEditProfile: () -> Void
    let onRetrySync: () -> Void
    let onSignOut: () -> Void

    var body: some View {
        VStack(spacing: 20) {
            HStack {
                TelefamLogoBadge(size: 40)
                TelefamWordmark(size: 24)
                Spacer()
                Label("Verified", systemImage: "checkmark.shield")
                    .font(.inter(13, weight: .semibold))
                    .foregroundColor(.telefamSuccess)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(Color.telefamSuccess.opacity(0.12))
                    .clipShape(Capsule())
            }

            if !isOnline {
                Label("Offline mode — staying signed in until connection returns.", systemImage: "wifi.slash")
                    .font(.inter(12))
                    .foregroundColor(.primary)
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(Color.secondary.opacity(0.14))
                    .clipShape(RoundedRectangle(cornerRadius: 14))
            }

            Button(action: onEditProfile) {
                HStack(spacing: 14) {
                    if let profileAvatar {
                        Image(uiImage: profileAvatar)
                            .resizable()
                            .scaledToFill()
                            .frame(width: 52, height: 52)
                            .clipShape(Circle())
                    } else {
                        ZStack {
                            Circle().fill(Color.secondary.opacity(0.16))
                            Image(systemName: "person.fill").foregroundColor(.secondary)
                        }
                        .frame(width: 52, height: 52)
                    }
                    VStack(alignment: .leading, spacing: 4) {
                        Text(profileName.isEmpty ? (session?.maskedIdentifier ?? "") : profileName)
                            .font(.inter(18, weight: .bold))
                            .foregroundColor(.primary)
                        Text(profileUsername.isEmpty ? (session?.authProvider ?? "").uppercased() : "@\(profileUsername)")
                            .font(.inter(13, weight: .medium))
                            .foregroundColor(.secondary)
                    }
                    Spacer()
                    Image(systemName: "chevron.right")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundColor(.secondary)
                }
                .padding(18)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(Color.secondary.opacity(0.08))
                .clipShape(RoundedRectangle(cornerRadius: 22))
            }
            .buttonStyle(.plain)

            VStack(alignment: .leading, spacing: 12) {
                Text("Theme").font(.inter(14, weight: .semibold))
                Picker("Theme", selection: $themeMode) {
                    ForEach(TelefamThemeMode.allCases) { mode in
                        Text(mode.label).tag(mode)
                    }
                }
                .pickerStyle(.segmented)
            }
            .padding(16)
            .background(Color.secondary.opacity(0.08))
            .clipShape(RoundedRectangle(cornerRadius: 20))

            Spacer()

            if !isOnline {
                Button("Retry", action: onRetrySync)
                    .frame(maxWidth: .infinity, minHeight: 50)
                    .overlay(Capsule().stroke(Color.secondary.opacity(0.4), lineWidth: 1))
            }

            Button(action: onSignOut) {
                Label("Sign Out", systemImage: "rectangle.portrait.and.arrow.right")
                    .font(.inter(15, weight: .bold))
                    .foregroundColor(.telefamRed)
                    .frame(maxWidth: .infinity, minHeight: 52)
                    .overlay(Capsule().stroke(Color.telefamRed, lineWidth: 1.2))
            }
        }
        .padding(24)
    }
}
