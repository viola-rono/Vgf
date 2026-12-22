package com.telefam.forrum.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.telefam.forrum.data.auth.AuthErrorKind
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import com.telefam.forrum.ui.theme.TelefamRedBright
import com.telefam.forrum.ui.theme.TelefamRedDeep
import com.telefam.forrum.ui.theme.TelefamRedWaveDeep
import com.telefam.forrum.ui.theme.TelefamRedWaveMid
import com.telefam.forrum.ui.theme.TelefamRedWaveTop

@Composable
fun TelefamLogoBadge(
    size: Dp = 84.dp,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(size * 0.25f)
    Box(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = 16.dp,
                shape = shape,
                ambientColor = TelefamRed.copy(alpha = 0.45f),
                spotColor = TelefamRed.copy(alpha = 0.45f)
            )
            .clip(shape)
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_telefam_logo_3d),
            contentDescription = stringResource(R.string.cd_telefam_logo),
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
fun TelefamWordmark(
    fontSize: TextUnit = 38.sp,
    modifier: Modifier = Modifier
) {
    val teleColor = MaterialTheme.colorScheme.onBackground
    Text(
        text = buildAnnotatedString {
            withStyle(SpanStyle(color = teleColor, fontWeight = FontWeight.ExtraBold)) {
                append(stringResource(R.string.brand_tele))
            }
            withStyle(SpanStyle(color = TelefamRed, fontWeight = FontWeight.ExtraBold)) {
                append(stringResource(R.string.brand_fam))
            }
        },
        style = MaterialTheme.typography.displayMedium.copy(
            fontSize = fontSize,
            lineHeight = fontSize * 1.1f,
            letterSpacing = (-0.9).sp
        ),
        modifier = modifier
    )
}

@Composable
fun TelefamTagline(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(1.5.dp)
                .background(TelefamRed.copy(alpha = 0.85f))
        )
        Text(
            text = stringResource(R.string.auth_tagline),
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp
            ),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.82f),
            modifier = Modifier.padding(horizontal = 10.dp)
        )
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(1.5.dp)
                .background(TelefamRed.copy(alpha = 0.85f))
        )
    }
}

@Composable
fun TelefamOrDivider(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
        )
        Text(
            text = stringResource(R.string.auth_or),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp)
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
        )
    }
}

