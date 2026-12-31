package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.R
import com.example.profile.AvatarCatalog
import com.example.profile.AvatarType
import com.example.profile.PresetAvatarOption
import com.example.profile.PresetAvatarStyle
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun UserAvatar(
    avatarType: String,
    avatarValue: String,
    fullName: String,
    email: String = "",
    size: Dp = 40.dp,
    borderColor: Color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
    borderWidth: Dp = 1.dp,
    modifier: Modifier = Modifier
) {
    val resolvedType = AvatarType.fromRaw(avatarType)
    val cleanValue = avatarValue.trim()
    val shape = CircleShape

    Surface(
        modifier = modifier
            .size(size)
            .border(BorderStroke(borderWidth, borderColor), shape),
        shape = shape,
        color = MaterialTheme.colorScheme.primaryContainer
    ) {
        when (resolvedType) {
            AvatarType.PHOTO -> {
                val decodedBitmap = remember(cleanValue) {
                    if (cleanValue.startsWith("data:image/")) {
                        decodeDataUriToBitmap(cleanValue)
                    } else null
                }
                when {
                    decodedBitmap != null -> {
                        androidx.compose.foundation.Image(
                            bitmap = decodedBitmap.asImageBitmap(),
                            contentDescription = "Profile avatar for ${fullName.ifBlank { "user" }}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(shape)
                        )
                    }
                    cleanValue.startsWith("http://") || cleanValue.startsWith("https://") || cleanValue.startsWith("content://") -> {
                        AsyncImage(
                            model = cleanValue,
                            contentDescription = "Profile avatar for ${fullName.ifBlank { "user" }}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(shape)
                        )
                    }
                    else -> {
                        InitialsGradientCircle(
                            fullName = fullName,
                            email = email,
                            startColor = Color(0xFF2563EB),
                            endColor = Color(0xFF4F46E5),
                            size = size
                        )
                    }
                }
            }

            AvatarType.PRESET -> {
                val option = AvatarCatalog.findPreset(cleanValue)
                if (option != null) {
                    PresetAvatarVisual(option = option, size = size)
                } else {
                    InitialsGradientCircle(
                        fullName = fullName,
                        email = email,
                        startColor = Color(0xFF2563EB),
                        endColor = Color(0xFF4F46E5),
                        size = size
                    )
                }
            }

            AvatarType.INITIALS -> {
                val gradient = AvatarCatalog.findInitials(cleanValue) ?: AvatarCatalog.INITIALS_GRADIENTS.first()
                InitialsGradientCircle(
                    fullName = fullName,
                    email = email,
                    startColor = Color(gradient.startColorHex),
                    endColor = Color(gradient.endColorHex),
                    size = size
                )
            }

            null -> {
                if (fullName.isNotBlank() || email.isNotBlank()) {
                    InitialsGradientCircle(
                        fullName = fullName,
                        email = email,
                        startColor = Color(0xFF2563EB),
                        endColor = Color(0xFF4F46E5),
                        size = size
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF1E293B), Color(0xFF334155))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = "Select avatar",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(size * 0.52f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PresetAvatarVisual(
    option: PresetAvatarOption,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val portraitRes = when (option.style) {
        PresetAvatarStyle.PORTRAIT_1 -> R.drawable.img_avatar_portrait_1_1798712351452
        PresetAvatarStyle.PORTRAIT_2 -> R.drawable.img_avatar_portrait_2_1798712351776
        PresetAvatarStyle.PORTRAIT_3 -> R.drawable.img_avatar_portrait_3_1798712352009
        else -> null
    }

    if (portraitRes != null) {
        val previewPainter = if (LocalInspectionMode.current) painterResource(portraitRes) else null
        AsyncImage(
            model = portraitRes,
            contentDescription = "${option.label} avatar",
            placeholder = previewPainter,
            error = previewPainter,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(CircleShape)
        )
    } else {
        val icon = when (option.style) {
            PresetAvatarStyle.ICON_ROCKET -> Icons.Outlined.RocketLaunch
            PresetAvatarStyle.ICON_GROWTH -> Icons.Outlined.TrendingUp
            PresetAvatarStyle.ICON_MAIL -> Icons.Outlined.MailOutline
            PresetAvatarStyle.ICON_SPARK -> Icons.Outlined.AutoAwesome
            PresetAvatarStyle.ICON_CREATIVE -> Icons.Outlined.Palette
            PresetAvatarStyle.ICON_SHIELD -> Icons.Outlined.Shield
            else -> Icons.Outlined.Person
        }
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(option.startColorHex), Color(option.endColorHex))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = "${option.label} avatar",
                tint = Color.White,
                modifier = Modifier.size(size * 0.50f)
            )
        }
    }
}

@Composable
fun InitialsGradientCircle(
    fullName: String,
    email: String = "",
    startColor: Color,
    endColor: Color,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val initials = remember(fullName, email) {
        AvatarCatalog.computeInitials(fullName, email)
    }
    val textSize = (size.value * 0.36f).coerceIn(11f, 38f).sp
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Brush.linearGradient(colors = listOf(startColor, endColor))),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            color = Color.White,
            fontSize = textSize,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

fun decodeDataUriToBitmap(dataUri: String): Bitmap? {
    val commaIdx = dataUri.indexOf(',')
    if (commaIdx <= 0 || commaIdx >= dataUri.lastIndex) return null
    val base64Part = dataUri.substring(commaIdx + 1)
    return runCatching {
        val bytes = Base64.decode(base64Part, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}

/**
 * Downscales a picked photo via Android Photo Picker into a crisp square JPEG data URI
 * safe to store directly in Firestore user settings (under 75 KB).
 */
fun encodePickedImageToDataUri(context: Context, uri: Uri, targetSizePx: Int = 192): Result<String> {
    return runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        } ?: error("Could not read selected image.")

        val maxDim = max(boundsOpts.outWidth, boundsOpts.outHeight).coerceAtLeast(1)
        var sampleSize = 1
        while (maxDim / (sampleSize * 2) >= targetSizePx) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: error("Could not decode selected image.")

        val minSide = minOf(decoded.width, decoded.height).coerceAtLeast(1)
        val xOff = (decoded.width - minSide) / 2
        val yOff = (decoded.height - minSide) / 2
        val cropped = Bitmap.createBitmap(decoded, xOff, yOff, minSide, minSide)
        val scaled = Bitmap.createScaledBitmap(cropped, targetSizePx, targetSizePx, true)

        var quality = 82
        var encodedUri: String
        do {
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            encodedUri = "data:image/jpeg;base64,$b64"
            quality -= 12
        } while (encodedUri.length > AvatarCatalog.MAX_PHOTO_DATA_URI_LENGTH && quality >= 30)

        if (scaled != cropped) scaled.recycle()
        if (cropped != decoded) cropped.recycle()
        decoded.recycle()

        check(encodedUri.length <= AvatarCatalog.MAX_PHOTO_DATA_URI_LENGTH) {
            "Image is too large even after compression. Please pick a simpler photo or built-in avatar."
        }
        encodedUri
    }
}
