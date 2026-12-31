package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.theme.BorderHairlineDark
import com.example.ui.theme.BorderHairlineLight
import com.example.ui.theme.CobaltContainerDark
import com.example.ui.theme.CobaltContainerLight
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.CobaltPrimaryDark
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.MidnightCanvasDark
import com.example.ui.theme.SlateCanvasLight
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevatedDark
import com.example.ui.theme.SurfaceWhite

val OnboardingInputShape = RoundedCornerShape(20.dp)
val OnboardingCardShape = RoundedCornerShape(28.dp)
val OnboardingButtonShape = RoundedCornerShape(18.dp)

data class OnboardingGlassChipData(
    val icon: ImageVector,
    val label: String,
    val value: String
)

data class OnboardingVisualSpec(
    val badgeText: String,
    val title: String,
    val subtitle: String,
    val primaryChip: OnboardingGlassChipData,
    val secondaryChip: OnboardingGlassChipData,
    val tertiaryChip: OnboardingGlassChipData? = null,
    val stepIndex: Int? = null,
    val totalSteps: Int = 3
)

/**
 * Responsive split-layout scaffold used across Sign In, Sign Up, Email Verification,
 * Phone OTP Verification, and Profile Completion / Edit in EmailScoutier's obsidian & blue theme.
 *
 * - Wide / tablet / foldable (>= 760.dp): Left = Obsidian/Light form card, Right = Studio hero panel + floating subtle-glass chips.
 * - Phone (< 760.dp): Compact visual hero panel at top + spacious form card below so nothing is cramped.
 */
@Composable
fun OnboardingSplitScaffold(
    visualSpec: OnboardingVisualSpec,
    modifier: Modifier = Modifier,
    topActionIcon: ImageVector? = null,
    topActionDescription: String? = null,
    topActionEnabled: Boolean = true,
    topActionTestTag: String? = null,
    onTopActionClick: (() -> Unit)? = null,
    footerContent: (@Composable ColumnScope.() -> Unit)? = null,
    formContent: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding()
    ) {
        val isWideSplit = maxWidth >= 760.dp

        if (isWideSplit) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Left Pane: EmailScoutier Form Card
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 520.dp)
                            .fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        OnboardingFormCard(
                            modifier = Modifier.fillMaxWidth(),
                            content = formContent
                        )
                        if (footerContent != null) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                content = footerContent
                            )
                        }
                    }
                }

                // Right Pane: Visual Hero & Floating Subtle-Glass Cards
                OnboardingIllustrationPanel(
                    spec = visualSpec,
                    isCompactHero = false,
                    topActionIcon = topActionIcon,
                    topActionDescription = topActionDescription,
                    topActionEnabled = topActionEnabled,
                    topActionTestTag = topActionTestTag,
                    onTopActionClick = onTopActionClick,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        } else {
            // Compact Mobile Viewport: Visual Hero Header followed cleanly by Form Card
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OnboardingIllustrationPanel(
                    spec = visualSpec,
                    isCompactHero = true,
                    topActionIcon = topActionIcon,
                    topActionDescription = topActionDescription,
                    topActionEnabled = topActionEnabled,
                    topActionTestTag = topActionTestTag,
                    onTopActionClick = onTopActionClick,
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                )

                OnboardingFormCard(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth(),
                    content = formContent
                )

                if (footerContent != null) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        content = footerContent
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
fun OnboardingFormCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val fillBrush = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    SurfaceElevatedDark.copy(alpha = 0.96f),
                    SurfaceDark.copy(alpha = 0.98f)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    SurfaceWhite,
                    SlateCanvasLight.copy(alpha = 0.94f)
                )
            )
        }
    }
    val borderBrush = remember(isDark) {
        if (isDark) {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.14f),
                    BorderHairlineDark
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.92f),
                    BorderHairlineLight
                )
            )
        }
    }
    val topHighlight = remember(isDark) {
        Brush.horizontalGradient(
            colors = if (isDark) {
                listOf(Color.Transparent, Color.White.copy(alpha = 0.15f), Color.Transparent)
            } else {
                listOf(Color.Transparent, Color.White.copy(alpha = 0.85f), Color.Transparent)
            }
        )
    }

    Card(
        modifier = modifier,
        shape = OnboardingCardShape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = BorderStroke(1.dp, borderBrush),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDark) 3.dp else 1.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(fillBrush)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                content = content
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(topHighlight)
            )
        }
    }
}

