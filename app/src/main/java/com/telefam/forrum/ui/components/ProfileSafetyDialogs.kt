package com.telefam.forrum.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.telefam.forrum.data.profile.ReportDialogState
import com.telefam.forrum.data.profile.ReportReason
import com.telefam.forrum.data.profile.ReportStep
import com.telefam.forrum.data.profile.UserProfileValidator
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.StatusSuccess
import com.telefam.forrum.ui.theme.TelefamRed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileOverflowMenuSheet(
    isBlockedByViewer: Boolean,
    hasNickname: Boolean,
    canCopyLink: Boolean,
    onCopyLink: () -> Unit,
    onGiveNickname: () -> Unit,
    onToggleBlock: () -> Unit,
    onReport: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier.testTag("profile_overflow_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (canCopyLink) {
                MenuSheetActionRow(
                    icon = LucideIcons.Link2,
                    label = "Copy Profile Link",
                    tint = MaterialTheme.colorScheme.onSurface,
                    tag = "menu_copy_profile_link",
                    onClick = {
                        onDismiss()
                        onCopyLink()
                    }
                )
            }
            MenuSheetActionRow(
                icon = LucideIcons.Tag,
                label = if (hasNickname) "Edit Nickname" else "Give Nickname",
                tint = MaterialTheme.colorScheme.onSurface,
                tag = "menu_give_nickname",
                onClick = {
                    onDismiss()
                    onGiveNickname()
                }
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(vertical = 4.dp)
            )
            MenuSheetActionRow(
                icon = LucideIcons.Ban,
                label = if (isBlockedByViewer) "Unblock" else "Block",
                tint = TelefamRed,
                tag = "menu_block_user",
                onClick = {
                    onDismiss()
                    onToggleBlock()
                }
            )
            MenuSheetActionRow(
                icon = LucideIcons.Flag,
                label = "Report",
                tint = TelefamRed,
                tag = "menu_report_user",
                onClick = {
                    onDismiss()
                    onReport()
                }
            )
        }
    }
}

@Composable
private fun MenuSheetActionRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    tag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = tint
        )
    }
}

@Composable
fun NicknameEditorDialog(
    realDisplayName: String,
    currentNickname: String?,
    onSave: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(currentNickname) { mutableStateOf(currentNickname.orEmpty()) }
    val sanitized = remember(draft) { UserProfileValidator.sanitizeNickname(draft) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Nickname",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = realDisplayName,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= UserProfileValidator.MAX_NICKNAME_LENGTH + 4) draft = it },
                    singleLine = true,
                    placeholder = { Text("Only visible to you") },
                    supportingText = {
                        Text("${sanitized.length}/${UserProfileValidator.MAX_NICKNAME_LENGTH}")
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("nickname_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(sanitized) },
                enabled = sanitized.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = TelefamRed, contentColor = Color.White),
                shape = RoundedCornerShape(50),
                modifier = Modifier.height(48.dp).testTag("nickname_save_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!currentNickname.isNullOrBlank()) {
                    TextButton(
                        onClick = onClear,
                        modifier = Modifier.height(48.dp).testTag("nickname_clear_button")
                    ) {
                        Text("Remove", color = TelefamRed)
                    }
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Cancel")
                }
            }
        }
    )
}

