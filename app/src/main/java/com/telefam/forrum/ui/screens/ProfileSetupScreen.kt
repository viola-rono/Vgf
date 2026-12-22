package com.telefam.forrum.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.telefam.forrum.data.profile.GenderOption
import com.telefam.forrum.data.profile.PhotoErrorReason
import com.telefam.forrum.data.profile.ProfileValidationError
import com.telefam.forrum.data.profile.ProfileValidator
import com.telefam.forrum.ui.components.AvatarCropDialog
import com.telefam.forrum.ui.components.InlineAuthError
import com.telefam.forrum.ui.components.OfflineStatusBanner
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.StatusSuccess
import com.telefam.forrum.ui.theme.TelefamRed
import com.telefam.forrum.ui.theme.TelefamRedBright
import com.telefam.forrum.ui.viewmodel.TelefamUiState
import com.telefam.forrum.ui.viewmodel.UsernameAvailability

private enum class ProfileSheetField {
    NAME, USERNAME, GENDER, BIO
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSetupScreen(
    uiState: TelefamUiState,
    onBack: () -> Unit,
    onSave: () -> Unit,
    onPhotoPicked: (android.content.Context, android.net.Uri) -> Unit,
    onCancelCrop: () -> Unit,
    onApplyCrop: (scale: Float, offsetXFraction: Float, offsetYFraction: Float) -> Unit,
    onNameChanged: (String) -> Unit,
    onUsernameChanged: (String) -> Unit,
    onDobSelected: (String) -> Unit,
    onGenderSelected: (GenderOption) -> Unit,
    onBioChanged: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var activeSheet by remember { mutableStateOf<ProfileSheetField?>(null) }
    var showDobPicker by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onPhotoPicked(context, uri)
        }
    }

    val backgroundColor = if (isDark) Color(0xFF060608) else MaterialTheme.colorScheme.background
    val cardColor = if (isDark) Color(0xFF141418) else Color.White
    val cardBorder = if (isDark) Color(0xFF22222A) else Color(0xFFE5E7EF)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .widthIn(max = 520.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top Header matching reference image: <   Profile   [Save]
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .height(52.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    enabled = !uiState.isSavingProfile,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .testTag("profile_back_button")
                ) {
                    Icon(
                        imageVector = LucideIcons.ChevronLeft,
                        contentDescription = stringResource(R.string.cd_back),
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(28.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.profile_title),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.align(Alignment.Center)
                )

                Button(
                    onClick = onSave,
                    enabled = !uiState.isSavingProfile && !uiState.isProcessingPhoto,
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = TelefamRedBright,
                        contentColor = Color.White,
                        disabledContainerColor = TelefamRedBright.copy(alpha = 0.5f)
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        horizontal = 20.dp,
                        vertical = 8.dp
                    ),
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .heightIn(min = 42.dp)
                        .testTag("profile_save_button")
                ) {
                    if (uiState.isSavingProfile) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.action_save),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!uiState.isOnline) {
                    Spacer(modifier = Modifier.height(6.dp))
                    OfflineStatusBanner(message = stringResource(R.string.error_no_internet))
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Circular avatar + camera badge matching reference image
                val changePhotoDesc = stringResource(R.string.cd_change_photo)
                Box(
                    modifier = Modifier
                        .size(144.dp)
                        .clickable(enabled = !uiState.isProcessingPhoto && !uiState.isSavingProfile) {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                        .semantics { contentDescription = changePhotoDesc }
                        .testTag("profile_avatar_picker"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(138.dp)
                            .clip(CircleShape)
                            .background(if (isDark) Color(0xFF1A1A22) else Color(0xFFF0F1F5))
                            .border(
                                width = 1.5.dp,
                                color = if (isDark) Color(0xFF2C2C36) else Color(0xFFDDE0E8),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        val preview: Bitmap? = uiState.profileAvatarBitmap
                        when {
                            uiState.isProcessingPhoto -> CircularProgressIndicator(
                                color = TelefamRed,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(28.dp)
                            )
                            preview != null -> {
                                val imageBitmap = remember(preview) { preview.asImageBitmap() }
                                Image(
                                    bitmap = imageBitmap,
                                    contentDescription = stringResource(R.string.cd_profile_photo),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            else -> Icon(
                                imageVector = LucideIcons.UserFilled,
                                contentDescription = stringResource(R.string.cd_profile_photo),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(64.dp)
                            )
                        }
                    }

                    // Bottom-right circular camera badge
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 2.dp, bottom = 2.dp)
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(if (isDark) Color(0xFF1E1E24) else Color(0xFF1D1E24))
                            .border(
                                width = 2.5.dp,
                                color = backgroundColor,
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = LucideIcons.Camera,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (uiState.photoError != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = when (uiState.photoError) {
                            PhotoErrorReason.TOO_LARGE -> stringResource(R.string.error_photo_too_large)
                            PhotoErrorReason.INVALID_FORMAT -> stringResource(R.string.error_photo_invalid)
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.error
                    )
                }

                if (uiState.profileApiError != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    InlineAuthError(errorKind = uiState.profileApiError)
                }

                Spacer(modifier = Modifier.height(30.dp))

                // 5 rounded field cards matching the exact uploaded layout
                ProfileFieldRowCard(
                    label = stringResource(R.string.profile_field_name),
                    value = uiState.profileName,
                    placeholder = stringResource(R.string.profile_placeholder_name),
                    errorText = uiState.profileFieldErrors["name"]?.let { validationText(it) },
                    cardColor = cardColor,
                    borderColor = cardBorder,
                    onClick = { activeSheet = ProfileSheetField.NAME },
                    testTag = "profile_row_name"
                )

                Spacer(modifier = Modifier.height(12.dp))

                val usernameSubtitle = when (uiState.usernameAvailability) {
                    UsernameAvailability.CHECKING -> stringResource(R.string.username_checking)
                    UsernameAvailability.AVAILABLE -> stringResource(R.string.username_available)
                    UsernameAvailability.TAKEN -> stringResource(R.string.username_taken)
                    UsernameAvailability.IDLE -> null
                }
                ProfileFieldRowCard(
                    label = stringResource(R.string.profile_field_username),
                    value = uiState.profileUsername,
                    placeholder = stringResource(R.string.profile_placeholder_username),
                    statusHint = usernameSubtitle,
                    statusColor = when (uiState.usernameAvailability) {
                        UsernameAvailability.AVAILABLE -> StatusSuccess
                        UsernameAvailability.TAKEN -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    errorText = uiState.profileFieldErrors["username"]?.let { validationText(it) },
                    cardColor = cardColor,
                    borderColor = cardBorder,
                    onClick = { activeSheet = ProfileSheetField.USERNAME },
                    testTag = "profile_row_username"
                )

                Spacer(modifier = Modifier.height(12.dp))

                val dobDisplay = remember(uiState.profileDobIso) {
                    ProfileValidator.formatIsoForDisplay(uiState.profileDobIso)
                }
                ProfileFieldRowCard(
                    label = stringResource(R.string.profile_field_dob),
                    value = dobDisplay,
                    placeholder = stringResource(R.string.profile_placeholder_dob),
                    errorText = uiState.profileFieldErrors["dob"]?.let { validationText(it) },
                    cardColor = cardColor,
                    borderColor = cardBorder,
                    onClick = { showDobPicker = true },
                    testTag = "profile_row_dob"
                )

                Spacer(modifier = Modifier.height(12.dp))

                ProfileFieldRowCard(
                    label = stringResource(R.string.profile_field_gender),
                    value = uiState.profileGender?.let { genderLabel(it) }.orEmpty(),
                    placeholder = stringResource(R.string.profile_placeholder_gender),
                    cardColor = cardColor,
                    borderColor = cardBorder,
                    onClick = { activeSheet = ProfileSheetField.GENDER },
                    testTag = "profile_row_gender"
                )

                Spacer(modifier = Modifier.height(12.dp))

                ProfileFieldRowCard(
                    label = stringResource(R.string.profile_field_bio),
                    value = uiState.profileBio,
                    placeholder = stringResource(R.string.profile_placeholder_bio),
                    errorText = uiState.profileFieldErrors["bio"]?.let { validationText(it) },
                    maxLines = 2,
                    cardColor = cardColor,
                    borderColor = cardBorder,
                    onClick = { activeSheet = ProfileSheetField.BIO },
                    testTag = "profile_row_bio"
                )

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }

    // Crop modal triggered right after Photo Picker decodes valid bytes
    val pendingCrop = uiState.pendingCropBitmap
    if (pendingCrop != null) {
        AvatarCropDialog(
            bitmap = pendingCrop,
            onCancel = onCancelCrop,
            onApplyCrop = onApplyCrop
        )
    }

    // Date of Birth picker strictly bounded to 13..120 years old
    if (showDobPicker) {
        val maxMillis = remember { ProfileValidator.maxAllowedDobMillis() }
        val minMillis = remember { ProfileValidator.minAllowedDobMillis() }
        val initialMillis = remember(uiState.profileDobIso) {
            ProfileValidator.parseIsoToMillis(uiState.profileDobIso) ?: maxMillis
        }
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialMillis,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                    return utcTimeMillis in minMillis..maxMillis
                }
            }
        )
        DatePickerDialog(
            onDismissRequest = { showDobPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            onDobSelected(ProfileValidator.formatMillisToIso(millis))
                        }
                        showDobPicker = false
                    },
                    modifier = Modifier.testTag("dob_confirm_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_done),
                        color = TelefamRed,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDobPicker = false }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    // Field edit bottom sheets
    when (activeSheet) {
        ProfileSheetField.NAME -> TextEditSheet(
            title = stringResource(R.string.profile_field_name),
            value = uiState.profileName,
            maxLength = ProfileValidator.MAX_NAME_LEN,
            singleLine = true,
            errorText = uiState.profileFieldErrors["name"]?.let { validationText(it) },
            onValueChange = onNameChanged,
            onDismiss = { activeSheet = null }
        )
        ProfileSheetField.USERNAME -> TextEditSheet(
            title = stringResource(R.string.profile_field_username),
            value = uiState.profileUsername,
            maxLength = ProfileValidator.MAX_USERNAME_LEN,
            singleLine = true,
            statusHint = when (uiState.usernameAvailability) {
                UsernameAvailability.CHECKING -> stringResource(R.string.username_checking)
                UsernameAvailability.AVAILABLE -> stringResource(R.string.username_available)
                UsernameAvailability.TAKEN -> stringResource(R.string.username_taken)
                UsernameAvailability.IDLE -> null
            },
            statusColor = when (uiState.usernameAvailability) {
                UsernameAvailability.AVAILABLE -> StatusSuccess
                UsernameAvailability.TAKEN -> MaterialTheme.colorScheme.error
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            errorText = uiState.profileFieldErrors["username"]?.let { validationText(it) },
            onValueChange = onUsernameChanged,
            onDismiss = { activeSheet = null }
        )
        ProfileSheetField.GENDER -> GenderSelectSheet(
            selected = uiState.profileGender,
            onSelect = {
                onGenderSelected(it)
                activeSheet = null
            },
            onDismiss = { activeSheet = null }
        )
        ProfileSheetField.BIO -> TextEditSheet(
            title = stringResource(R.string.profile_field_bio),
            value = uiState.profileBio,
            maxLength = ProfileValidator.MAX_BIO_LEN,
            singleLine = false,
            errorText = uiState.profileFieldErrors["bio"]?.let { validationText(it) },
            onValueChange = onBioChanged,
            onDismiss = { activeSheet = null }
        )
        null -> Unit
    }
}

@Composable
private fun ProfileFieldRowCard(
    label: String,
    value: String,
    placeholder: String,
    cardColor: Color,
    borderColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    statusHint: String? = null,
    statusColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    errorText: String? = null,
    maxLines: Int = 1,
    testTag: String
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(18.dp),
        color = cardColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (errorText != null) MaterialTheme.colorScheme.error else borderColor
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!statusHint.isNullOrBlank()) {
                        Text(
                            text = statusHint,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = statusColor
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = value.ifBlank { placeholder },
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 17.sp,
                        fontWeight = if (value.isNotBlank()) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (value.isNotBlank()) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                    },
                    maxLines = maxLines,
                    overflow = TextOverflow.Ellipsis
                )
                if (!errorText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = errorText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Icon(
                imageVector = LucideIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TextEditSheet(
    title: String,
    value: String,
    maxLength: Int,
    singleLine: Boolean,
    statusHint: String? = null,
    statusColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    errorText: String? = null,
    onValueChange: (String) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(
                        text = stringResource(R.string.action_done),
                        color = TelefamRed,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedTextField(
                value = value,
                onValueChange = { next -> onValueChange(next.take(maxLength)) },
                singleLine = singleLine,
                minLines = if (singleLine) 1 else 3,
                maxLines = if (singleLine) 1 else 5,
                isError = errorText != null,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TelefamRed,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    cursorColor = TelefamRed
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_sheet_input")
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = errorText ?: statusHint.orEmpty(),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = if (errorText != null) MaterialTheme.colorScheme.error else statusColor
                )
                Text(
                    text = "${value.length} / $maxLength",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (value.length >= maxLength) {
                        TelefamRed
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GenderSelectSheet(
    selected: GenderOption?,
    onSelect: (GenderOption) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = stringResource(R.string.profile_field_gender),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 12.dp)
            )
            GenderOption.entries.forEach { option ->
                val isSelected = option == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) TelefamRed.copy(alpha = 0.10f) else Color.Transparent)
                        .clickable { onSelect(option) }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                        .testTag("gender_option_${option.wireValue}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = genderLabel(option),
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = LucideIcons.Check,
                            contentDescription = null,
                            tint = TelefamRed,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun genderLabel(option: GenderOption): String = when (option) {
    GenderOption.MALE -> stringResource(R.string.gender_male)
    GenderOption.FEMALE -> stringResource(R.string.gender_female)
    GenderOption.NON_BINARY -> stringResource(R.string.gender_non_binary)
    GenderOption.PREFER_NOT_TO_SAY -> stringResource(R.string.gender_prefer_not_say)
}

@Composable
private fun validationText(error: ProfileValidationError): String = when (error) {
    ProfileValidationError.INVALID_NAME -> stringResource(R.string.error_profile_name)
    ProfileValidationError.INVALID_USERNAME -> stringResource(R.string.error_profile_username)
    ProfileValidationError.RESERVED_USERNAME -> stringResource(R.string.error_profile_username_reserved)
    ProfileValidationError.USERNAME_TAKEN -> stringResource(R.string.username_taken)
    ProfileValidationError.DOB_INVALID -> stringResource(R.string.error_profile_dob_invalid)
    ProfileValidationError.DOB_UNDER_13 -> stringResource(R.string.error_profile_dob_age)
    ProfileValidationError.BIO_TOO_LONG -> stringResource(R.string.error_profile_bio)
}