@Composable
fun onboardingOutlinedTextFieldColors(): TextFieldColors {
    val container = MaterialTheme.colorScheme.surfaceContainerLow
    return OutlinedTextFieldDefaults.colors(
        focusedTextColor = MaterialTheme.colorScheme.onSurface,
        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
        disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        focusedContainerColor = container,
        unfocusedContainerColor = container,
        disabledContainerColor = container.copy(alpha = 0.65f),
        errorContainerColor = container,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        disabledBorderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        focusedLabelColor = MaterialTheme.colorScheme.primary,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
        unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
        focusedLeadingIconColor = MaterialTheme.colorScheme.primary,
        unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        focusedTrailingIconColor = MaterialTheme.colorScheme.onSurface,
        unfocusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
        cursorColor = MaterialTheme.colorScheme.primary
    )
}

@Composable
fun PrimaryBrandButton(
    onClick: () -> Unit,
    text: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    loadingText: String = text,
    leadingIcon: ImageVector? = null
) {
    Button(
        onClick = onClick,
        enabled = enabled && !isLoading,
        shape = OnboardingButtonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            disabledContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.42f),
            disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.70f)
        ),
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = 2.dp,
            pressedElevation = 0.dp,
            disabledElevation = 0.dp
        ),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
    ) {
        if (isLoading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                strokeWidth = 2.dp
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = loadingText,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onPrimary
            )
        } else {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
    }
}

@Composable
fun OnboardingSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = OnboardingButtonShape,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
            disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
        ),
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
    ) {
        content()
    }
}

@Composable
fun OnboardingStepStrip(
    currentStep: Int,
    totalSteps: Int = 3,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(totalSteps) { idx ->
            val stepNum = idx + 1
            val active = stepNum == currentStep
            val completed = stepNum < currentStep
            Box(
                modifier = Modifier
                    .height(6.dp)
                    .width(if (active) 28.dp else 14.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            active -> CobaltPrimaryDark
                            completed -> CobaltContainerLight.copy(alpha = 0.85f)
                            else -> Color.White.copy(alpha = 0.28f)
                        }
                    )
            )
        }
    }
}

