package com.telefam.forrum.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.telefam.forrum.data.country.CountryCatalog
import com.telefam.forrum.data.country.CountryInfo
import com.telefam.forrum.ui.components.InlineAuthError
import com.telefam.forrum.ui.components.OfflineStatusBanner
import com.telefam.forrum.ui.components.TelefamAuthBackdrop
import com.telefam.forrum.ui.components.TelefamGlossyButton
import com.telefam.forrum.ui.components.TelefamLogoBadge
import com.telefam.forrum.ui.components.TelefamOrDivider
import com.telefam.forrum.ui.components.TelefamTagline
import com.telefam.forrum.ui.components.TelefamWordmark
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import com.telefam.forrum.ui.theme.TelefamRedBright
import com.telefam.forrum.ui.theme.TelefamRedDeep
import com.telefam.forrum.ui.viewmodel.TelefamUiState

@Composable
fun PhoneAuthScreen(
    uiState: TelefamUiState,
    onOpenCountryPicker: () -> Unit,
    onCloseCountryPicker: () -> Unit,
    onCountrySearchChanged: (String) -> Unit,
    onSelectCountry: (CountryInfo) -> Unit,
    onPhoneNumberChanged: (String) -> Unit,
    onSendOtp: () -> Unit,
    onContinueWithGoogle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    TelefamAuthBackdrop(showFlyingPlane = true, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .widthIn(max = 460.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(22.dp))

            TelefamLogoBadge(size = 86.dp)

            Spacer(modifier = Modifier.height(10.dp))

            TelefamWordmark(fontSize = 44.sp)

            Spacer(modifier = Modifier.height(4.dp))

            TelefamTagline()

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = stringResource(R.string.auth_headline),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            Box(
                modifier = Modifier
                    .width(44.dp)
                    .height(3.5.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(TelefamRed)
            )

            if (!uiState.isOnline) {
                Spacer(modifier = Modifier.height(12.dp))
                OfflineStatusBanner(message = stringResource(R.string.error_no_internet))
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Elevated phone auth card matching Image 2
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(
                        elevation = if (isDark) 8.dp else 18.dp,
                        shape = RoundedCornerShape(28.dp),
                        ambientColor = Color.Black.copy(alpha = if (isDark) 0.5f else 0.08f),
                        spotColor = TelefamRed.copy(alpha = if (isDark) 0.25f else 0.08f)
                    ),
                shape = RoundedCornerShape(28.dp),
                color = if (isDark) Color(0xFF15151B).copy(alpha = 0.96f) else Color.White.copy(alpha = 0.96f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isDark) Color(0xFF2B2B36) else Color.White
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Header row: circular glossy red phone badge + titles
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .shadow(
                                    elevation = 8.dp,
                                    shape = CircleShape,
                                    spotColor = TelefamRed.copy(alpha = 0.45f)
                                )
                                .clip(CircleShape)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(TelefamRedBright, TelefamRed, TelefamRedDeep)
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = LucideIcons.Phone,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.auth_phone_card_title),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.auth_phone_card_subtitle),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    // Country code pill + phone number input
                    val selectCountryDesc = stringResource(R.string.cd_select_country)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            modifier = Modifier
                                .heightIn(min = 52.dp)
                                .clip(RoundedCornerShape(26.dp))
                                .clickable(enabled = !uiState.isAuthBusy, onClick = onOpenCountryPicker)
                                .semantics { contentDescription = selectCountryDesc }
                                .testTag("country_picker_button"),
                            shape = RoundedCornerShape(26.dp),
                            color = if (isDark) Color(0xFF202028) else Color(0xFFF6F7FA),
                            border = BorderStroke(
                                1.dp,
                                if (isDark) Color(0xFF343440) else Color(0xFFDADDE6)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = uiState.selectedCountry.flagEmoji,
                                    fontSize = 20.sp
                                )
                                Text(
                                    text = uiState.selectedCountry.dialCode,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Icon(
                                    imageVector = LucideIcons.ChevronDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        // Phone number pill field
                        val borderColor = if (uiState.phoneError != null) {
                            MaterialTheme.colorScheme.error
                        } else if (isDark) {
                            Color(0xFF343440)
                        } else {
                            Color(0xFFCFD4E2)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .clip(RoundedCornerShape(26.dp))
                                .background(if (isDark) Color(0xFF202028) else Color(0xFFF8F9FC))
                                .border(1.dp, borderColor, RoundedCornerShape(26.dp))
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = LucideIcons.UserFilled,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    if (uiState.phoneNumberInput.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.auth_phone_placeholder),
                                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    BasicTextField(
                                        value = uiState.phoneNumberInput,
                                        onValueChange = onPhoneNumberChanged,
                                        singleLine = true,
                                        enabled = !uiState.isAuthBusy,
                                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        ),
                                        cursorBrush = SolidColor(TelefamRed),
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Phone,
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onDone = {
                                                focusManager.clearFocus()
                                                onSendOtp()
                                            }
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("phone_number_input")
                                    )
                                }
                            }
                        }
                    }

                    if (uiState.phoneError != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        InlineAuthError(errorKind = uiState.phoneError)
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    TelefamGlossyButton(
                        text = stringResource(R.string.auth_send_otp),
                        trailingIcon = LucideIcons.PaperPlaneFilled,
                        isLoading = uiState.isSendingOtp,
                        enabled = !uiState.isAuthBusy,
                        onClick = {
                            focusManager.clearFocus()
                            onSendOtp()
                        },
                        height = 54.dp,
                        testTag = "send_otp_button"
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    TelefamOrDivider()

                    Spacer(modifier = Modifier.height(16.dp))

                    // Outlined red Google Sign-In pill matching Image 2
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .clickable(
                                enabled = !uiState.isAuthBusy,
                                onClick = {
                                    focusManager.clearFocus()
                                    onContinueWithGoogle()
                                }
                            )
                            .testTag("google_sign_in_button"),
                        shape = RoundedCornerShape(26.dp),
                        color = if (isDark) Color(0xFF1A1A22) else Color.White,
                        border = BorderStroke(1.3.dp, TelefamRed)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            if (uiState.isGoogleLoading) {
                                CircularProgressIndicator(
                                    color = TelefamRed,
                                    strokeWidth = 2.4.dp,
                                    modifier = Modifier.size(22.dp)
                                )
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = LucideIcons.GoogleLogo,
                                        contentDescription = stringResource(R.string.cd_google_logo),
                                        tint = Color.Unspecified,
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = stringResource(R.string.auth_continue_google),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom clearance for flying paper plane & crimson waves
            Spacer(modifier = Modifier.height(132.dp))
        }
    }

    if (uiState.countryPickerOpen) {
        CountryPickerSheet(
            selectedCountry = uiState.selectedCountry,
            suggestedCountries = uiState.suggestedCountries,
            query = uiState.countrySearchQuery,
            onQueryChanged = onCountrySearchChanged,
            onSelect = onSelectCountry,
            onDismiss = onCloseCountryPicker
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CountryPickerSheet(
    selectedCountry: CountryInfo,
    suggestedCountries: List<CountryInfo>,
    query: String,
    onQueryChanged: (String) -> Unit,
    onSelect: (CountryInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val filtered = remember(query, suggestedCountries) {
        CountryCatalog.search(query, suggestedCountries)
    }
    val showSuggestedSection = query.isBlank() && suggestedCountries.isNotEmpty()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 360.dp, max = 560.dp)
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.country_picker_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = LucideIcons.X,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = query,
                onValueChange = onQueryChanged,
                placeholder = {
                    Text(
                        text = stringResource(R.string.country_search_placeholder),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = LucideIcons.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { onQueryChanged("") }) {
                            Icon(
                                imageVector = LucideIcons.X,
                                contentDescription = stringResource(R.string.cd_clear_search),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TelefamRed,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    cursorColor = TelefamRed
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("country_search_input")
            )

            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                if (showSuggestedSection) {
                    item(key = "suggested_header") {
                        Text(
                            text = stringResource(R.string.country_suggested_label),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TelefamRed,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                    items(
                        items = suggestedCountries,
                        key = { "suggested_${it.isoCode}" }
                    ) { country ->
                        CountryRow(
                            country = country,
                            selected = country.isoCode == selectedCountry.isoCode,
                            onClick = { onSelect(country) }
                        )
                    }
                    item(key = "all_header") {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 8.dp),
                            color = MaterialTheme.colorScheme.outlineVariant
                        )
                        Text(
                            text = stringResource(R.string.country_all_label),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    }
                }

                items(
                    items = filtered,
                    key = { "country_${it.isoCode}" }
                ) { country ->
                    CountryRow(
                        country = country,
                        selected = country.isoCode == selectedCountry.isoCode,
                        onClick = { onSelect(country) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CountryRow(
    country: CountryInfo,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) TelefamRed.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = country.flagEmoji, fontSize = 22.sp)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = country.name,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
            ),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = country.dialCode,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) TelefamRed else MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = LucideIcons.Check,
                contentDescription = null,
                tint = TelefamRed,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