@Composable
fun BlockConfirmDialog(
    displayName: String,
    isBlocked: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (isBlocked) "Unblock $displayName?" else "Block $displayName?",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = TelefamRed,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(50),
                modifier = Modifier.height(48.dp).testTag("block_confirm_button")
            ) {
                Text(if (isBlocked) "Unblock" else "Block")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.height(48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportUserSheet(
    state: ReportDialogState,
    onSelectReason: (ReportReason) -> Unit,
    onImpersonatedUsernameChange: (String) -> Unit,
    onVerifyImpersonatedUsername: () -> Unit,
    onDetailsChange: (String) -> Unit,
    onNextStep: () -> Unit,
    onBackStep: () -> Unit,
    onSubmit: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        modifier = Modifier.testTag("report_user_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (state.step == ReportStep.IMPERSONATION_USERNAME || state.step == ReportStep.DETAILS) {
                    androidx.compose.material3.IconButton(onClick = onBackStep) {
                        Icon(LucideIcons.ChevronLeft, contentDescription = "Back")
                    }
                }
                Text(
                    text = "Report @${state.targetUsername}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                androidx.compose.material3.IconButton(onClick = onDismiss) {
                    Icon(LucideIcons.X, contentDescription = "Close")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            AnimatedContent(
                targetState = state.step,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "report_step"
            ) { step ->
                when (step) {
                    ReportStep.REASON -> {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ReportReason.entries.forEach { reason ->
                                Surface(
                                    onClick = { onSelectReason(reason) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = BorderStroke(
                                        1.dp,
                                        if (state.selectedReason == reason) TelefamRed
                                        else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("report_reason_${reason.wireValue}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = reason.label,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = LucideIcons.ChevronRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    ReportStep.IMPERSONATION_USERNAME -> {
                        val validFormat = UserProfileValidator.isValidUsername(state.impersonatedUsername)
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(
                                text = "Impersonated username",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            OutlinedTextField(
                                value = state.impersonatedUsername,
                                onValueChange = onImpersonatedUsernameChange,
                                prefix = { Text("@") },
                                singleLine = true,
                                placeholder = { Text("username") },
                                trailingIcon = {
                                    if (state.isCheckingUsername) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    } else if (state.impersonatedLookupExists == true) {
                                        Icon(LucideIcons.CheckCircle2, contentDescription = null, tint = StatusSuccess)
                                    }
                                },
                                isError = state.errorMessage != null,
                                supportingText = {
                                    when {
                                        state.errorMessage != null -> Text(state.errorMessage)
                                        state.impersonatedLookupExists == true -> Text("Account found", color = StatusSuccess)
                                        state.impersonatedLookupExists == false -> Text("External / not found")
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("report_impersonated_input")
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = onVerifyImpersonatedUsername,
                                    enabled = validFormat && !state.isCheckingUsername,
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Text("Check")
                                }
                                Button(
                                    onClick = onNextStep,
                                    enabled = validFormat,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = TelefamRed,
                                        contentColor = Color.White
                                    ),
                                    shape = RoundedCornerShape(50),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("report_next_button")
                                ) {
                                    Text("Next")
                                }
                            }
                        }
                    }

                    ReportStep.DETAILS -> {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(
                                    text = buildString {
                                        append(state.selectedReason?.label.orEmpty())
                                        if (state.selectedReason == ReportReason.IMPERSONATION && state.impersonatedUsername.isNotBlank()) {
                                            append(" · @${UserProfileValidator.sanitizeUsernameCandidate(state.impersonatedUsername)}")
                                        }
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                            OutlinedTextField(
                                value = state.details,
                                onValueChange = onDetailsChange,
                                minLines = 3,
                                maxLines = 5,
                                placeholder = { Text("Details (optional)") },
                                supportingText = {
                                    Text("${state.details.length}/${UserProfileValidator.MAX_REPORT_DETAILS_LENGTH}")
                                },
                                isError = state.errorMessage != null,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("report_details_input")
                            )
                            if (state.errorMessage != null) {
                                Text(
                                    text = state.errorMessage,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Button(
                                onClick = onSubmit,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TelefamRed,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .testTag("report_submit_button")
                            ) {
                                Text("Submit Report", fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    ReportStep.SUBMITTING -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 36.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = TelefamRed)
                        }
                    }

                    ReportStep.SUCCESS -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(StatusSuccess.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = LucideIcons.CheckCircle2,
                                    contentDescription = null,
                                    tint = StatusSuccess,
                                    modifier = Modifier.size(34.dp)
                                )
                            }
                            Text(
                                text = "Report Submitted",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            state.reportId?.let { ref ->
                                Text(
                                    text = "Ref: ${ref.take(8).uppercase()}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(
                                onClick = onDismiss,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TelefamRed,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("report_done_button")
                            ) {
                                Text("Done")
                            }
                        }
                    }

                    ReportStep.OFFLINE -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = LucideIcons.WifiOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = "No Internet",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Button(
                                onClick = onSubmit,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = TelefamRed,
                                    contentColor = Color.White
                                ),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("report_retry_button")
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                }
            }
        }
    }
}
