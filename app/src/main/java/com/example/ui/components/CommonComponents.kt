package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Campaign
import com.example.data.model.CampaignLogStatus
import com.example.data.model.CampaignStatus
import com.example.data.model.ContactStatus
import com.example.data.model.GmailAccountStatus
import com.example.ui.theme.AmberContainerLight
import com.example.ui.theme.AmberOnContainerLight
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CobaltContainerLight
import com.example.ui.theme.CobaltOnContainerLight
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.CrimsonContainerLight
import com.example.ui.theme.CrimsonError
import com.example.ui.theme.CrimsonOnContainerLight
import com.example.ui.theme.EmeraldContainerLight
import com.example.ui.theme.EmeraldOnContainerLight
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.MonoFontFamily
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Brush
import com.example.ui.theme.LocalIsDarkTheme
import com.google.firebase.Timestamp
import java.text.SimpleDateFormat
import androidx.compose.material3.ripple
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.Role
import java.util.Date
import java.util.Locale

/**
 * Tasteful, professional blue header gradient used on the main app bar and modal headers.
 * Keeps crisp high contrast for white titles and frosted circular glass icon buttons.
 */
fun blueHeaderGradientBrush(isDark: Boolean): Brush = if (isDark) {
    Brush.linearGradient(
        colors = listOf(
            Color(0xFF0F295C),
            Color(0xFF194494),
            Color(0xFF123474)
        )
    )
} else {
    Brush.linearGradient(
        colors = listOf(
            Color(0xFF1D4ED8),
            Color(0xFF2563EB),
            Color(0xFF1E40AF)
        )
    )
}

/**
 * Subtle frosted circular glass icon button (48.dp accessible touch target wrapping a
 * crisp 38.dp translucent circle with a soft thin border and gentle top specular highlight).
 * Designed primarily to sit cleanly on the blue gradient header.
 */
@Composable
fun FrostedCircleIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onDarkHeader: Boolean = true,
    content: @Composable () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val fillColor = when {
        onDarkHeader -> Color.White.copy(alpha = if (isDark) 0.13f else 0.17f)
        isDark -> Color.White.copy(alpha = 0.08f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
    }
    val borderBrush = if (onDarkHeader) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.34f else 0.42f),
                Color.White.copy(alpha = if (isDark) 0.10f else 0.14f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (isDark) 0.20f else 0.90f),
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.70f)
            )
        )
    }
    val topHighlightBrush = Brush.verticalGradient(
        colors = listOf(
            Color.White.copy(alpha = if (onDarkHeader) 0.20f else if (isDark) 0.10f else 0.55f),
            Color.Transparent
        )
    )
    val contentTint = when {
        onDarkHeader -> Color.White.copy(alpha = if (enabled) 1f else 0.5f)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.45f)
    }
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = 22.dp, color = if (onDarkHeader) Color.White else MaterialTheme.colorScheme.primary),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier.size(38.dp),
            shape = CircleShape,
            color = fillColor,
            border = BorderStroke(1.dp, borderBrush)
        ) {
            Box(contentAlignment = Alignment.Center) {
                // Gentle top specular highlight inside the circular button
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(18.dp)
                        .background(topHighlightBrush)
                )
                androidx.compose.runtime.CompositionLocalProvider(
                    androidx.compose.material3.LocalContentColor provides contentTint
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
fun SaaSCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    // Mostly solid professional surface with only very light glass translucency
    val cardBrush = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFF121C30).copy(alpha = 0.96f),
                Color(0xFF0E1626).copy(alpha = 0.94f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.98f),
                Color(0xFFF9FBFE).copy(alpha = 0.96f)
            )
        )
    }
    val borderBrush = if (isDark) {
        Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = 0.14f),
                Color.White.copy(alpha = 0.05f)
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                Color(0xFFCBD5E1).copy(alpha = 0.72f),
                Color(0xFFE2E8F0)
            )
        )
    }
    val topHighlightBrush = Brush.horizontalGradient(
        colors = if (isDark) {
            listOf(Color.Transparent, Color.White.copy(alpha = 0.15f), Color.Transparent)
        } else {
            listOf(Color.Transparent, Color.White.copy(alpha = 0.85f), Color.Transparent)
        }
    )
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = BorderStroke(1.dp, borderBrush),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isDark) 2.dp else 1.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(cardBrush)
        ) {
            content()
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(topHighlightBrush)
            )
        }
    }
}