@Composable
fun TelefamGlossyButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: ImageVector? = null,
    isLoading: Boolean = false,
    enabled: Boolean = true,
    height: Dp = 56.dp,
    testTag: String = "primary_button"
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !isLoading) 0.985f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "button_scale"
    )
    val shape = RoundedCornerShape(height / 2)
    val active = enabled && !isLoading

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .scale(scale)
            .shadow(
                elevation = if (active) 10.dp else 0.dp,
                shape = shape,
                ambientColor = TelefamRed.copy(alpha = 0.45f),
                spotColor = TelefamRed.copy(alpha = 0.45f)
            )
            .clip(shape)
            .background(
                brush = Brush.verticalGradient(
                    colors = if (active) {
                        listOf(TelefamRedBright, TelefamRed, TelefamRedDeep)
                    } else {
                        listOf(
                            TelefamRed.copy(alpha = 0.55f),
                            TelefamRedDeep.copy(alpha = 0.55f)
                        )
                    }
                )
            )
            .border(
                width = 0.5.dp,
                color = Color.White.copy(alpha = if (active) 0.28f else 0.1f),
                shape = shape
            )
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(color = Color.White),
                enabled = active,
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    ),
                    color = Color.White
                )
                if (trailingIcon != null) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = trailingIcon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun TelefamAuthBackdrop(
    showFlyingPlane: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val bgTop = if (isDark) Color(0xFF0A0A0D) else Color(0xFFFFFFFF)
    val bgMid = if (isDark) Color(0xFF14070A) else Color(0xFFFFF2F4)
    val ambientBlob = if (isDark) Color(0xFF450712).copy(alpha = 0.35f) else Color(0xFFFFD6DD).copy(alpha = 0.52f)
    val floatingPlaneColor = if (isDark) Color(0xFFE60023).copy(alpha = 0.22f) else Color(0xFFF68A9B).copy(alpha = 0.40f)

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height

            // Base vertical atmosphere
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(bgTop, bgMid, bgTop)
                )
            )

            // Soft circular ambient accents matching reference layout
            drawCircle(
                color = ambientBlob,
                radius = w * 0.14f,
                center = Offset(w * 0.04f, h * 0.24f)
            )
            drawCircle(
                color = ambientBlob,
                radius = w * 0.16f,
                center = Offset(w * 0.98f, h * 0.18f)
            )
            drawCircle(
                color = ambientBlob.copy(alpha = ambientBlob.alpha * 0.6f),
                radius = w * 0.11f,
                center = Offset(w * 0.05f, h * 0.72f)
            )

            // Bold diagonal top-left crimson ribbon
            val topRibbon = Path().apply {
                moveTo(0f, 0f)
                lineTo(w * 0.46f, 0f)
                cubicTo(
                    w * 0.28f, h * 0.048f,
                    w * 0.14f, h * 0.072f,
                    0f, h * 0.088f
                )
                close()
            }
            drawPath(
                path = topRibbon,
                brush = Brush.linearGradient(
                    colors = listOf(TelefamRedBright, TelefamRed, TelefamRedDeep),
                    start = Offset.Zero,
                    end = Offset(w * 0.42f, h * 0.08f)
                )
            )

            // Subtle floating paper planes in background
            drawPaperPlaneSilhouette(
                center = Offset(w * 0.14f, h * 0.18f),
                sizePx = w * 0.095f,
                rotationDeg = -18f,
                color = floatingPlaneColor
            )
            drawPaperPlaneSilhouette(
                center = Offset(w * 0.87f, h * 0.11f),
                sizePx = w * 0.14f,
                rotationDeg = -12f,
                color = floatingPlaneColor
            )
            drawPaperPlaneSilhouette(
                center = Offset(w * 0.92f, h * 0.30f),
                sizePx = w * 0.045f,
                rotationDeg = -15f,
                color = floatingPlaneColor.copy(alpha = floatingPlaneColor.alpha * 1.15f)
            )
            drawPaperPlaneSilhouette(
                center = Offset(w * 0.17f, h * 0.77f),
                sizePx = w * 0.10f,
                rotationDeg = -22f,
                color = floatingPlaneColor
            )
            drawPaperPlaneSilhouette(
                center = Offset(w * 0.76f, h * 0.82f),
                sizePx = w * 0.095f,
                rotationDeg = -14f,
                color = floatingPlaneColor
            )

            // Dashed flying plane trajectory above bottom waves on Phone Auth screen
            if (showFlyingPlane) {
                val arcPath = Path().apply {
                    moveTo(w * 0.36f, h * 0.80f)
                    quadraticTo(w * 0.44f, h * 0.86f, w * 0.50f, h * 0.825f)
                }
                drawPath(
                    path = arcPath,
                    color = TelefamRed,
                    style = Stroke(
                        width = 3.5f,
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                    )
                )
                drawPaperPlaneSilhouette(
                    center = Offset(w * 0.54f, h * 0.81f),
                    sizePx = w * 0.09f,
                    rotationDeg = -24f,
                    color = TelefamRed
                )
            }

            // Layered bottom crimson waves
            val waveBack = Path().apply {
                moveTo(0f, h * 0.895f)
                cubicTo(w * 0.28f, h * 0.835f, w * 0.56f, h * 0.945f, w, h * 0.87f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = waveBack,
                brush = Brush.horizontalGradient(
                    colors = listOf(TelefamRedBright, TelefamRedWaveTop, TelefamRed)
                )
            )

            val waveMid = Path().apply {
                moveTo(0f, h * 0.915f)
                cubicTo(w * 0.24f, h * 0.865f, w * 0.62f, h * 0.965f, w, h * 0.895f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = waveMid,
                brush = Brush.horizontalGradient(
                    colors = listOf(TelefamRedWaveMid, TelefamRedDeep, TelefamRedWaveMid)
                )
            )

            val waveFront = Path().apply {
                moveTo(0f, h * 0.95f)
                cubicTo(w * 0.32f, h * 0.905f, w * 0.72f, h * 0.985f, w, h * 0.92f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(
                path = waveFront,
                brush = Brush.horizontalGradient(
                    colors = listOf(TelefamRedWaveDeep, Color(0xFF6B0010), TelefamRedWaveMid)
                )
            )
        }
        content()
    }
}

private fun DrawScope.drawPaperPlaneSilhouette(
    center: Offset,
    sizePx: Float,
    rotationDeg: Float,
    color: Color
) {
    val half = sizePx / 2f
    rotate(degrees = rotationDeg, pivot = center) {
        translate(left = center.x - half, top = center.y - half) {
            val plane = Path().apply {
                moveTo(0f, sizePx * 0.42f)
                lineTo(sizePx, sizePx * 0.14f)
                lineTo(sizePx * 0.62f, sizePx * 0.90f)
                lineTo(sizePx * 0.44f, sizePx * 0.58f)
                close()
            }
            drawPath(path = plane, color = color)
        }
    }
}

@Composable
fun OfflineStatusBanner(
    message: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = LucideIcons.WifiOff,
                contentDescription = null,
                tint = TelefamRed,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
fun InlineAuthError(
    errorKind: AuthErrorKind,
    modifier: Modifier = Modifier
) {
    val message = when (errorKind) {
        AuthErrorKind.NO_INTERNET -> stringResource(R.string.error_no_internet)
        AuthErrorKind.INVALID_PHONE -> stringResource(R.string.error_invalid_phone)
        AuthErrorKind.INVALID_OTP -> stringResource(R.string.error_invalid_otp)
        AuthErrorKind.RATE_LIMITED -> stringResource(R.string.error_rate_limited)
        AuthErrorKind.SESSION_EXPIRED -> stringResource(R.string.error_session_expired)
        AuthErrorKind.GOOGLE_UNAVAILABLE -> stringResource(R.string.error_google_unavailable)
        AuthErrorKind.SERVER_MASKED -> stringResource(R.string.error_generic)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = LucideIcons.AlertCircle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.error
            )
        }
    }
}
