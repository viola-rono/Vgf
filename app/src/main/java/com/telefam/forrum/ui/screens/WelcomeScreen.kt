package com.telefam.forrum.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.telefam.forrum.ui.components.TelefamGlossyButton
import com.telefam.forrum.ui.icons.LucideIcons
import com.telefam.forrum.ui.theme.TelefamRed
import kotlinx.coroutines.launch

@Composable
fun WelcomeScreen(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val scope = rememberCoroutineScope()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(if (isDark) Color(0xFF060608) else MaterialTheme.colorScheme.background)
    ) {
        // Subtle ambient crimson curve matching Image 1
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        TelefamRed.copy(alpha = if (isDark) 0.24f else 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.08f, size.height * 0.56f),
                    radius = size.width * 0.78f
                ),
                center = Offset(size.width * 0.08f, size.height * 0.56f),
                radius = size.width * 0.78f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .widthIn(max = 520.dp)
                .align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top bar with Skip button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onFinished,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("welcome_skip_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_skip),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Medium,
                            fontSize = 17.sp
                        ),
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f)
                    )
                }
            }

            // Two-step hero pager
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { page ->
                if (page == 0) {
                    WelcomeStepOneContent(isDark = isDark)
                } else {
                    WelcomeStepTwoContent(isDark = isDark)
                }
            }

            // Two-dot pagination indicator
            Row(
                modifier = Modifier.padding(top = 12.dp, bottom = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(2) { index ->
                    val selected = pagerState.currentPage == index
                    val width by animateDpAsState(
                        targetValue = if (selected) 24.dp else 9.dp,
                        animationSpec = spring(stiffness = 500f),
                        label = "dot_width"
                    )
                    val color by animateColorAsState(
                        targetValue = if (selected) TelefamRed else Color.Transparent,
                        label = "dot_color"
                    )
                    Box(
                        modifier = Modifier
                            .height(9.dp)
                            .width(width)
                            .clip(CircleShape)
                            .background(color)
                            .border(
                                width = 1.5.dp,
                                color = if (selected) TelefamRed else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.45f),
                                shape = CircleShape
                            )
                            .clickable {
                                scope.launch { pagerState.animateScrollToPage(index) }
                            }
                    )
                }
            }

            // Full-width glossy crimson CTA pill
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 24.dp)
            ) {
                val isLastStep = pagerState.currentPage == 1
                TelefamGlossyButton(
                    text = if (isLastStep) {
                        stringResource(R.string.action_get_started)
                    } else {
                        stringResource(R.string.action_next)
                    },
                    trailingIcon = LucideIcons.ChevronRight,
                    onClick = {
                        if (isLastStep) {
                            onFinished()
                        } else {
                            scope.launch { pagerState.animateScrollToPage(1) }
                        }
                    },
                    height = 58.dp,
                    testTag = if (isLastStep) "welcome_get_started_button" else "welcome_next_button"
                )
            }
        }
    }
}

@Composable
private fun WelcomeStepOneContent(isDark: Boolean) {
    val onBg = MaterialTheme.colorScheme.onBackground
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * 0.62f).coerceIn(240.dp, 420.dp)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
                    .then(
                        if (!isDark) {
                            Modifier
                                .clip(RoundedCornerShape(32.dp))
                                .background(Color(0xFF060608))
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_welcome_hero_1),
                    contentDescription = stringResource(R.string.cd_welcome_hero_1),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.welcome_title_prefix),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontSize = 31.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.5).sp
                    ),
                    color = onBg,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = onBg, fontWeight = FontWeight.ExtraBold)) {
                            append(stringResource(R.string.brand_tele))
                        }
                        withStyle(SpanStyle(color = TelefamRed, fontWeight = FontWeight.ExtraBold)) {
                            append(stringResource(R.string.brand_fam))
                        }
                    },
                    style = MaterialTheme.typography.displayLarge.copy(
                        fontSize = 54.sp,
                        lineHeight = 56.sp,
                        letterSpacing = (-1.4).sp
                    ),
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.welcome_step1_subtitle),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 18.sp,
                        lineHeight = 25.sp
                    ),
                    color = onBg.copy(alpha = 0.82f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun WelcomeStepTwoContent(isDark: Boolean) {
    val onBg = MaterialTheme.colorScheme.onBackground
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val heroHeight = (maxHeight * 0.64f).coerceIn(250.dp, 440.dp)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight)
                    .then(
                        if (!isDark) {
                            Modifier
                                .clip(RoundedCornerShape(32.dp))
                                .background(Color(0xFF060608))
                        } else {
                            Modifier
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_welcome_hero_2),
                    contentDescription = stringResource(R.string.cd_welcome_hero_2),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 8.dp, bottom = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.welcome_step2_title_top),
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontSize = 37.sp,
                        lineHeight = 42.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.9).sp
                    ),
                    color = onBg,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.welcome_step2_title_accent),
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontSize = 37.sp,
                        lineHeight = 42.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.9).sp
                    ),
                    color = TelefamRed,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.welcome_step2_subtitle),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 18.sp,
                        lineHeight = 25.sp
                    ),
                    color = onBg.copy(alpha = 0.82f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
