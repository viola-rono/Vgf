package com.telefam.forrum.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.telefam.forrum.data.auth.AuthErrorKind
import com.telefam.forrum.data.auth.AuthRepository
import com.telefam.forrum.data.auth.AuthResult
import com.telefam.forrum.data.auth.GoogleSignInHelper
import com.telefam.forrum.data.auth.GoogleSignInResult
import com.telefam.forrum.data.contacts.ContactUser
import com.telefam.forrum.data.contacts.ContactsFetchResult
import com.telefam.forrum.data.contacts.ContactsLocalStore
import com.telefam.forrum.data.contacts.ContactsRepository
import com.telefam.forrum.data.contacts.ContactsSort
import com.telefam.forrum.data.contacts.ContactsSyncWorker
import com.telefam.forrum.data.contacts.ContactsTab
import com.telefam.forrum.data.contacts.FollowToggleResult
import com.telefam.forrum.data.country.CountryCatalog
import com.telefam.forrum.data.country.CountryInfo
import com.telefam.forrum.data.network.NetworkMonitor
import com.telefam.forrum.data.network.TelefamApiClient
import com.telefam.forrum.data.preferences.AppPreferences
import com.telefam.forrum.data.security.SecureSessionStore
import com.telefam.forrum.data.security.StoredSession
import android.graphics.Bitmap
import android.net.Uri
import com.telefam.forrum.data.profile.CachedBackgroundPhoto
import com.telefam.forrum.data.profile.GenderOption
import com.telefam.forrum.data.profile.ImageProcessResult
import com.telefam.forrum.data.profile.OwnerContentTab
import com.telefam.forrum.data.profile.OwnerProfileLocalStore
import com.telefam.forrum.data.profile.OwnerProfileSyncWorker
import com.telefam.forrum.data.profile.PendingProfileMutation
import com.telefam.forrum.data.profile.PhotoErrorReason
import com.telefam.forrum.data.profile.ProfileImageProcessor
import com.telefam.forrum.data.profile.ProfileRepository
import com.telefam.forrum.data.profile.ProfileSaveResult
import com.telefam.forrum.data.profile.ProfileSecurityUtil
import com.telefam.forrum.data.profile.ProfileValidationError
import com.telefam.forrum.data.profile.ProfileValidator
import com.telefam.forrum.data.profile.toCachedBackgroundPhoto
import com.telefam.forrum.data.profile.toCachedOwnerProfile
import com.telefam.forrum.data.network.UpdateProfileRequest
import com.telefam.forrum.data.sync.SessionSyncWorker
import com.telefam.forrum.ui.theme.ThemeMode
import android.graphics.BitmapFactory
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface TelefamDestination {
    data object Welcome : TelefamDestination
    data object PhoneAuth : TelefamDestination
    data object OtpVerify : TelefamDestination
    data object ProfileSetup : TelefamDestination
    data object Home : TelefamDestination
}

enum class MainTab {
    HOME, REELS, POST, CHATS, PROFILE
}

enum class HeaderDestination {
    SEARCH, NOTIFICATIONS, CONTACTS
}

enum class UsernameAvailability {
    IDLE, CHECKING, AVAILABLE, TAKEN
}

data class TelefamUiState(
    val initialized: Boolean = false,
    val destination: TelefamDestination = TelefamDestination.Welcome,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val isOnline: Boolean = true,
    val session: StoredSession? = null,
    // Phone auth state
    val selectedCountry: CountryInfo = CountryCatalog.allCountries.first { it.isoCode == "KE" },
    val suggestedCountries: List<CountryInfo> = emptyList(),
    val countryPickerOpen: Boolean = false,
    val countrySearchQuery: String = "",
    val phoneNumberInput: String = "",
    val isSendingOtp: Boolean = false,
    val isGoogleLoading: Boolean = false,
    val phoneError: AuthErrorKind? = null,
    // OTP verify state
    val pendingChallengeId: String = "",
    val pendingPhoneE164: String = "",
    val pendingPhoneDisplay: String = "",
    val otpDigits: String = "",
    val isVerifyingOtp: Boolean = false,
    val otpError: AuthErrorKind? = null,
    val resendSecondsRemaining: Int = 30,
    val rateLimitRetrySeconds: Int? = null,
    // Profile setup state
    val profileName: String = "",
    val profileUsername: String = "",
    val profileDobIso: String = "",
    val profileGender: GenderOption? = null,
    val profileBio: String = "",
    val profileAvatarBitmap: Bitmap? = null,
    val pendingCropBitmap: Bitmap? = null,
    val pendingAvatarBytes: ByteArray? = null,
    val isProcessingPhoto: Boolean = false,
    val photoError: PhotoErrorReason? = null,
    val usernameAvailability: UsernameAvailability = UsernameAvailability.IDLE,
    val profileFieldErrors: Map<String, ProfileValidationError> = emptyMap(),
    val profileApiError: AuthErrorKind? = null,
    val isSavingProfile: Boolean = false,
    // Home shell navigation state
    val selectedTab: MainTab = MainTab.HOME,
    val headerDestination: HeaderDestination? = null,
    // Contacts screen state
    val contactsTab: ContactsTab = ContactsTab.ALL,
    val contactsSort: ContactsSort = ContactsSort.DEFAULT,
    val contactsSearchQuery: String = "",
    val contactsList: List<ContactUser> = emptyList(),
    val isContactsLoading: Boolean = false,
    val isContactsRefreshing: Boolean = false,
    val isContactsLoadingMore: Boolean = false,
    val contactsHasMore: Boolean = false,
    val contactsNextOffset: Int? = null,
    val contactsError: AuthErrorKind? = null,
    val followPendingUserIds: Set<String> = emptySet(),
    // Owner Profile state
    val ownerDisplayName: String = "",
    val ownerUsername: String = "",
    val ownerBio: String = "",
    val ownerAvatarUrl: String? = null,
    val ownerIsVerified: Boolean = false,
    val ownerFollowersCount: Long = 0L,
    val ownerFollowingCount: Long = 0L,
    val ownerBackgroundPhotos: List<CachedBackgroundPhoto> = emptyList(),
    val ownerBackgroundBitmaps: List<Bitmap> = emptyList(),
    val ownerContentTab: OwnerContentTab = OwnerContentTab.POSTS,
    val isOwnerProfileRefreshing: Boolean = false,
    val isOwnerBgBusy: Boolean = false,
    val ownerProfileError: AuthErrorKind? = null,
    val pendingBgCropBitmap: Bitmap? = null,
    val isEditingExistingProfile: Boolean = false,
    val isSigningOut: Boolean = false
) {
    val isAuthBusy: Boolean
        get() = isSendingOtp || isGoogleLoading || isVerifyingOtp
}

class TelefamViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = AppPreferences(application)
    private val sessionStore = SecureSessionStore.getInstance(application)
    private val networkMonitor = NetworkMonitor(application)
    private val apiClient = TelefamApiClient(sessionStore)
    private val repository = AuthRepository(
        api = apiClient.authApi,
        sessionStore = sessionStore,
        networkMonitor = networkMonitor,
        singleFlightRefresh = { apiClient.refreshSessionIfNeededBlocking(minRemainingSeconds = 120L) }
    )
    private val profileRepository = ProfileRepository(apiClient.authApi, networkMonitor)
    private val ownerProfileLocalStore = OwnerProfileLocalStore(application)
    private val contactsLocalStore = ContactsLocalStore(application)
    private val contactsRepository = ContactsRepository(
        context = application,
        api = apiClient.authApi,
        localStore = contactsLocalStore,
        networkMonitor = networkMonitor
    )
    private val googleSignInHelper = GoogleSignInHelper()
    private val imageDownloadClient = okhttp3.OkHttpClient.Builder()
        .followRedirects(false)
        .connectTimeout(8, java.util.concurrent.TimeUnit.SECONDS)
        .readTimeout(12, java.util.concurrent.TimeUnit.SECONDS)
        .build()

    private val _uiState = MutableStateFlow(
        TelefamUiState(
            selectedCountry = CountryCatalog.defaultCountry(application),
            suggestedCountries = CountryCatalog.detectDeviceCountries(application),
            isOnline = networkMonitor.checkCurrentlyOnline(),
            session = sessionStore.currentSession()
        )
    )
    val uiState: StateFlow<TelefamUiState> = _uiState.asStateFlow()

    private var countdownJob: Job? = null
    private var usernameCheckJob: Job? = null
    private var contactsSearchJob: Job? = null
    private var contactsFetchJob: Job? = null

    init {
        networkMonitor.start()
        observePreferencesAndSession()
        observeConnectivity()
        bootstrapApp()
    }

    private fun observePreferencesAndSession() {
        viewModelScope.launch {
            preferences.themeMode.collect { mode ->
                _uiState.update { it.copy(themeMode = mode) }
            }
        }
        viewModelScope.launch {
            sessionStore.session.collect { stored ->
                _uiState.update { state ->
                    val nextDestination = when {
                        stored == null && (state.destination == TelefamDestination.Home || state.destination == TelefamDestination.ProfileSetup) ->
                            TelefamDestination.PhoneAuth
                        stored != null && state.initialized &&
                            (state.destination == TelefamDestination.PhoneAuth || state.destination == TelefamDestination.OtpVerify) ->
                            if (stored.profileCompleted) TelefamDestination.Home else TelefamDestination.ProfileSetup
                        else -> state.destination
                    }
                    state.copy(session = stored, destination = nextDestination)
                }
            }
        }
    }

    private fun observeConnectivity() {
        viewModelScope.launch {
            networkMonitor.isOnline.collect { online ->
                val wasOffline = !_uiState.value.isOnline
                _uiState.update { it.copy(isOnline = online) }
                if (online && sessionStore.currentSession() != null) {
                    // Silently refresh tokens and flush queued offline follow mutations on reconnect.
                    if (wasOffline) {
                        SessionSyncWorker.enqueueImmediateConnectedSync(getApplication())
                        ContactsSyncWorker.enqueueConnectedSync(getApplication())
                        OwnerProfileSyncWorker.enqueueConnectedSync(getApplication())
                        if (_uiState.value.headerDestination == HeaderDestination.CONTACTS &&
                            !_uiState.value.contactsTab.isComingSoon
                        ) {
                            refreshContacts(isPullToRefresh = false)
                        }
                        if (_uiState.value.selectedTab == MainTab.PROFILE) {
                            refreshOwnerProfile(isPullToRefresh = false)
                        }
                    }
                    repository.refreshIfNeeded()
                }
            }
        }
    }

    private fun bootstrapApp() {
        viewModelScope.launch {
            val onboardingDone = preferences.onboardingCompleted.first()
            val stored = sessionStore.currentSession()
            if (stored != null) {
                SessionSyncWorker.schedulePeriodicSync(getApplication())
                when (val refreshResult = repository.refreshIfNeeded()) {
                    is AuthResult.Success -> {
                        val active = sessionStore.currentSession() ?: stored
                        val target = if (active.profileCompleted) {
                            TelefamDestination.Home
                        } else {
                            TelefamDestination.ProfileSetup
                        }
                        _uiState.update {
                            it.copy(
                                initialized = true,
                                destination = target,
                                session = active,
                                selectedTab = MainTab.HOME,
                                headerDestination = null
                            )
                        }
                        if (!active.profileCompleted && networkMonitor.checkCurrentlyOnline()) {
                            loadRemoteProfile()
                        } else if (active.profileCompleted) {
                            hydrateOwnerProfileFromCache(active.userId)
                            if (networkMonitor.checkCurrentlyOnline()) {
                                refreshOwnerProfile(isPullToRefresh = false)
                            }
                        }
                    }
                    is AuthResult.Error -> {
                        SessionSyncWorker.cancelAll(getApplication())
                        _uiState.update {
                            it.copy(
                                initialized = true,
                                destination = TelefamDestination.PhoneAuth,
                                session = null,
                                phoneError = AuthErrorKind.SESSION_EXPIRED
                            )
                        }
                    }
                }
            } else {
                _uiState.update {
                    it.copy(
                        initialized = true,
                        destination = if (onboardingDone) {
                            TelefamDestination.PhoneAuth
                        } else {
                            TelefamDestination.Welcome
                        }
                    )
                }
            }
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch {
            preferences.setOnboardingCompleted(true)
            _uiState.update {
                it.copy(
                    destination = TelefamDestination.PhoneAuth,
                    phoneError = null
                )
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            preferences.setThemeMode(mode)
        }
    }

    fun openCountryPicker() {
        _uiState.update { it.copy(countryPickerOpen = true, countrySearchQuery = "") }
    }

    fun closeCountryPicker() {
        _uiState.update { it.copy(countryPickerOpen = false, countrySearchQuery = "") }
    }

    fun onCountrySearchChanged(query: String) {
        _uiState.update { it.copy(countrySearchQuery = query.take(48)) }
    }

    fun selectCountry(country: CountryInfo) {
        _uiState.update {
            it.copy(
                selectedCountry = country,
                countryPickerOpen = false,
                countrySearchQuery = "",
                phoneError = null
            )
        }
    }

    fun onPhoneNumberChanged(input: String) {
        val sanitized = input.filter { it.isDigit() || it == ' ' }.take(18)
        _uiState.update { it.copy(phoneNumberInput = sanitized, phoneError = null) }
    }

    fun clearPhoneError() {
        _uiState.update { it.copy(phoneError = null, rateLimitRetrySeconds = null) }
    }

    fun sendOtp(isResend: Boolean = false) {
        val current = _uiState.value
        if (current.isAuthBusy) return

        val country = current.selectedCountry
        val e164 = if (isResend && current.pendingPhoneE164.isNotBlank()) {
            current.pendingPhoneE164
        } else {
            CountryCatalog.normalizeToE164(country, current.phoneNumberInput)
        }

        if (e164 == null) {
            _uiState.update { it.copy(phoneError = AuthErrorKind.INVALID_PHONE) }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSendingOtp = true,
                    phoneError = null,
                    otpError = null,
                    rateLimitRetrySeconds = null
                )
            }

            when (val result = repository.sendOtp(e164, country.isoCode)) {
                is AuthResult.Success -> {
                    val data = result.data
                    val formatted = CountryCatalog.formatDisplayNumber(e164, country)
                    _uiState.update {
                        it.copy(
                            isSendingOtp = false,
                            pendingChallengeId = data.challengeId,
                            pendingPhoneE164 = e164,
                            pendingPhoneDisplay = formatted,
                            otpDigits = "",
                            otpError = null,
                            destination = TelefamDestination.OtpVerify
                        )
                    }
                    startResendCountdown(data.resendAfterSeconds.coerceIn(15, 300))
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isSendingOtp = false,
                            phoneError = if (!isResend) result.kind else null,
                            otpError = if (isResend) result.kind else null,
                            rateLimitRetrySeconds = result.retryAfterSeconds
                        )
                    }
                }
            }
        }
    }

    fun onOtpChanged(input: String) {
        val digitsOnly = input.filter { it.isDigit() }.take(6)
        _uiState.update { it.copy(otpDigits = digitsOnly, otpError = null) }
    }

    fun verifyOtp() {
        val current = _uiState.value
        if (current.isAuthBusy) return

        if (current.otpDigits.length != 6) {
            _uiState.update { it.copy(otpError = AuthErrorKind.INVALID_OTP) }
            return
        }
        if (current.pendingChallengeId.isBlank() || current.pendingPhoneE164.isBlank()) {
            _uiState.update {
                it.copy(
                    destination = TelefamDestination.PhoneAuth,
                    phoneError = AuthErrorKind.SESSION_EXPIRED
                )
            }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isVerifyingOtp = true, otpError = null) }
            when (
                val result = repository.verifyOtp(
                    challengeId = current.pendingChallengeId,
                    phoneE164 = current.pendingPhoneE164,
                    code = current.otpDigits
                )
            ) {
                is AuthResult.Success -> {
                    countdownJob?.cancel()
                    val session = result.data
                    SessionSyncWorker.schedulePeriodicSync(getApplication())
                    val next = if (session.profileCompleted) {
                        TelefamDestination.Home
                    } else {
                        TelefamDestination.ProfileSetup
                    }
                    _uiState.update {
                        it.copy(
                            isVerifyingOtp = false,
                            session = session,
                            otpDigits = "",
                            pendingChallengeId = "",
                            destination = next,
                            selectedTab = MainTab.HOME,
                            headerDestination = null
                        )
                    }
                    if (!session.profileCompleted) {
                        loadRemoteProfile()
                    }
                }
                is AuthResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isVerifyingOtp = false,
                            otpError = result.kind,
                            rateLimitRetrySeconds = result.retryAfterSeconds
                        )
                    }
                }
            }
        }
    }

    fun continueWithGoogle(activityContext: Context) {
        if (_uiState.value.isAuthBusy) return
        viewModelScope.launch {
            _uiState.update { it.copy(isGoogleLoading = true, phoneError = null) }
            when (val googleResult = googleSignInHelper.requestIdToken(activityContext)) {
                is GoogleSignInResult.Success -> {
                    when (val authResult = repository.authenticateWithGoogle(
                        idToken = googleResult.idToken,
                        nonce = googleResult.nonce
                    )) {
                        is AuthResult.Success -> {
                            val session = authResult.data
                            SessionSyncWorker.schedulePeriodicSync(getApplication())
                            val next = if (session.profileCompleted) {
                                TelefamDestination.Home
                            } else {
                                TelefamDestination.ProfileSetup
                            }
                            _uiState.update {
                                it.copy(
                                    isGoogleLoading = false,
                                    session = session,
                                    destination = next,
                                    selectedTab = MainTab.HOME,
                                    headerDestination = null
                                )
                            }
                            if (!session.profileCompleted) {
                                loadRemoteProfile()
                            }
                        }
                        is AuthResult.Error -> _uiState.update {
                            it.copy(
                                isGoogleLoading = false,
                                phoneError = authResult.kind
                            )
                        }
                    }
                }
                GoogleSignInResult.Cancelled -> _uiState.update {
                    it.copy(isGoogleLoading = false)
                }
                GoogleSignInResult.Unavailable,
                GoogleSignInResult.NotConfigured -> _uiState.update {
                    it.copy(
                        isGoogleLoading = false,
                        phoneError = AuthErrorKind.GOOGLE_UNAVAILABLE
                    )
                }
                GoogleSignInResult.Failed -> _uiState.update {
                    it.copy(
                        isGoogleLoading = false,
                        phoneError = AuthErrorKind.SERVER_MASKED
                    )
                }
            }
        }
    }

    fun changePhoneNumber() {
        countdownJob?.cancel()
        _uiState.update {
            it.copy(
                destination = TelefamDestination.PhoneAuth,
                otpDigits = "",
                otpError = null,
                phoneError = null,
                resendSecondsRemaining = 30
            )
        }
    }

    fun selectTab(tab: MainTab) {
        _uiState.update { it.copy(selectedTab = tab, headerDestination = null) }
        if (tab == MainTab.PROFILE) {
            val ownerId = sessionStore.currentSession()?.userId
            if (ownerId != null) {
                hydrateOwnerProfileFromCache(ownerId)
                refreshOwnerProfile(isPullToRefresh = false)
            }
        }
    }

    fun selectOwnerContentTab(tab: OwnerContentTab) {
        _uiState.update { it.copy(ownerContentTab = tab) }
    }

    fun openFollowersOrFollowing(tab: ContactsTab) {
        val ownerId = sessionStore.currentSession()?.userId
        val cached = if (ownerId != null) {
            contactsRepository.loadCachedFiltered(
                ownerUserId = ownerId,
                tab = tab,
                sort = _uiState.value.contactsSort,
                query = ""
            )
        } else {
            emptyList()
        }
        _uiState.update {
            it.copy(
                headerDestination = HeaderDestination.CONTACTS,
                contactsTab = tab,
                contactsSearchQuery = "",
                contactsList = cached,
                contactsError = null
            )
        }
        refreshContacts(isPullToRefresh = false)
    }

    fun openHeaderDestination(destination: HeaderDestination) {
        _uiState.update { it.copy(headerDestination = destination) }
        if (destination == HeaderDestination.CONTACTS) {
            openContactsInitialLoad()
        }
    }

    fun closeHeaderDestination() {
        contactsSearchJob?.cancel()
        _uiState.update { it.copy(headerDestination = null) }
    }

    private fun openContactsInitialLoad() {
        val ownerId = sessionStore.currentSession()?.userId ?: return
        val state = _uiState.value
        val cached = contactsRepository.loadCachedFiltered(
            ownerUserId = ownerId,
            tab = state.contactsTab,
            sort = state.contactsSort,
            query = state.contactsSearchQuery
        )
        _uiState.update {
            it.copy(
                contactsList = cached.ifEmpty { it.contactsList },
                contactsError = null
            )
        }
        if (!state.contactsTab.isComingSoon) {
            refreshContacts(isPullToRefresh = false)
        }
    }

    fun selectContactsTab(tab: ContactsTab) {
        if (_uiState.value.contactsTab == tab) return
        val ownerId = sessionStore.currentSession()?.userId
        val cached = if (ownerId != null && !tab.isComingSoon) {
            contactsRepository.loadCachedFiltered(
                ownerUserId = ownerId,
                tab = tab,
                sort = _uiState.value.contactsSort,
                query = _uiState.value.contactsSearchQuery
            )
        } else {
            emptyList()
        }
        _uiState.update {
            it.copy(
                contactsTab = tab,
                contactsList = cached,
                contactsHasMore = false,
                contactsNextOffset = null,
                contactsError = null
            )
        }
        if (!tab.isComingSoon) {
            refreshContacts(isPullToRefresh = false)
        }
    }

    fun onContactsSearchChanged(raw: String) {
        val sanitized = raw.replace(Regex("[\\p{Cntrl}]"), "").take(64)
        _uiState.update { it.copy(contactsSearchQuery = sanitized, contactsError = null) }
        contactsSearchJob?.cancel()
        val ownerId = sessionStore.currentSession()?.userId ?: return
        val state = _uiState.value
        if (state.contactsTab.isComingSoon) return

        // Instant offline-first local filter preview before debounced server query
        val localMatches = contactsRepository.loadCachedFiltered(
            ownerUserId = ownerId,
            tab = state.contactsTab,
            sort = state.contactsSort,
            query = sanitized
        )
        if (localMatches.isNotEmpty() || !networkMonitor.checkCurrentlyOnline()) {
            _uiState.update { it.copy(contactsList = localMatches) }
        }

        contactsSearchJob = viewModelScope.launch {
            delay(350L)
            refreshContacts(isPullToRefresh = false)
        }
    }

    fun selectContactsSort(sort: ContactsSort) {
        if (_uiState.value.contactsSort == sort) return
        val ownerId = sessionStore.currentSession()?.userId
        val localSorted = if (ownerId != null && !_uiState.value.contactsTab.isComingSoon) {
            contactsRepository.loadCachedFiltered(
                ownerUserId = ownerId,
                tab = _uiState.value.contactsTab,
                sort = sort,
                query = _uiState.value.contactsSearchQuery
            )
        } else {
            _uiState.value.contactsList
        }
        _uiState.update {
            it.copy(
                contactsSort = sort,
                contactsList = localSorted,
                contactsError = null
            )
        }
        if (!_uiState.value.contactsTab.isComingSoon) {
            refreshContacts(isPullToRefresh = false)
        }
    }

    fun refreshContacts(isPullToRefresh: Boolean = true) {
        val ownerId = sessionStore.currentSession()?.userId ?: return
        val state = _uiState.value
        if (state.contactsTab.isComingSoon) {
            _uiState.update { it.copy(isContactsRefreshing = false, isContactsLoading = false) }
            return
        }
        contactsFetchJob?.cancel()
        contactsFetchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isContactsRefreshing = isPullToRefresh,
                    isContactsLoading = !isPullToRefresh && it.contactsList.isEmpty(),
                    contactsError = null
                )
            }
            if (networkMonitor.checkCurrentlyOnline() && contactsRepository.pendingMutationCount(ownerId) > 0) {
                contactsRepository.flushPendingAndSyncSignals(ownerId)
            }
            when (
                val res = contactsRepository.fetchContacts(
                    ownerUserId = ownerId,
                    tab = state.contactsTab,
                    sort = state.contactsSort,
                    query = state.contactsSearchQuery,
                    offset = 0,
                    limit = 30
                )
            ) {
                is ContactsFetchResult.Success -> _uiState.update {
                    it.copy(
                        contactsList = res.items,
                        contactsHasMore = res.hasMore,
                        contactsNextOffset = res.nextOffset,
                        isContactsLoading = false,
                        isContactsRefreshing = false,
                        contactsError = null
                    )
                }
                is ContactsFetchResult.Error -> _uiState.update {
                    it.copy(
                        contactsList = if (res.cachedItems.isNotEmpty() || it.contactsList.isEmpty()) res.cachedItems else it.contactsList,
                        isContactsLoading = false,
                        isContactsRefreshing = false,
                        contactsError = res.kind
                    )
                }
            }
        }
    }

    fun loadMoreContacts() {
        val ownerId = sessionStore.currentSession()?.userId ?: return
        val state = _uiState.value
        val offset = state.contactsNextOffset ?: return
        if (!state.contactsHasMore || state.isContactsLoadingMore || state.contactsTab.isComingSoon) return

        viewModelScope.launch {
            _uiState.update { it.copy(isContactsLoadingMore = true) }
            when (
                val res = contactsRepository.fetchContacts(
                    ownerUserId = ownerId,
                    tab = state.contactsTab,
                    sort = state.contactsSort,
                    query = state.contactsSearchQuery,
                    offset = offset,
                    limit = 30
                )
            ) {
                is ContactsFetchResult.Success -> _uiState.update { current ->
                    val merged = (current.contactsList + res.items).distinctBy { it.userId }
                    current.copy(
                        contactsList = merged,
                        contactsHasMore = res.hasMore,
                        contactsNextOffset = res.nextOffset,
                        isContactsLoadingMore = false
                    )
                }
                is ContactsFetchResult.Error -> _uiState.update {
                    it.copy(isContactsLoadingMore = false, contactsError = res.kind)
                }
            }
        }
    }

    fun toggleFollowUser(target: ContactUser) {
        val ownerId = sessionStore.currentSession()?.userId ?: return
        if (target.userId in _uiState.value.followPendingUserIds) return

        val previousRel = target.relationshipState
        val action = previousRel.nextAction()
        val optimisticRel = previousRel.applyOptimistic(action)

        _uiState.update { state ->
            state.copy(
                followPendingUserIds = state.followPendingUserIds + target.userId,
                contactsList = state.contactsList.map { user ->
                    if (user.userId == target.userId) user.copy(relationship = optimisticRel.wireValue) else user
                },
                contactsError = null
            )
        }

        viewModelScope.launch {
            when (val res = contactsRepository.toggleFollow(ownerId, target)) {
                is FollowToggleResult.Confirmed -> _uiState.update { state ->
                    state.copy(
                        followPendingUserIds = state.followPendingUserIds - target.userId,
                        contactsList = state.contactsList.map { user ->
                            if (user.userId == target.userId) user.copy(relationship = res.relationship.wireValue) else user
                        }
                    )
                }
                is FollowToggleResult.QueuedOffline -> {
                    ContactsSyncWorker.enqueueConnectedSync(getApplication())
                    _uiState.update { state ->
                        state.copy(
                            followPendingUserIds = state.followPendingUserIds - target.userId,
                            contactsList = state.contactsList.map { user ->
                                if (user.userId == target.userId) user.copy(relationship = res.optimisticRelationship.wireValue) else user
                            }
                        )
                    }
                }
                is FollowToggleResult.Rejected -> _uiState.update { state ->
                    state.copy(
                        followPendingUserIds = state.followPendingUserIds - target.userId,
                        contactsList = state.contactsList.map { user ->
                            if (user.userId == target.userId) user.copy(relationship = previousRel.wireValue) else user
                        },
                        contactsError = res.kind
                    )
                }
            }
        }
    }

    fun retrySessionSync() {
        SessionSyncWorker.enqueueImmediateConnectedSync(getApplication())
        ContactsSyncWorker.enqueueConnectedSync(getApplication())
        viewModelScope.launch {
            repository.refreshIfNeeded()
        }
    }

    fun signOut() {
        if (_uiState.value.isSigningOut) return
        viewModelScope.launch {
            _uiState.update { it.copy(isSigningOut = true) }
            val previousUserId = sessionStore.currentSession()?.userId
            SessionSyncWorker.cancelAll(getApplication())
            ContactsSyncWorker.cancel(getApplication())
            OwnerProfileSyncWorker.cancelAll(getApplication())
            if (previousUserId != null) {
                contactsLocalStore.clearForUser(previousUserId)
                ownerProfileLocalStore.clearUser(previousUserId)
            }
            repository.logout()
            countdownJob?.cancel()
            contactsSearchJob?.cancel()
            contactsFetchJob?.cancel()
            _uiState.update {
                it.copy(
                    isSigningOut = false,
                    session = null,
                    otpDigits = "",
                    phoneNumberInput = "",
                    pendingChallengeId = "",
                    pendingPhoneE164 = "",
                    pendingPhoneDisplay = "",
                    phoneError = null,
                    otpError = null,
                    selectedTab = MainTab.HOME,
                    headerDestination = null,
                    contactsList = emptyList(),
                    contactsSearchQuery = "",
                    contactsError = null,
                    followPendingUserIds = emptySet(),
                    ownerDisplayName = "",
                    ownerUsername = "",
                    ownerBio = "",
                    ownerAvatarUrl = null,
                    ownerIsVerified = false,
                    ownerFollowersCount = 0L,
                    ownerFollowingCount = 0L,
                    ownerBackgroundPhotos = emptyList(),
                    ownerBackgroundBitmaps = emptyList(),
                    profileAvatarBitmap = null,
                    ownerProfileError = null,
                    isEditingExistingProfile = false,
                    destination = TelefamDestination.PhoneAuth
                )
            }
        }
    }

    private fun startResendCountdown(seconds: Int) {
        countdownJob?.cancel()
        _uiState.update { it.copy(resendSecondsRemaining = seconds) }
        countdownJob = viewModelScope.launch {
            var remaining = seconds
            while (remaining > 0) {
                delay(1000L)
                remaining--
                _uiState.update { it.copy(resendSecondsRemaining = remaining) }
            }
        }
    }

    fun openProfileSetup() {
        val current = _uiState.value
        val editingExisting = sessionStore.currentSession()?.profileCompleted == true
        _uiState.update {
            it.copy(
                destination = TelefamDestination.ProfileSetup,
                isEditingExistingProfile = editingExisting,
                profileName = current.ownerDisplayName.ifBlank { current.profileName },
                profileUsername = current.ownerUsername.ifBlank { current.profileUsername },
                profileBio = current.ownerBio.ifBlank { current.profileBio },
                profileApiError = null,
                photoError = null
            )
        }
        loadRemoteProfile()
    }

    fun closeProfileSetup() {
        val editingExisting = _uiState.value.isEditingExistingProfile
        _uiState.update {
            it.copy(
                destination = if (it.session != null) TelefamDestination.Home else TelefamDestination.PhoneAuth,
                selectedTab = if (editingExisting) MainTab.PROFILE else it.selectedTab,
                isEditingExistingProfile = false,
                pendingCropBitmap = null,
                profileApiError = null
            )
        }
    }

    private fun hydrateOwnerProfileFromCache(ownerUserId: String) {
        viewModelScope.launch {
            val cachedPayload = withContext(Dispatchers.IO) {
                ownerProfileLocalStore.read(ownerUserId)
            } ?: return@launch
            val profile = cachedPayload.profile ?: return@launch

            val avatarBitmap = withContext(Dispatchers.IO) {
                val bytes = ownerProfileLocalStore.readEncryptedBlob(
                    ownerUserId,
                    OwnerProfileLocalStore.AVATAR_BLOB_KEY
                )
                bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            }

            val bgBitmaps = withContext(Dispatchers.IO) {
                profile.backgrounds.mapNotNull { bg ->
                    val key = bg.localKey ?: OwnerProfileLocalStore.newBgBlobKey(bg.id)
                    val bytes = ownerProfileLocalStore.readEncryptedBlob(ownerUserId, key)
                    bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                }
            }

            _uiState.update { state ->
                state.copy(
                    ownerDisplayName = profile.displayName,
                    ownerUsername = profile.username,
                    ownerBio = profile.bio,
                    ownerAvatarUrl = profile.avatarUrl,
                    ownerIsVerified = profile.isVerified,
                    ownerFollowersCount = profile.followersCount,
                    ownerFollowingCount = profile.followingCount,
                    ownerBackgroundPhotos = profile.backgrounds,
                    ownerBackgroundBitmaps = when {
                        profile.backgrounds.isEmpty() -> emptyList()
                        bgBitmaps.isNotEmpty() -> bgBitmaps
                        else -> state.ownerBackgroundBitmaps
                    },
                    profileAvatarBitmap = avatarBitmap ?: state.profileAvatarBitmap,
                    profileName = state.profileName.ifBlank { profile.displayName },
                    profileUsername = state.profileUsername.ifBlank { profile.username },
                    profileDobIso = state.profileDobIso.ifBlank { profile.dateOfBirth },
                    profileGender = state.profileGender ?: GenderOption.fromWire(profile.gender),
                    profileBio = state.profileBio.ifBlank { profile.bio }
                )
            }
        }
    }

    fun refreshOwnerProfile(isPullToRefresh: Boolean) {
        val ownerUserId = sessionStore.currentSession()?.userId ?: return
        if (_uiState.value.isOwnerProfileRefreshing) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isOwnerProfileRefreshing = isPullToRefresh,
                    ownerProfileError = null
                )
            }
            val hasPendingMutations = withContext(Dispatchers.IO) {
                ownerProfileLocalStore.pendingMutations(ownerUserId).isNotEmpty()
            }
            if (hasPendingMutations) {
                OwnerProfileSyncWorker.enqueueConnectedSync(getApplication())
                _uiState.update { it.copy(isOwnerProfileRefreshing = false) }
                return@launch
            }
            when (val res = profileRepository.fetchProfile()) {
                is AuthResult.Success -> {
                    val p = res.data
                    val cached = p.toCachedOwnerProfile()
                    sessionStore.updateProfileCompleted(p.profileCompleted)

                    // Download signed HTTPS background photos & avatar into encrypted local store for offline particle rendering.
                    val downloadedBgBitmaps = withContext(Dispatchers.IO) {
                        ownerProfileLocalStore.saveProfile(ownerUserId, cached)
                        ownerProfileLocalStore.pruneOrphanBackgroundBlobs(
                            ownerUserId,
                            cached.backgrounds.map { it.id }.toSet()
                        )
                        cached.backgrounds.mapNotNull { bg ->
                            val blobKey = OwnerProfileLocalStore.newBgBlobKey(bg.id)
                            val url = bg.url
                            val existingBytes = ownerProfileLocalStore.readEncryptedBlob(ownerUserId, blobKey)
                            val bytes = if (existingBytes != null) {
                                existingBytes
                            } else if (ProfileSecurityUtil.isSafeSignedHttpsUrl(url)) {
                                downloadHttpsImageBytes(url!!, maxBytes = 2 * 1024 * 1024)?.also {
                                    ownerProfileLocalStore.saveEncryptedBlob(ownerUserId, blobKey, it)
                                }
                            } else {
                                null
                            }
                            bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
                        }
                    }

                    val syncedAvatarBitmap = withContext(Dispatchers.IO) {
                        val safeUrl = cached.avatarUrl
                        if (ProfileSecurityUtil.isSafeSignedHttpsUrl(safeUrl) && _uiState.value.pendingAvatarBytes == null) {
                            val bytes = downloadHttpsImageBytes(safeUrl!!, maxBytes = 1024 * 1024)
                            if (bytes != null) {
                                ownerProfileLocalStore.saveEncryptedBlob(
                                    ownerUserId,
                                    OwnerProfileLocalStore.AVATAR_BLOB_KEY,
                                    bytes
                                )
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            } else {
                                null
                            }
                        } else {
                            null
                        }
                    }

                    _uiState.update { state ->
                        state.copy(
                            isOwnerProfileRefreshing = false,
                            ownerProfileError = null,
                            ownerDisplayName = cached.displayName,
                            ownerUsername = cached.username,
                            ownerBio = cached.bio,
                            ownerAvatarUrl = cached.avatarUrl,
                            ownerIsVerified = cached.isVerified,
                            ownerFollowersCount = cached.followersCount,
                            ownerFollowingCount = cached.followingCount,
                            ownerBackgroundPhotos = cached.backgrounds,
                            ownerBackgroundBitmaps = downloadedBgBitmaps,
                            profileAvatarBitmap = syncedAvatarBitmap ?: state.profileAvatarBitmap,
                            profileName = cached.displayName,
                            profileUsername = cached.username,
                            profileDobIso = cached.dateOfBirth,
                            profileGender = GenderOption.fromWire(cached.gender),
                            profileBio = cached.bio
                        )
                    }
                }
                is AuthResult.Error -> _uiState.update { state ->
                    state.copy(
                        isOwnerProfileRefreshing = false,
                        ownerProfileError = if (res.kind == AuthErrorKind.NO_INTERNET) null else res.kind
                    )
                }
            }
        }
    }

    private fun downloadHttpsImageBytes(url: String, maxBytes: Int): ByteArray? {
        if (!ProfileSecurityUtil.isSafeSignedHttpsUrl(url)) return null
        return runCatching {
            val req = okhttp3.Request.Builder().url(url).get().build()
            imageDownloadClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body ?: return null
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                body.byteStream().use { input ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        total += read
                        if (total > maxBytes) return null
                        out.write(buffer, 0, read)
                    }
                }
                val bytes = out.toByteArray()
                if (bytes.isEmpty() || ProfileImageProcessor.detectMagicByteMime(bytes) == null) null else bytes
            }
        }.getOrNull()
    }

    fun onBackgroundPhotoPicked(context: Context, uri: Uri) {
        if (_uiState.value.isOwnerBgBusy || _uiState.value.ownerBackgroundPhotos.size >= ProfileRepository.MAX_BACKGROUNDS) {
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isOwnerBgBusy = true, photoError = null, ownerProfileError = null) }
            val result = withContext(Dispatchers.IO) {
                ProfileImageProcessor.decodeForCrop(context.applicationContext, uri)
            }
            when (result) {
                is ImageProcessResult.ReadyForCrop -> _uiState.update {
                    it.copy(isOwnerBgBusy = false, pendingBgCropBitmap = result.bitmap)
                }
                is ImageProcessResult.Rejected -> _uiState.update {
                    it.copy(isOwnerBgBusy = false, photoError = result.reason)
                }
                is ImageProcessResult.EncodedAvatar -> _uiState.update {
                    it.copy(isOwnerBgBusy = false)
                }
            }
        }
    }

    fun cancelBackgroundCrop() {
        _uiState.update { it.copy(pendingBgCropBitmap = null) }
    }

    fun applyBackgroundCrop(scale: Float, offsetXFraction: Float, offsetYFraction: Float) {
        val source = _uiState.value.pendingBgCropBitmap ?: return
        val ownerUserId = sessionStore.currentSession()?.userId ?: return
        if (_uiState.value.ownerBackgroundPhotos.size >= ProfileRepository.MAX_BACKGROUNDS) {
            _uiState.update { it.copy(pendingBgCropBitmap = null) }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(pendingBgCropBitmap = null, isOwnerBgBusy = true, photoError = null, ownerProfileError = null) }
            val encoded = withContext(Dispatchers.Default) {
                ProfileImageProcessor.cropAndReencodeBackground(source, scale, offsetXFraction, offsetYFraction)
            }
            when (encoded) {
                is ImageProcessResult.EncodedAvatar -> {
                    val tempId = UUID.randomUUID().toString()
                    val blobKey = OwnerProfileLocalStore.newBgBlobKey(tempId)
                    withContext(Dispatchers.IO) {
                        ownerProfileLocalStore.saveEncryptedBlob(ownerUserId, blobKey, encoded.jpegBytes)
                    }
                    val optimisticItem = CachedBackgroundPhoto(
                        id = tempId,
                        sortOrder = _uiState.value.ownerBackgroundPhotos.size,
                        localKey = blobKey,
                        isPendingUpload = true
                    )
                    _uiState.update { state ->
                        state.copy(
                            ownerBackgroundPhotos = (state.ownerBackgroundPhotos + optimisticItem)
                                .take(ProfileRepository.MAX_BACKGROUNDS),
                            ownerBackgroundBitmaps = (state.ownerBackgroundBitmaps + encoded.previewBitmap)
                                .take(ProfileRepository.MAX_BACKGROUNDS)
                        )
                    }

                    val existingIds = _uiState.value.ownerBackgroundPhotos.map { it.id }.toSet()
                    when (val uploadRes = profileRepository.uploadBackground(encoded.jpegBytes)) {
                        is AuthResult.Success -> {
                            val serverList = uploadRes.data.items.map { it.toCachedBackgroundPhoto() }
                            val currentBitmaps = _uiState.value.ownerBackgroundBitmaps
                            withContext(Dispatchers.IO) {
                                val newest = serverList.firstOrNull { it.id !in existingIds } ?: serverList.lastOrNull()
                                newest?.let {
                                    ownerProfileLocalStore.saveEncryptedBlob(
                                        ownerUserId,
                                        OwnerProfileLocalStore.newBgBlobKey(it.id),
                                        encoded.jpegBytes
                                    )
                                }
                                ownerProfileLocalStore.deleteEncryptedBlob(ownerUserId, blobKey)
                                saveOwnerSnapshotToLocal(ownerUserId, serverList)
                            }
                            _uiState.update { state ->
                                state.copy(
                                    isOwnerBgBusy = false,
                                    ownerBackgroundPhotos = serverList,
                                    ownerBackgroundBitmaps = currentBitmaps
                                )
                            }
                        }
                        is AuthResult.Error -> {
                            if (uploadRes.kind == AuthErrorKind.NO_INTERNET) {
                                withContext(Dispatchers.IO) {
                                    ownerProfileLocalStore.enqueueMutation(
                                        ownerUserId,
                                        PendingProfileMutation(
                                            id = UUID.randomUUID().toString(),
                                            type = OwnerProfileLocalStore.MUTATION_ADD_BACKGROUND,
                                            localBlobKey = blobKey,
                                            createdAtEpochMs = System.currentTimeMillis()
                                        )
                                    )
                                    saveOwnerSnapshotToLocal(ownerUserId, _uiState.value.ownerBackgroundPhotos)
                                }
                                OwnerProfileSyncWorker.enqueueConnectedSync(getApplication())
                                _uiState.update { it.copy(isOwnerBgBusy = false) }
                            } else {
                                withContext(Dispatchers.IO) {
                                    ownerProfileLocalStore.deleteEncryptedBlob(ownerUserId, blobKey)
                                }
                                _uiState.update { state ->
                                    val tempIdx = state.ownerBackgroundPhotos.indexOfFirst { it.id == tempId }
                                    state.copy(
                                        isOwnerBgBusy = false,
                                        ownerBackgroundPhotos = state.ownerBackgroundPhotos.filterNot { it.id == tempId },
                                        ownerBackgroundBitmaps = if (tempIdx in state.ownerBackgroundBitmaps.indices) {
                                            state.ownerBackgroundBitmaps.filterIndexed { i, _ -> i != tempIdx }
                                        } else {
                                            state.ownerBackgroundBitmaps
                                        },
                                        ownerProfileError = uploadRes.kind
                                    )
                                }
                            }
                        }
                    }
                }
                is ImageProcessResult.Rejected -> _uiState.update {
                    it.copy(isOwnerBgBusy = false, photoError = encoded.reason)
                }
                is ImageProcessResult.ReadyForCrop -> _uiState.update {
                    it.copy(isOwnerBgBusy = false)
                }
            }
        }
    }

    fun deleteBackgroundPhoto(target: CachedBackgroundPhoto) {
        val ownerUserId = sessionStore.currentSession()?.userId ?: return
        if (_uiState.value.isOwnerBgBusy) return
        val idx = _uiState.value.ownerBackgroundPhotos.indexOfFirst { it.id == target.id }
        if (idx < 0) return

        val previousPhotos = _uiState.value.ownerBackgroundPhotos
        val previousBitmaps = _uiState.value.ownerBackgroundBitmaps
        val updatedPhotos = previousPhotos.filterIndexed { i, _ -> i != idx }
            .mapIndexed { i, item -> item.copy(sortOrder = i) }
        val updatedBitmaps = previousBitmaps.filterIndexed { i, _ -> i != idx }

        _uiState.update {
            it.copy(
                isOwnerBgBusy = true,
                ownerBackgroundPhotos = updatedPhotos,
                ownerBackgroundBitmaps = updatedBitmaps,
                ownerProfileError = null
            )
        }

        viewModelScope.launch {
            if (target.isPendingUpload) {
                withContext(Dispatchers.IO) {
                    val key = target.localKey ?: OwnerProfileLocalStore.newBgBlobKey(target.id)
                    ownerProfileLocalStore.deleteEncryptedBlob(ownerUserId, key)
                    saveOwnerSnapshotToLocal(ownerUserId, updatedPhotos)
                }
                _uiState.update { it.copy(isOwnerBgBusy = false) }
                return@launch
            }

            when (val res = profileRepository.deleteBackground(target.id)) {
                is AuthResult.Success -> {
                    val serverList = res.data.items.map { it.toCachedBackgroundPhoto() }
                    withContext(Dispatchers.IO) {
                        ownerProfileLocalStore.deleteEncryptedBlob(
                            ownerUserId,
                            OwnerProfileLocalStore.newBgBlobKey(target.id)
                        )
                        saveOwnerSnapshotToLocal(ownerUserId, serverList)
                    }
                    _uiState.update { it.copy(isOwnerBgBusy = false, ownerBackgroundPhotos = serverList) }
                }
                is AuthResult.Error -> {
                    if (res.kind == AuthErrorKind.NO_INTERNET) {
                        withContext(Dispatchers.IO) {
                            ownerProfileLocalStore.enqueueMutation(
                                ownerUserId,
                                PendingProfileMutation(
                                    id = UUID.randomUUID().toString(),
                                    type = OwnerProfileLocalStore.MUTATION_DELETE_BACKGROUND,
                                    targetId = target.id,
                                    createdAtEpochMs = System.currentTimeMillis()
                                )
                            )
                            saveOwnerSnapshotToLocal(ownerUserId, updatedPhotos)
                        }
                        OwnerProfileSyncWorker.enqueueConnectedSync(getApplication())
                        _uiState.update { it.copy(isOwnerBgBusy = false) }
                    } else {
                        _uiState.update {
                            it.copy(
                                isOwnerBgBusy = false,
                                ownerBackgroundPhotos = previousPhotos,
                                ownerBackgroundBitmaps = previousBitmaps,
                                ownerProfileError = res.kind
                            )
                        }
                    }
                }
            }
        }
    }

    fun moveBackgroundPhoto(fromIndex: Int, toIndex: Int) {
        val ownerUserId = sessionStore.currentSession()?.userId ?: return
        val photos = _uiState.value.ownerBackgroundPhotos
        val bitmaps = _uiState.value.ownerBackgroundBitmaps
        if (fromIndex !in photos.indices || toIndex !in photos.indices || fromIndex == toIndex) return

        val reorderedPhotos = photos.toMutableList().apply {
            val moved = removeAt(fromIndex)
            add(toIndex, moved)
        }.mapIndexed { idx, item -> item.copy(sortOrder = idx) }

        val reorderedBitmaps = if (bitmaps.size == photos.size) {
            bitmaps.toMutableList().apply {
                val moved = removeAt(fromIndex)
                add(toIndex, moved)
            }
        } else {
            bitmaps
        }

        _uiState.update {
            it.copy(
                ownerBackgroundPhotos = reorderedPhotos,
                ownerBackgroundBitmaps = reorderedBitmaps,
                ownerProfileError = null
            )
        }

        if (reorderedPhotos.any { it.isPendingUpload }) {
            viewModelScope.launch(Dispatchers.IO) {
                saveOwnerSnapshotToLocal(ownerUserId, reorderedPhotos)
            }
            return
        }

        val orderedIds = reorderedPhotos.map { it.id }
        viewModelScope.launch {
            when (val res = profileRepository.reorderBackgrounds(orderedIds)) {
                is AuthResult.Success -> {
                    val serverList = res.data.items.map { it.toCachedBackgroundPhoto() }
                    withContext(Dispatchers.IO) {
                        saveOwnerSnapshotToLocal(ownerUserId, serverList)
                    }
                }
                is AuthResult.Error -> {
                    if (res.kind == AuthErrorKind.NO_INTERNET) {
                        withContext(Dispatchers.IO) {
                            ownerProfileLocalStore.enqueueMutation(
                                ownerUserId,
                                PendingProfileMutation(
                                    id = UUID.randomUUID().toString(),
                                    type = OwnerProfileLocalStore.MUTATION_REORDER_BACKGROUNDS,
                                    orderedIds = orderedIds,
                                    createdAtEpochMs = System.currentTimeMillis()
                                )
                            )
                            saveOwnerSnapshotToLocal(ownerUserId, reorderedPhotos)
                        }
                        OwnerProfileSyncWorker.enqueueConnectedSync(getApplication())
                    } else {
                        _uiState.update {
                            it.copy(
                                ownerBackgroundPhotos = photos,
                                ownerBackgroundBitmaps = bitmaps,
                                ownerProfileError = res.kind
                            )
                        }
                    }
                }
            }
        }
    }

    private fun saveOwnerSnapshotToLocal(ownerUserId: String, backgrounds: List<CachedBackgroundPhoto>) {
        val state = _uiState.value
        val existing = ownerProfileLocalStore.read(ownerUserId)?.profile
        ownerProfileLocalStore.saveProfile(
            ownerUserId,
            com.telefam.forrum.data.profile.CachedOwnerProfile(
                ownerUserId = ownerUserId,
                displayName = state.ownerDisplayName,
                username = state.ownerUsername,
                dateOfBirth = existing?.dateOfBirth ?: state.profileDobIso,
                gender = existing?.gender ?: (state.profileGender?.wireValue.orEmpty()),
                bio = state.ownerBio,
                avatarUrl = state.ownerAvatarUrl,
                profileCompleted = true,
                isVerified = state.ownerIsVerified,
                followersCount = state.ownerFollowersCount,
                followingCount = state.ownerFollowingCount,
                backgrounds = backgrounds,
                updatedAtEpochMs = System.currentTimeMillis()
            )
        )
    }

    private fun loadRemoteProfile() {
        val ownerUserId = sessionStore.currentSession()?.userId
        viewModelScope.launch {
            when (val res = profileRepository.fetchProfile()) {
                is AuthResult.Success -> {
                    val p = res.data
                    if (p.profileCompleted) {
                        sessionStore.updateProfileCompleted(true)
                    }
                    if (ownerUserId != null) {
                        withContext(Dispatchers.IO) {
                            ownerProfileLocalStore.saveProfile(ownerUserId, p.toCachedOwnerProfile())
                        }
                    }
                    _uiState.update {
                        it.copy(
                            profileName = p.displayName.orEmpty(),
                            profileUsername = p.username.orEmpty(),
                            profileDobIso = p.dateOfBirth.orEmpty(),
                            profileGender = GenderOption.fromWire(p.gender),
                            profileBio = p.bio.orEmpty(),
                            ownerDisplayName = p.displayName.orEmpty(),
                            ownerUsername = p.username.orEmpty(),
                            ownerBio = p.bio.orEmpty(),
                            ownerAvatarUrl = p.avatarUrl,
                            ownerIsVerified = p.isVerified,
                            ownerFollowersCount = p.followersCount,
                            ownerFollowingCount = p.followingCount,
                            destination = if (p.profileCompleted &&
                                !it.isEditingExistingProfile &&
                                it.destination == TelefamDestination.ProfileSetup
                            ) {
                                TelefamDestination.Home
                            } else {
                                it.destination
                            }
                        )
                    }
                }
                is AuthResult.Error -> Unit
            }
        }
    }

    fun onProfileNameChanged(raw: String) {
        val sanitized = ProfileValidator.sanitizeName(raw)
        _uiState.update {
            it.copy(
                profileName = sanitized,
                profileFieldErrors = it.profileFieldErrors - "name",
                profileApiError = null
            )
        }
    }

    fun onProfileUsernameChanged(raw: String) {
        val sanitized = ProfileValidator.sanitizeUsername(raw)
        usernameCheckJob?.cancel()
        val localError = if (sanitized.isEmpty()) null else ProfileValidator.validateUsername(sanitized)
        _uiState.update {
            it.copy(
                profileUsername = sanitized,
                usernameAvailability = UsernameAvailability.IDLE,
                profileFieldErrors = if (localError != null) {
                    it.profileFieldErrors + ("username" to localError)
                } else {
                    it.profileFieldErrors - "username"
                },
                profileApiError = null
            )
        }

        if (sanitized.length >= ProfileValidator.MIN_USERNAME_LEN && localError == null) {
            usernameCheckJob = viewModelScope.launch {
                delay(450L)
                _uiState.update { it.copy(usernameAvailability = UsernameAvailability.CHECKING) }
                when (val result = profileRepository.checkUsername(sanitized)) {
                    is AuthResult.Success -> {
                        if (_uiState.value.profileUsername == sanitized) {
                            _uiState.update {
                                it.copy(
                                    usernameAvailability = if (result.data.available) {
                                        UsernameAvailability.AVAILABLE
                                    } else {
                                        UsernameAvailability.TAKEN
                                    },
                                    profileFieldErrors = if (!result.data.available) {
                                        it.profileFieldErrors + ("username" to ProfileValidationError.USERNAME_TAKEN)
                                    } else {
                                        it.profileFieldErrors - "username"
                                    }
                                )
                            }
                        }
                    }
                    is AuthResult.Error -> {
                        if (_uiState.value.profileUsername == sanitized) {
                            _uiState.update { it.copy(usernameAvailability = UsernameAvailability.IDLE) }
                        }
                    }
                }
            }
        }
    }

    fun onProfileDobSelected(isoDate: String) {
        val error = ProfileValidator.validateDateOfBirth(isoDate)
        _uiState.update {
            it.copy(
                profileDobIso = isoDate,
                profileFieldErrors = if (error != null) {
                    it.profileFieldErrors + ("dob" to error)
                } else {
                    it.profileFieldErrors - "dob"
                },
                profileApiError = null
            )
        }
    }

    fun onProfileGenderSelected(gender: GenderOption) {
        _uiState.update {
            it.copy(
                profileGender = gender,
                profileApiError = null
            )
        }
    }

    fun onProfileBioChanged(raw: String) {
        val sanitized = ProfileValidator.sanitizeBio(raw)
        _uiState.update {
            it.copy(
                profileBio = sanitized,
                profileFieldErrors = it.profileFieldErrors - "bio",
                profileApiError = null
            )
        }
    }

    fun onProfilePhotoPicked(context: Context, uri: Uri) {
        if (_uiState.value.isProcessingPhoto) return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingPhoto = true, photoError = null) }
            val result = withContext(Dispatchers.IO) {
                ProfileImageProcessor.decodeForCrop(context.applicationContext, uri)
            }
            when (result) {
                is ImageProcessResult.ReadyForCrop -> _uiState.update {
                    it.copy(isProcessingPhoto = false, pendingCropBitmap = result.bitmap)
                }
                is ImageProcessResult.Rejected -> _uiState.update {
                    it.copy(isProcessingPhoto = false, photoError = result.reason)
                }
                is ImageProcessResult.EncodedAvatar -> _uiState.update {
                    it.copy(isProcessingPhoto = false)
                }
            }
        }
    }

    fun cancelProfileCrop() {
        _uiState.update { it.copy(pendingCropBitmap = null) }
    }

    fun applyProfileCrop(scale: Float, offsetXFraction: Float, offsetYFraction: Float) {
        val source = _uiState.value.pendingCropBitmap ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(pendingCropBitmap = null, isProcessingPhoto = true, photoError = null) }
            val result = withContext(Dispatchers.Default) {
                ProfileImageProcessor.cropAndReencode(source, scale, offsetXFraction, offsetYFraction)
            }
            when (result) {
                is ImageProcessResult.EncodedAvatar -> {
                    val ownerUserId = sessionStore.currentSession()?.userId
                    val isDirectOwnerUpdate = _uiState.value.destination == TelefamDestination.Home &&
                        _uiState.value.selectedTab == MainTab.PROFILE
                    val previousAvatarBitmap = _uiState.value.profileAvatarBitmap
                    _uiState.update {
                        it.copy(
                            isProcessingPhoto = false,
                            profileAvatarBitmap = result.previewBitmap,
                            pendingAvatarBytes = if (isDirectOwnerUpdate) null else result.jpegBytes
                        )
                    }
                    if (!isDirectOwnerUpdate && ownerUserId != null) {
                        withContext(Dispatchers.IO) {
                            ownerProfileLocalStore.saveEncryptedBlob(
                                ownerUserId,
                                OwnerProfileLocalStore.AVATAR_BLOB_KEY,
                                result.jpegBytes
                            )
                        }
                    }
                    if (isDirectOwnerUpdate && ownerUserId != null) {
                        when (val uploadRes = profileRepository.uploadAvatar(result.jpegBytes)) {
                            is AuthResult.Success -> {
                                val updatedUrl = uploadRes.data.avatarUrl
                                _uiState.update { it.copy(ownerAvatarUrl = updatedUrl) }
                                withContext(Dispatchers.IO) {
                                    ownerProfileLocalStore.saveEncryptedBlob(
                                        ownerUserId,
                                        OwnerProfileLocalStore.AVATAR_BLOB_KEY,
                                        result.jpegBytes
                                    )
                                    saveOwnerSnapshotToLocal(ownerUserId, _uiState.value.ownerBackgroundPhotos)
                                }
                            }
                            is AuthResult.Error -> {
                                if (uploadRes.kind == AuthErrorKind.NO_INTERNET) {
                                    withContext(Dispatchers.IO) {
                                        ownerProfileLocalStore.saveEncryptedBlob(
                                            ownerUserId,
                                            OwnerProfileLocalStore.AVATAR_BLOB_KEY,
                                            result.jpegBytes
                                        )
                                        ownerProfileLocalStore.enqueueMutation(
                                            ownerUserId,
                                            PendingProfileMutation(
                                                id = UUID.randomUUID().toString(),
                                                type = OwnerProfileLocalStore.MUTATION_UPLOAD_AVATAR,
                                                localBlobKey = OwnerProfileLocalStore.AVATAR_BLOB_KEY,
                                                createdAtEpochMs = System.currentTimeMillis()
                                            )
                                        )
                                    }
                                    OwnerProfileSyncWorker.enqueueConnectedSync(getApplication())
                                } else {
                                    _uiState.update {
                                        it.copy(
                                            profileAvatarBitmap = previousAvatarBitmap,
                                            ownerProfileError = uploadRes.kind
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                is ImageProcessResult.Rejected -> _uiState.update {
                    it.copy(isProcessingPhoto = false, photoError = result.reason)
                }
                is ImageProcessResult.ReadyForCrop -> _uiState.update {
                    it.copy(isProcessingPhoto = false)
                }
            }
        }
    }

    fun saveProfile() {
        val current = _uiState.value
        if (current.isSavingProfile || current.isProcessingPhoto) return

        val errors = mutableMapOf<String, ProfileValidationError>()
        ProfileValidator.validateName(current.profileName)?.let { errors["name"] = it }
        ProfileValidator.validateUsername(current.profileUsername)?.let { errors["username"] = it }
        if (current.usernameAvailability == UsernameAvailability.TAKEN) {
            errors["username"] = ProfileValidationError.USERNAME_TAKEN
        }
        ProfileValidator.validateDateOfBirth(current.profileDobIso)?.let { errors["dob"] = it }
        ProfileValidator.validateBio(current.profileBio)?.let { errors["bio"] = it }

        if (errors.isNotEmpty()) {
            _uiState.update { it.copy(profileFieldErrors = errors, profileApiError = null) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSavingProfile = true, profileApiError = null) }

            val avatarBytes = current.pendingAvatarBytes
            if (avatarBytes != null) {
                when (val uploadRes = profileRepository.uploadAvatar(avatarBytes)) {
                    is AuthResult.Success -> _uiState.update { it.copy(pendingAvatarBytes = null) }
                    is AuthResult.Error -> {
                        _uiState.update {
                            it.copy(isSavingProfile = false, profileApiError = uploadRes.kind)
                        }
                        return@launch
                    }
                }
            }

            val req = UpdateProfileRequest(
                displayName = ProfileValidator.sanitizeName(current.profileName),
                username = ProfileValidator.sanitizeUsername(current.profileUsername),
                dateOfBirth = current.profileDobIso,
                gender = (current.profileGender ?: GenderOption.PREFER_NOT_TO_SAY).wireValue,
                bio = ProfileValidator.sanitizeBio(current.profileBio)
            )
            when (val saveRes = profileRepository.saveProfile(req)) {
                is ProfileSaveResult.Success -> {
                    val saved = saveRes.profile
                    val wasEditing = _uiState.value.isEditingExistingProfile
                    sessionStore.updateProfileCompleted(true)
                    SessionSyncWorker.schedulePeriodicSync(getApplication())
                    sessionStore.currentSession()?.userId?.let { ownerId ->
                        withContext(Dispatchers.IO) {
                            val existingBgs = ownerProfileLocalStore.read(ownerId)?.profile?.backgrounds.orEmpty()
                            val incoming = saved.toCachedOwnerProfile()
                            val merged = if (incoming.backgrounds.isEmpty() && existingBgs.isNotEmpty()) {
                                incoming.copy(backgrounds = existingBgs)
                            } else {
                                incoming
                            }
                            ownerProfileLocalStore.saveProfile(ownerId, merged)
                        }
                    }
                    _uiState.update {
                        it.copy(
                            isSavingProfile = false,
                            isEditingExistingProfile = false,
                            ownerDisplayName = saved.displayName.orEmpty(),
                            ownerUsername = saved.username.orEmpty(),
                            ownerBio = saved.bio.orEmpty(),
                            ownerAvatarUrl = saved.avatarUrl ?: it.ownerAvatarUrl,
                            ownerIsVerified = saved.isVerified,
                            ownerFollowersCount = saved.followersCount,
                            ownerFollowingCount = saved.followingCount,
                            selectedTab = if (wasEditing) MainTab.PROFILE else MainTab.HOME,
                            headerDestination = null,
                            destination = TelefamDestination.Home
                        )
                    }
                }
                is ProfileSaveResult.UsernameConflict -> _uiState.update {
                    it.copy(
                        isSavingProfile = false,
                        usernameAvailability = UsernameAvailability.TAKEN,
                        profileFieldErrors = it.profileFieldErrors + ("username" to ProfileValidationError.USERNAME_TAKEN)
                    )
                }
                is ProfileSaveResult.ValidationFailed -> _uiState.update {
                    it.copy(isSavingProfile = false, profileApiError = AuthErrorKind.SERVER_MASKED)
                }
                is ProfileSaveResult.Error -> _uiState.update {
                    it.copy(isSavingProfile = false, profileApiError = saveRes.kind)
                }
            }
        }
    }

    override fun onCleared() {
        countdownJob?.cancel()
        usernameCheckJob?.cancel()
        contactsSearchJob?.cancel()
        contactsFetchJob?.cancel()
        networkMonitor.stop()
        super.onCleared()
    }
}
