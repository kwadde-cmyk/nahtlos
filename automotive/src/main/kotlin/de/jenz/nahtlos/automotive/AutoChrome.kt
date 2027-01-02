package de.jenz.nahtlos.automotive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val HoppOrange = Color(AutoPalette.HOPP_ORANGE)
internal val Frame = Color(AutoPalette.FRAME)
internal val FrameSoft = Color(AutoPalette.FRAME_SOFT)
internal val CardFill = Color(AutoPalette.CARD)
internal val CardSelected = Color(AutoPalette.CARD_SELECTED)
internal val TileFill = Color(AutoPalette.TILE)
internal val Track = Color(AutoPalette.TRACK)
internal val Muted = Color(AutoPalette.MUTED)
internal val Page = Color(AutoPalette.PAGE)
internal val OnPage = Color(AutoPalette.ON_PAGE)
internal val TileShape = RoundedCornerShape(18.dp)
internal val CoverShape = RoundedCornerShape(22.dp)
internal val CardShape = RoundedCornerShape(22.dp)
internal val Hairline = 1.5.dp

/**
 * Taste im Player-Design: dunkle Fläche, feiner Rahmen, orange für Primäraktionen,
 * abgerundete Ecken, ohne Elevation.
 */
@Composable
internal fun AutoActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
    compact: Boolean = false,
) {
    val fill = if (primary) CardSelected else TileFill
    val ink = when {
        !enabled -> Muted
        primary -> HoppOrange
        else -> OnPage
    }
    val stroke = if (primary) HoppOrange else FrameSoft
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = if (compact) modifier.height(AutoDrive.COMPACT_ACTION_HEIGHT_DP.dp) else modifier,
        shape = TileShape,
        color = fill,
        contentColor = ink,
        border = BorderStroke(if (primary) 2.dp else Hairline, stroke),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(
            Modifier
                .then(if (compact) Modifier.fillMaxHeight().padding(horizontal = 22.dp) else Modifier.fillMaxSize().padding(horizontal = 12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = ink,
                fontSize = if (compact) AutoDrive.COMPACT_LABEL_SP.sp else 18.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Kleiner Like- oder Zap-Chip im Nostr-Feed.
 * Grauer Rahmen, Zap mit orangem Akzent. Höhe etwa 48 dp, Schrift 14 sp.
 */
@Composable
internal fun FeedChip(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    enabled: Boolean = true,
) {
    val ink = when {
        !enabled -> Muted
        accent -> HoppOrange
        else -> OnPage
    }
    val stroke = if (accent) HoppOrange else FrameSoft
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(AutoDrive.FEED_CHIP_HEIGHT_DP.dp),
        shape = RoundedCornerShape(16.dp),
        color = TileFill,
        contentColor = ink,
        border = BorderStroke(if (accent) 2.dp else Hairline, stroke),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = ink,
                fontSize = AutoDrive.FEED_CHIP_SP.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
