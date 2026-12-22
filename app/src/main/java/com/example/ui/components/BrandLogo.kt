package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.IndustrialBlue
import com.example.ui.theme.SecondaryText
import kotlin.math.cos
import kotlin.math.sin

enum class BrandLogoVariant {
    HORIZONTAL,
    COMPACT,
    MONOCHROME;

    companion object {
        fun fromString(raw: String?): BrandLogoVariant =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: HORIZONTAL
    }
}

/**
 * Original geometric automotive wire & connector emblem designed from scratch.
 * Supports light background, dark background, monochrome, compact symbol-only,
 * horizontal wordmark, and admin-configured custom image URL override.
 */
@Composable
fun BrandLogo(
    storeName: String,
    tagline: String? = null,
    variant: BrandLogoVariant = BrandLogoVariant.HORIZONTAL,
    darkBackground: Boolean = false,
    customLogoUrl: String? = null,
    symbolSize: Dp = 36.dp,
    modifier: Modifier = Modifier
) {
    val textColor = when {
        variant == BrandLogoVariant.MONOCHROME -> if (darkBackground) Color.White else DeepNavy
        darkBackground -> Color.White
        else -> DeepNavy
    }
    val subColor = if (darkBackground) Color.White.copy(alpha = 0.72f) else SecondaryText

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (!customLogoUrl.isNullOrBlank()) {
            AsyncImage(
                model = customLogoUrl,
                contentDescription = storeName,
                modifier = Modifier
                    .size(symbolSize)
                    .clip(RoundedCornerShape(8.dp)),
                contentScale = ContentScale.Fit
            )
        } else {
            BrandSymbol(
                size = symbolSize,
                darkBackground = darkBackground,
                monochrome = variant == BrandLogoVariant.MONOCHROME
            )
        }

        if (variant != BrandLogoVariant.COMPACT) {
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = storeName,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!tagline.isNullOrBlank()) {
                    Text(
                        text = tagline,
                        style = MaterialTheme.typography.labelSmall,
                        color = subColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun BrandSymbol(
    size: Dp = 36.dp,
    darkBackground: Boolean = false,
    monochrome: Boolean = false,
    modifier: Modifier = Modifier
) {
    val containerColor = when {
        monochrome && darkBackground -> Color.White
        monochrome -> DeepNavy
        darkBackground -> Color(0xFF163858)
        else -> DeepNavy
    }
    val hexStroke = when {
        monochrome && darkBackground -> DeepNavy
        monochrome -> Color.White
        else -> Color.White
    }
    val pulseColor = when {
        monochrome && darkBackground -> DeepNavy
        monochrome -> Color.White
        else -> ElectricCyan
    }
    val nodeAccent = when {
        monochrome && darkBackground -> DeepNavy
        monochrome -> Color.White
        else -> IndustrialBlue
    }

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val r = w * 0.34f

        drawRoundRect(
            color = containerColor,
            topLeft = Offset.Zero,
            size = Size(w, h),
            cornerRadius = CornerRadius(w * 0.22f, w * 0.22f)
        )

        // Interlocking geometric hex connector housing
        val hex = Path()
        for (i in 0 until 6) {
            val angle = Math.toRadians((60 * i - 30).toDouble())
            val px = cx + r * cos(angle).toFloat()
            val py = cy + r * sin(angle).toFloat()
            if (i == 0) hex.moveTo(px, py) else hex.lineTo(px, py)
        }
        hex.close()
        drawPath(
            path = hex,
            color = hexStroke,
            style = Stroke(width = w * 0.068f, join = StrokeJoin.Round)
        )

        // Precision copper conductor pins (top & bottom terminals)
        drawLine(
            color = nodeAccent,
            start = Offset(cx, cy - r * 0.65f),
            end = Offset(cx, cy - r * 0.38f),
            strokeWidth = w * 0.065f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = nodeAccent,
            start = Offset(cx, cy + r * 0.38f),
            end = Offset(cx, cy + r * 0.65f),
            strokeWidth = w * 0.065f,
            cap = StrokeCap.Round
        )

        // Dynamic electric cyan wire pulse crossing the connector
        val wave = Path().apply {
            moveTo(w * 0.14f, cy)
            lineTo(w * 0.34f, cy)
            lineTo(w * 0.44f, cy - h * 0.18f)
            lineTo(w * 0.56f, cy + h * 0.18f)
            lineTo(w * 0.66f, cy)
            lineTo(w * 0.86f, cy)
        }
        drawPath(
            path = wave,
            color = pulseColor,
            style = Stroke(
                width = w * 0.075f,
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // Terminal contact dots
        drawCircle(color = hexStroke, radius = w * 0.045f, center = Offset(w * 0.14f, cy))
        drawCircle(color = hexStroke, radius = w * 0.045f, center = Offset(w * 0.86f, cy))
    }
}
