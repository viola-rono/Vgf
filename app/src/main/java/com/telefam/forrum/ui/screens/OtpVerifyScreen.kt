package com.telefam.forrum.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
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
import com.telefam.forrum.ui.viewmodel.TelefamUiState
import java.util.Locale

@Composable
fun OtpVerifyScreen(
    uiState: TelefamUiState,
    onOtpChanged: (String) -> Unit,
    onVerifyOtp: () -> Unit,
    onResendOtp: () -> Unit,
    onChangePhoneNumber: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onChangePhoneNumber() }

    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    TelefamAuthBackdrop(showFlyingPlane = false, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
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

            Spacer(modifier = Modifier.height(28.dp))

            Text(
                text = stringResource(R.string.otp_sent_prefix),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = uiState.pendingPhoneDisplay.ifBlank { uiState.pendingPhoneE164 },
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 24.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFeatureSettings = "tnum"
                ),
                color = TelefamRed,
                textAlign = TextAlign.Center
            )

            if (!uiState.isOnline) {
                Spacer(modifier = Modifier.height(14.dp))
                OfflineStatusBanner(message = stringResource(R.string.error_no_internet))
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Six individual rounded OTP boxes matching Image 2
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { runCatching { focusRequester.requestFocus() } }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val code = uiState.otpDigits
                    for (index in 0 until 6) {
                        val digit = code.getOrNull(index)
                        val isFocusedSlot = index == code.length.coerceAtMost(5)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(0.92f)
                                .shadow(
                                    elevation = if (isDark) 0.dp else 4.dp,
                                    shape = RoundedCornerShape(14.dp),
                                    ambientColor = Color.Black.copy(alpha = 0.06f),
                                    spotColor = Color.Black.copy(alpha = 0.06f)
                                )
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isDark) Color(0xFF1A1A22) else Color.White
                                )
                                .border(
                                    width = if (isFocusedSlot) 1.8.dp else 1.2.dp,
                                    color = when {
                                        uiState.otpError != null -> MaterialTheme.colorScheme.error
                                        isFocusedSlot -> TelefamRed
                                        isDark -> Color(0xFF343442)
                                        else -> Color(0xFFCDD2DF)
                                    },
                                    shape = RoundedCornerShape(14.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (digit != null) {
                                Text(
                                    text = digit.toString(),
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(9.dp)
                                        .clip(CircleShape)
                                        .background(
                                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
                                        )
                                )
                            }
                        }
                    }
                }

                // Underlying accessible text input capturing paste, autofill, and keyboard entry
                BasicTextField(
                    value = uiState.otpDigits,
                    onValueChange = { value ->
                        onOtpChanged(value)
                        if (value.filter { it.isDigit() }.length == 6) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                    singleLine = true,
                    enabled = !uiState.isAuthBusy,
                    cursorBrush = SolidColor(Color.Transparent),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.NumberPassword,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            onVerifyOtp()
                        }
                    ),
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(0.01f)
                        .focusRequester(focusRequester)
                        .testTag("otp_code_input")
                )
            }

            if (uiState.otpError != null) {
                Spacer(modifier = Modifier.height(14.dp))
                InlineAuthError(errorKind = uiState.otpError)
            }

            Spacer(modifier = Modifier.height(26.dp))

            TelefamGlossyButton(
                text = stringResource(R.string.otp_verify),
                trailingIcon = LucideIcons.Check,
                isLoading = uiState.isVerifyingOtp,
                enabled = !uiState.isAuthBusy,
                onClick = {
                    focusManager.clearFocus()
                    onVerifyOtp()
                },
                height = 56.dp,
                testTag = "verify_otp_button"
            )

            Spacer(modifier = Modifier.height(22.dp))

            // Countdown timer / resend action
            if (uiState.resendSecondsRemaining > 0) {
                val mins = uiState.resendSecondsRemaining / 60
                val secs = uiState.resendSecondsRemaining % 60
                val formattedTime = String.format(Locale.US, "%02d:%02d", mins, secs)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = stringResource(R.string.otp_resend_in) + " ",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = TelefamRed
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !uiState.isAuthBusy, onClick = onResendOtp)
                        .padding(horizontal = 16.dp)
                        .testTag("resend_otp_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(R.string.otp_resend_action),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = TelefamRed
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            TelefamOrDivider()

            Spacer(modifier = Modifier.height(12.dp))

            // Change phone number action matching Image 2
            Row(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(enabled = !uiState.isAuthBusy, onClick = onChangePhoneNumber)
                    .padding(horizontal = 16.dp)
                    .testTag("change_phone_button"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = LucideIcons.RefreshCw,
                    contentDescription = null,
                    tint = TelefamRed,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.otp_change_phone),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = TelefamRed
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Security trust notice matching Image 2
            val shieldDesc = stringResource(R.string.cd_shield_check)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
                modifier = Modifier.semantics(mergeDescendants = true) {
                    contentDescription = shieldDesc
                }
            ) {
                Box(
                    modifier = Modifier.size(38.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = LucideIcons.ShieldCheckFilled,
                        contentDescription = null,
                        tint = TelefamRed,
                        modifier = Modifier.size(36.dp)
                    )
                    Icon(
                        imageVector = LucideIcons.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.otp_security_notice),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f)
                )
            }

            Spacer(modifier = Modifier.height(132.dp))
        }
    }
}
