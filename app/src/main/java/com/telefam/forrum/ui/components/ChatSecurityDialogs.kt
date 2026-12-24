package com.telefam.forrum.ui.components

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.telefam.forrum.data.chat.ChatMessageEntity
import com.telefam.forrum.data.chat.PinBackupCrypto
import com.telefam.forrum.data.chat.QrCodeHelper
import com.telefam.forrum.data.chat.SafetyNumberInfo
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import kotlinx.coroutines.delay
import java.security.KeyPair
import java.util.concurrent.Executors

@Composable
fun SafetyNumberDialog(
    info: SafetyNumberInfo,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = {
            Icon(
                imageVector = LucideIcons.ShieldCheckOutline,
                contentDescription = null,
                tint = Color(0xFF10B981),
                modifier = Modifier.size(32.dp)
            )
        },
        title = { Text(info.peerDisplayName, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val rows = info.formattedGroups.chunked(3)
                rows.forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        row.forEach { group ->
                            Text(
                                text = group,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("OK", fontWeight = FontWeight.Bold) }
        }
    )
}

@Composable
fun DisappearingMessagesDialog(
    currentTtlSec: Int,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        0 to "Off",
        86_400 to "24 hours",
        604_800 to "7 days",
        2_592_000 to "30 days"
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = { Icon(LucideIcons.Timer, contentDescription = null, tint = TelefamRed) },
        title = { Text("Disappearing messages", fontWeight = FontWeight.Bold) },
        text = {
            Column {
                options.forEach { (ttl, label) ->
                    val selected = currentTtlSec == ttl
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onSelect(ttl)
                                onDismiss()
                            }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(label, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        if (selected) {
                            Icon(LucideIcons.Check, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatMediaHistorySheet(
    messages: List<ChatMessageEntity>,
    onDismiss: () -> Unit
) {
    var tab by remember { mutableStateOf("media") }
    val mediaItems = remember(messages) {
        messages.filter { !it.isViewOnce && it.contentKind in setOf("gif", "sticker", "clip") && !it.mediaUrl.isNullOrBlank() }
    }
    val linkItems = remember(messages) {
        messages.filter { it.bodyText.contains("https://") || it.bodyText.contains("http://") }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(min = 320.dp, max = 500.dp).padding(horizontal = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("media" to "Media", "links" to "Links", "docs" to "Docs").forEach { (k, label) ->
                    val sel = tab == k
                    Surface(
                        color = if (sel) TelefamRed else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).clickable { tab = k }
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 18.dp)) {
                            Text(label, color = if (sel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            when (tab) {
                "media" -> if (mediaItems.isEmpty()) EmptyHistoryIcon() else LazyColumn {
                    items(mediaItems, key = { it.clientMessageId }) { m ->
                        Text(m.contentKind.uppercase(), modifier = Modifier.padding(vertical = 10.dp), fontWeight = FontWeight.Medium)
                        HorizontalDivider()
                    }
                }
                "links" -> if (linkItems.isEmpty()) EmptyHistoryIcon() else LazyColumn {
                    items(linkItems, key = { it.clientMessageId }) { m ->
                        Text(m.bodyText, modifier = Modifier.padding(vertical = 10.dp), maxLines = 2)
                        HorizontalDivider()
                    }
                }
                else -> EmptyHistoryIcon()
            }
        }
    }
}

@Composable
private fun EmptyHistoryIcon() {
    Box(modifier = Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
        Icon(LucideIcons.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(34.dp))
    }
}

@Composable
fun PinBackupDialog(
    isBusy: Boolean,
    errorText: String?,
    onSavePin: (String) -> Unit,
    onResetPin: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    val valid = PinBackupCrypto.isValidPin(pin) && pin == confirmPin

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        icon = { Icon(LucideIcons.KeyRound, contentDescription = null, tint = TelefamRed) },
        title = { Text("Backup PIN", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) pin = it },
                    label = { Text("6–12 digits") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) confirmPin = it },
                    label = { Text("Confirm PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!errorText.isNullOrBlank()) {
                    Text(errorText, color = TelefamRed, style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = onResetPin, enabled = !isBusy) {
                    Text("Reset PIN", color = TelefamRed)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSavePin(pin) },
                enabled = valid && !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = TelefamRed)
            ) {
                if (isBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                else Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun PinRestorePromptScreen(
    isBusy: Boolean,
    errorText: String?,
    onRestore: (String) -> Unit,
    onReset: () -> Unit,
    onSkip: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = TelefamRed.copy(alpha = 0.12f),
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(LucideIcons.KeyRound, contentDescription = null, tint = TelefamRed, modifier = Modifier.size(32.dp))
                }
            }
            Text("Enter Backup PIN", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = pin,
                onValueChange = { if (it.length <= 12 && it.all(Char::isDigit)) pin = it },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                singleLine = true,
                placeholder = { Text("PIN") },
                modifier = Modifier.fillMaxWidth()
            )
            if (!errorText.isNullOrBlank()) {
                Text(errorText, color = TelefamRed, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
            }
            Button(
                onClick = { onRestore(pin) },
                enabled = PinBackupCrypto.isValidPin(pin) && !isBusy,
                colors = ButtonDefaults.buttonColors(containerColor = TelefamRed),
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)
            ) {
                if (isBusy) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                else Text("Restore", fontWeight = FontWeight.Bold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                TextButton(onClick = onReset, enabled = !isBusy) { Text("Reset", color = TelefamRed) }
                TextButton(onClick = onSkip, enabled = !isBusy) { Text("Skip") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkedDevicesSheet(
    onCreateSession: suspend () -> Result<Pair<String, KeyPair>>,
    onPollSession: suspend (String, KeyPair) -> Result<Int?>,
    onApproveScannedQr: suspend (String) -> Result<Unit>,
    onFeedback: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var mode by remember { mutableStateOf("show") }
    var qrPayload by remember { mutableStateOf<String?>(null) }
    var keyPair by remember { mutableStateOf<KeyPair?>(null) }
    var hasCameraPerm by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var scannedOnce by remember { mutableStateOf(false) }

    val camLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPerm = granted
    }

    LaunchedEffect(mode) {
        if (mode == "show" && qrPayload == null) {
            onCreateSession().onSuccess { (payload, kp) ->
                qrPayload = payload
                keyPair = kp
            }
        }
        if (mode == "scan" && !hasCameraPerm) {
            camLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(qrPayload, keyPair) {
        val raw = qrPayload ?: return@LaunchedEffect
        val kp = keyPair ?: return@LaunchedEffect
        val token = QrCodeHelper.parseQrPayload(raw)?.first ?: return@LaunchedEffect
        repeat(45) {
            delay(3_000L)
            val count = onPollSession(token, kp).getOrNull()
            if (count != null) {
                onFeedback("Synced $count messages")
                onDismiss()
                return@LaunchedEffect
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("show" to "Show QR", "scan" to "Scan QR").forEach { (k, label) ->
                    val sel = mode == k
                    if (sel) {
                        Button(onClick = { mode = k }, colors = ButtonDefaults.buttonColors(containerColor = TelefamRed)) {
                            Text(label)
                        }
                    } else {
                        OutlinedButton(onClick = { mode = k }) { Text(label) }
                    }
                }
            }

            if (mode == "show") {
                val bmp = remember(qrPayload) {
                    qrPayload?.let { runCatching { QrCodeHelper.generateQrBitmap(it, 520) }.getOrNull() }
                }
                if (bmp != null) {
                    Surface(shape = RoundedCornerShape(18.dp), color = Color.White, shadowElevation = 2.dp) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Link QR code",
                            modifier = Modifier.size(220.dp).padding(12.dp)
                        )
                    }
                } else {
                    Box(modifier = Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = TelefamRed)
                    }
                }
            } else {
                if (hasCameraPerm) {
                    var pendingQr by remember { mutableStateOf<String?>(null) }
                    LaunchedEffect(pendingQr) {
                        val code = pendingQr ?: return@LaunchedEffect
                        onApproveScannedQr(code)
                            .onSuccess { onFeedback("Device linked"); onDismiss() }
                            .onFailure { onFeedback("QR expired"); scannedOnce = false; pendingQr = null }
                    }
                    QrCameraScanner(
                        onCodeDetected = { raw ->
                            if (!scannedOnce && raw.startsWith("telefam://link?")) {
                                scannedOnce = true
                                pendingQr = raw
                            }
                        }
                    )
                } else {
                    Box(modifier = Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                        Button(onClick = { camLauncher.launch(Manifest.permission.CAMERA) }) {
                            Text("Allow Camera")
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun QrCameraScanner(onCodeDetected: (String) -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val context = LocalContext.current
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }

    DisposableEffect(Unit) {
        onDispose {
            executor.shutdown()
            scanner.close()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage != null) {
                        val input = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                        scanner.process(input)
                            .addOnSuccessListener { barcodes ->
                                val raw = barcodes.firstOrNull()?.rawValue
                                if (!raw.isNullOrBlank()) onCodeDetected(raw)
                            }
                            .addOnCompleteListener { imageProxy.close() }
                    } else {
                        imageProxy.close()
                    }
                }
                runCatching {
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }
            }, ContextCompat.getMainExecutor(context))
            previewView
        },
        modifier = Modifier
            .size(240.dp)
            .clip(RoundedCornerShape(18.dp))
    )
}

@Composable
fun ChatsSettingsScreen(
    onBack: () -> Unit,
    onOpenPinBackup: () -> Unit,
    onOpenLinkedDevices: () -> Unit,
    onComingSoon: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(LucideIcons.ChevronLeft, contentDescription = "Back", tint = MaterialTheme.colorScheme.onBackground)
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text("Settings", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            item {
                SettingsRow(icon = LucideIcons.KeyRound, title = "Backup PIN", badge = null, onClick = onOpenPinBackup)
                SettingsRow(icon = LucideIcons.QrCode, title = "Linked Devices", badge = null, onClick = onOpenLinkedDevices)
                SettingsRow(icon = LucideIcons.Bell, title = "Notifications", badge = "Coming Soon", onClick = onComingSoon)
                SettingsRow(icon = LucideIcons.Lock, title = "Privacy", badge = "Coming Soon", onClick = onComingSoon)
                SettingsRow(icon = LucideIcons.FolderOpen, title = "Storage", badge = "Coming Soon", onClick = onComingSoon)
            }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    badge: String?,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = if (badge == null) TelefamRed else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f)
        )
        if (badge != null) {
            Text(badge, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Icon(LucideIcons.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f), modifier = Modifier.padding(start = 54.dp))
}