@Composable
fun HelpHintBanner(
    text: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.90f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.Lightbulb,
                contentDescription = "Tip",
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
fun SkeletonLoadingCard(
    modifier: Modifier = Modifier,
    heightDp: Int = 88
) {
    val transition = rememberInfiniteTransition(label = "skeleton_shimmer")
    val shimmerOffset by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_x"
    )
    val base = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val highlight = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)
    val brush = Brush.linearGradient(
        colors = listOf(base, highlight, base),
        start = Offset(shimmerOffset - 300f, 0f),
        end = Offset(shimmerOffset, 120f)
    )
    SaaSCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp.dp)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.45f)
                    .height(14.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(brush)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(12.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(brush)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.6f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(brush)
            )
        }
    }
}

@Composable
fun SkeletonLoadingList(
    count: Int = 3,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(count) {
            SkeletonLoadingCard()
        }
    }
}

@Composable
fun MetricKpiCard(
    label: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    SaaSCard(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accentColor.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(contentColor)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun CampaignStatusBadge(status: CampaignStatus, modifier: Modifier = Modifier) {
    val (bg, fg) = when (status) {
        CampaignStatus.RUNNING -> CobaltContainerLight to CobaltOnContainerLight
        CampaignStatus.QUEUED, CampaignStatus.SCHEDULED -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        CampaignStatus.COMPLETED -> EmeraldContainerLight to EmeraldOnContainerLight
        CampaignStatus.PAUSED -> AmberContainerLight to AmberOnContainerLight
        CampaignStatus.FAILED -> CrimsonContainerLight to CrimsonOnContainerLight
        CampaignStatus.DRAFT, CampaignStatus.CANCELLED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    StatusPill(text = status.label, containerColor = bg, contentColor = fg, modifier = modifier)
}

@Composable
fun GmailStatusBadge(status: GmailAccountStatus, modifier: Modifier = Modifier) {
    val (bg, fg) = when (status) {
        GmailAccountStatus.CONNECTED -> EmeraldContainerLight to EmeraldOnContainerLight
        GmailAccountStatus.TOKEN_EXPIRED -> AmberContainerLight to AmberOnContainerLight
        GmailAccountStatus.ERROR -> CrimsonContainerLight to CrimsonOnContainerLight
        GmailAccountStatus.DISCONNECTED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }
    StatusPill(text = status.label, containerColor = bg, contentColor = fg, modifier = modifier)
}

@Composable
fun ContactStatusBadge(status: ContactStatus, modifier: Modifier = Modifier) {
    val (bg, fg) = when (status) {
        ContactStatus.ACTIVE -> EmeraldContainerLight to EmeraldOnContainerLight
        ContactStatus.UNSUBSCRIBED -> AmberContainerLight to AmberOnContainerLight
        ContactStatus.BOUNCED, ContactStatus.SUPPRESSED -> CrimsonContainerLight to CrimsonOnContainerLight
    }
    StatusPill(text = status.label, containerColor = bg, contentColor = fg, modifier = modifier)
}

@Composable
fun LogStatusBadge(status: CampaignLogStatus, modifier: Modifier = Modifier) {
    val (bg, fg) = when (status) {
        CampaignLogStatus.SUBMITTED -> EmeraldContainerLight to EmeraldOnContainerLight
        CampaignLogStatus.SKIPPED_SUPPRESSED -> AmberContainerLight to AmberOnContainerLight
        CampaignLogStatus.FAILED -> CrimsonContainerLight to CrimsonOnContainerLight
    }
    StatusPill(text = status.label, containerColor = bg, contentColor = fg, modifier = modifier)
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (action != null) {
            action()
        }
    }
}

@Composable
fun EmptyStateCard(
    title: String,
    description: String,
    icon: ImageVector = Icons.Outlined.Inbox,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    actionTag: String = "empty_action_button",
    modifier: Modifier = Modifier
) {
    SaaSCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.88f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (actionLabel != null && onAction != null) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onAction,
                    modifier = Modifier.testTag(actionTag)
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun LoadingStateBox(label: String = "Loading workspace data...") {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        SkeletonLoadingList(count = 2)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

fun friendlyErrorMessage(raw: String?): String {
    val msg = raw?.trim().orEmpty()
    val lower = msg.lowercase(Locale.ROOT)
    return when {
        msg.isBlank() -> "Something went wrong. Please try again."
        "permission_denied" in lower || "missing or insufficient permissions" in lower ->
            "Access was denied for this workspace record. Please sign out and back in, then retry."
        "401" in lower || "unauthenticated" in lower || "invalid credentials" in lower ->
            "Your Gmail authorization expired. Reconnect this account in Gmail Accounts."
        "403" in lower && "insufficient" in lower ->
            "This Gmail account needs extra permission for that action. Reconnect or use supported read/send actions."
        "403" in lower ->
            "Google blocked this request (403). Verify the Gmail address is an approved test user and Gmail API is enabled."
        "429" in lower || "quota" in lower || "rate limit" in lower ->
            "Gmail rate limit reached. Wait a few minutes or lower sending speed, then retry."
        "timeout" in lower || "timed out" in lower ->
            "The connection timed out. Check your internet connection and try again."
        "unable to resolve host" in lower || "unknownhost" in lower || "network" in lower ->
            "No internet connection or server unreachable. Please check your connection and try again."
        else -> msg
    }
}

@Composable
fun ErrorBannerCard(message: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.3f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Outlined.ErrorOutline,
                contentDescription = "Error",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = friendlyErrorMessage(message),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
        }
    }
}

@Composable
fun CampaignPerformanceBarChart(
    campaigns: List<Campaign>,
    modifier: Modifier = Modifier
) {
    val chartCampaigns = campaigns
        .filter { it.submittedCount + it.failedCount + it.suppressedSkippedCount > 0L }
        .take(6)

    SaaSCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Campaign Delivery Breakdown",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ChartLegendDot("Submitted", EmeraldSuccess)
                    ChartLegendDot("Failed", CrimsonError)
                    ChartLegendDot("Skipped", AmberWarning)
                }
            }
            Spacer(modifier = Modifier.height(16.dp))

            if (chartCampaigns.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Delivery bars appear here once campaigns begin submitting via Gmail API.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val maxVal = chartCampaigns.maxOf {
                    (it.submittedCount + it.failedCount + it.suppressedSkippedCount).coerceAtLeast(1L)
                }.toFloat()
                val gridColor = MaterialTheme.colorScheme.outlineVariant

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp)
                ) {
                    val barCount = chartCampaigns.size
                    val slotWidth = size.width / barCount.coerceAtLeast(1)
                    val barWidth = (slotWidth * 0.45f).coerceAtMost(42.dp.toPx())
                    val chartHeight = size.height - 8.dp.toPx()

                    // Subtle horizontal grid lines
                    for (step in 0..3) {
                        val y = chartHeight * (step / 3f)
                        drawLine(
                            color = gridColor.copy(alpha = 0.6f),
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.dp.toPx()
                        )
                    }

                    chartCampaigns.forEachIndexed { idx, camp ->
                        val x = idx * slotWidth + (slotWidth - barWidth) / 2f
                        var currentBottom = chartHeight

                        val submittedH = (camp.submittedCount / maxVal) * chartHeight
                        if (submittedH > 0f) {
                            drawRoundRect(
                                color = EmeraldSuccess,
                                topLeft = Offset(x, currentBottom - submittedH),
                                size = Size(barWidth, submittedH),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                            )
                            currentBottom -= submittedH
                        }

                        val failedH = (camp.failedCount / maxVal) * chartHeight
                        if (failedH > 0f) {
                            drawRoundRect(
                                color = CrimsonError,
                                topLeft = Offset(x, currentBottom - failedH),
                                size = Size(barWidth, failedH),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                            )
                            currentBottom -= failedH
                        }

                        val skippedH = (camp.suppressedSkippedCount / maxVal) * chartHeight
                        if (skippedH > 0f) {
                            drawRoundRect(
                                color = AmberWarning,
                                topLeft = Offset(x, currentBottom - skippedH),
                                size = Size(barWidth, skippedH),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    chartCampaigns.forEach { camp ->
                        Text(
                            text = camp.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartLegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

fun formatTimestampShort(ts: Timestamp?): String {
    if (ts == null) return "Just now"
    val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    return formatter.format(ts.toDate())
}

fun formatEpochShort(epochMs: Long): String {
    if (epochMs <= 0L) return "Immediate"
    val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
    return formatter.format(Date(epochMs))
}