@Composable
fun OnboardingIllustrationPanel(
    spec: OnboardingVisualSpec,
    isCompactHero: Boolean,
    topActionIcon: ImageVector? = null,
    topActionDescription: String? = null,
    topActionEnabled: Boolean = true,
    topActionTestTag: String? = null,
    onTopActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_emailscoutier_hero)
    } else {
        null
    }

    val scrimBrush = remember(isDark) {
        Brush.verticalGradient(
            colors = listOf(
                MidnightCanvasDark.copy(alpha = if (isDark) 0.72f else 0.56f),
                CobaltContainerDark.copy(alpha = if (isDark) 0.42f else 0.36f),
                MidnightCanvasDark.copy(alpha = if (isDark) 0.86f else 0.78f)
            )
        )
    }

    val panelBorder = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (isDark) 0.18f else 0.45f),
            CobaltPrimaryDark.copy(alpha = if (isDark) 0.26f else 0.35f)
        )
    )

    Card(
        modifier = modifier.then(
            if (isCompactHero) Modifier.heightIn(min = 148.dp) else Modifier.fillMaxHeight()
        ),
        shape = RoundedCornerShape(if (isCompactHero) 24.dp else 28.dp),
        colors = CardDefaults.cardColors(containerColor = MidnightCanvasDark),
        border = BorderStroke(1.dp, panelBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
    ) {
        Box(
            modifier = if (isCompactHero) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
        ) {
            AsyncImage(
                model = R.drawable.img_emailscoutier_hero,
                contentDescription = "EmailScoutier workspace artwork",
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Crop,
                modifier = if (isCompactHero) {
                    Modifier.matchParentSize()
                } else {
                    Modifier.fillMaxSize()
                }
            )

            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(scrimBrush)
            )

            if (isCompactHero) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = Color.White.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.32f))
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_app_icon_emblem),
                                    contentDescription = "EmailScoutier logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .padding(3.dp)
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = spec.badgeText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = CobaltContainerLight,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = spec.title,
                                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = spec.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.86f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (topActionIcon != null && onTopActionClick != null && topActionDescription != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            FrostedCircleIconButton(
                                onClick = onTopActionClick,
                                enabled = topActionEnabled,
                                contentDescription = topActionDescription,
                                onDarkHeader = true,
                                modifier = if (!topActionTestTag.isNullOrBlank()) {
                                    Modifier.testTag(topActionTestTag)
                                } else Modifier
                            ) {
                                Icon(
                                    imageVector = topActionIcon,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FloatingGlassStatChip(
                            chip = spec.primaryChip,
                            compact = true,
                            modifier = Modifier.weight(1f)
                        )
                        FloatingGlassStatChip(
                            chip = spec.secondaryChip,
                            compact = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (spec.stepIndex != null) {
                        OnboardingStepStrip(
                            currentStep = spec.stepIndex,
                            totalSteps = spec.totalSteps
                        )
                    }
                }
            } else {
                // Full-height Split Panel (Right Side) with floating subtle-glass stat/feature cards
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.34f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_app_icon_emblem),
                                    contentDescription = "EmailScoutier logo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                )
                                Text(
                                    text = spec.badgeText,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                        }

                        if (topActionIcon != null && onTopActionClick != null && topActionDescription != null) {
                            FrostedCircleIconButton(
                                onClick = onTopActionClick,
                                enabled = topActionEnabled,
                                contentDescription = topActionDescription,
                                onDarkHeader = true,
                                modifier = if (!topActionTestTag.isNullOrBlank()) {
                                    Modifier.testTag(topActionTestTag)
                                } else Modifier
                            ) {
                                Icon(
                                    imageVector = topActionIcon,
                                    contentDescription = null,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                    }

                    // Staggered Floating Subtle-Glass Stat/Feature Cards
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            FloatingGlassStatChip(
                                chip = spec.primaryChip,
                                compact = false,
                                modifier = Modifier.weight(1f)
                            )
                            FloatingGlassStatChip(
                                chip = spec.secondaryChip,
                                compact = false,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        spec.tertiaryChip?.let { third ->
                            FloatingGlassStatChip(
                                chip = third,
                                compact = false,
                                modifier = Modifier.fillMaxWidth(0.76f)
                            )
                        }
                    }

                    // Bottom Editorial Headline
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (spec.stepIndex != null) {
                            OnboardingStepStrip(
                                currentStep = spec.stepIndex,
                                totalSteps = spec.totalSteps
                            )
                        }
                        Text(
                            text = spec.title,
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                        Text(
                            text = spec.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.88f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Floating subtle-glass stat/feature chip matching FrostedCircleIconButton styling:
 * soft white translucency, 1.dp gradient border, and gentle top specular highlight.
 */
@Composable
fun FloatingGlassStatChip(
    chip: OnboardingGlassChipData,
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val borderBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.42f),
            Color.White.copy(alpha = 0.14f)
        )
    )
    val topHighlight = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.20f),
            Color.Transparent
        )
    )

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(if (compact) 14.dp else 18.dp),
        color = Color.White.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, borderBrush)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(if (compact) 14.dp else 20.dp)
                    .background(topHighlight)
            )
            Row(
                modifier = Modifier.padding(
                    horizontal = if (compact) 10.dp else 14.dp,
                    vertical = if (compact) 8.dp else 12.dp
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = CobaltPrimary.copy(alpha = 0.28f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.38f)),
                    modifier = Modifier.size(if (compact) 28.dp else 34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = chip.icon,
                            contentDescription = null,
                            tint = CobaltContainerLight,
                            modifier = Modifier.size(if (compact) 15.dp else 18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chip.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.80f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = chip.value,
                        style = if (compact) {
                            MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                        } else {
                            MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        },
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
