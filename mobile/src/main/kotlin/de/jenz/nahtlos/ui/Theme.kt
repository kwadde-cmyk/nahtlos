package de.jenz.nahtlos.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK,
    ;

    val label: String
        get() = when (this) {
            SYSTEM -> "System"
            LIGHT -> "Hell"
            DARK -> "Dunkel"
        }

    companion object {
        fun fromId(id: String?): ThemeMode = entries.firstOrNull { it.name == id } ?: SYSTEM
    }
}

data class ChromeColors(
    val page: Color,
    val onPage: Color,
    val accent: Color,
    val frame: Color,
    val frameSoft: Color,
    val card: Color,
    val tile: Color,
    val cardSelected: Color,
    val muted: Color,
    val track: Color,
    val field: Color,
    val fieldText: Color,
    val placeholder: Color,
    val label: Color,
    val cursor: Color,
    val onAccent: Color,
    val error: Color,
    val dark: Boolean,
)

object MobilePalette {
    const val PAGE = 0xFF0E0B09
    const val ON_PAGE = 0xFFF7F1E8
    const val HOPP_ORANGE = 0xFFFF7A1A
    const val FRAME = 0xFF3A3530
    const val FRAME_SOFT = 0xFF4A4540
    const val CARD = 0xFF161210
    const val TILE = 0xFF14110F
    const val CARD_SELECTED = 0xFF2A1C10
    const val MUTED = 0xFF9A9288
    const val TRACK = 0xFF2A2622
    const val FIELD = 0xFF1C1814
    const val PLACEHOLDER = 0xFFD8D0C4
    const val LABEL = 0xFFFFD56A

    val dark = ChromeColors(
        page = Color(PAGE),
        onPage = Color(ON_PAGE),
        accent = Color(HOPP_ORANGE),
        frame = Color(FRAME),
        frameSoft = Color(FRAME_SOFT),
        card = Color(CARD),
        tile = Color(TILE),
        cardSelected = Color(CARD_SELECTED),
        muted = Color(MUTED),
        track = Color(TRACK),
        field = Color(FIELD),
        fieldText = Color(ON_PAGE),
        placeholder = Color(PLACEHOLDER),
        label = Color(LABEL),
        cursor = Color(LABEL),
        onAccent = Color(0xFF1A0E00),
        error = Color(0xFFFFB4A8),
        dark = true,
    )

    val light = ChromeColors(
        page = Color(0xFFF7F2EC),
        onPage = Color(0xFF1A1512),
        accent = Color(0xFFE06208),
        frame = Color(0xFFD5CBC0),
        frameSoft = Color(0xFFC4B8AC),
        card = Color(0xFFFFFDF9),
        tile = Color(0xFFF2ECE4),
        cardSelected = Color(0xFFFFF0E2),
        muted = Color(0xFF6E655D),
        track = Color(0xFFE3DAD0),
        field = Color(0xFFFFFDF9),
        fieldText = Color(0xFF1A1512),
        placeholder = Color(0xFF6E655D),
        label = Color(0xFF8A3A00),
        cursor = Color(0xFF8A3A00),
        onAccent = Color(0xFF1A0E00),
        error = Color(0xFFBA1A1A),
        dark = false,
    )
}

val LocalChrome = staticCompositionLocalOf { MobilePalette.dark }

val HoppOrange: Color
    @Composable get() = LocalChrome.current.accent

private val NahtlosShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun NahtlosTheme(
    mode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val chrome = if (dark) MobilePalette.dark else MobilePalette.light
    val scheme = if (dark) {
        darkColorScheme(
            primary = chrome.accent,
            onPrimary = chrome.onAccent,
            primaryContainer = chrome.cardSelected,
            onPrimaryContainer = chrome.onPage,
            secondary = chrome.muted,
            onSecondary = chrome.page,
            secondaryContainer = chrome.tile,
            onSecondaryContainer = chrome.onPage,
            background = chrome.page,
            onBackground = chrome.onPage,
            surface = chrome.page,
            onSurface = chrome.onPage,
            surfaceVariant = chrome.card,
            onSurfaceVariant = chrome.muted,
            surfaceContainer = chrome.card,
            error = chrome.error,
            onError = Color(0xFF690100),
            outline = chrome.frameSoft,
        )
    } else {
        lightColorScheme(
            primary = chrome.accent,
            onPrimary = chrome.onAccent,
            primaryContainer = chrome.cardSelected,
            onPrimaryContainer = chrome.onPage,
            secondary = chrome.muted,
            onSecondary = chrome.card,
            secondaryContainer = chrome.tile,
            onSecondaryContainer = chrome.onPage,
            background = chrome.page,
            onBackground = chrome.onPage,
            surface = chrome.page,
            onSurface = chrome.onPage,
            surfaceVariant = chrome.card,
            onSurfaceVariant = chrome.muted,
            surfaceContainer = chrome.card,
            error = chrome.error,
            outline = chrome.frameSoft,
        )
    }
    CompositionLocalProvider(LocalChrome provides chrome) {
        MaterialTheme(
            colorScheme = scheme,
            shapes = NahtlosShapes,
            content = content,
        )
    }
}
