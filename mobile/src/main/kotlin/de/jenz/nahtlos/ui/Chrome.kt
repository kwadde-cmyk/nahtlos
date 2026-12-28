package de.jenz.nahtlos.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties

internal val TileShape = RoundedCornerShape(18.dp)
internal val CoverShape = RoundedCornerShape(22.dp)
internal val CardShape = RoundedCornerShape(22.dp)
internal val Hairline = 1.dp

@Composable
fun chromeFieldColors() = LocalChrome.current.let { chrome ->
    OutlinedTextFieldDefaults.colors(
        focusedTextColor = chrome.fieldText,
        unfocusedTextColor = chrome.fieldText,
        disabledTextColor = chrome.fieldText.copy(alpha = 0.62f),
        cursorColor = chrome.cursor,
        errorCursorColor = chrome.cursor,
        focusedContainerColor = chrome.field,
        unfocusedContainerColor = chrome.field,
        disabledContainerColor = chrome.field,
        focusedLabelColor = chrome.label,
        unfocusedLabelColor = chrome.placeholder,
        disabledLabelColor = chrome.placeholder,
        focusedPlaceholderColor = chrome.placeholder,
        unfocusedPlaceholderColor = chrome.placeholder,
        disabledPlaceholderColor = chrome.placeholder,
        focusedBorderColor = chrome.accent,
        unfocusedBorderColor = chrome.frameSoft,
    )
}

@Composable
fun FrameCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val chrome = LocalChrome.current
    val fill = if (selected) chrome.cardSelected else chrome.card
    val stroke = if (selected) chrome.accent else chrome.frame
    val body: @Composable () -> Unit = {
        Column(Modifier.padding(14.dp), content = content)
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = CardShape,
            color = fill,
            contentColor = chrome.onPage,
            border = BorderStroke(Hairline, stroke),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
            content = body,
        )
    } else {
        Surface(
            modifier = modifier,
            shape = CardShape,
            color = fill,
            contentColor = chrome.onPage,
            border = BorderStroke(Hairline, stroke),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp,
            content = body,
        )
    }
}

@Composable
fun FrameTile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    enabled: Boolean = true,
    size: Dp = 48.dp,
    content: @Composable () -> Unit,
) {
    val chrome = LocalChrome.current
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.size(size),
        shape = TileShape,
        color = if (selected) chrome.cardSelected else chrome.tile,
        contentColor = if (selected) chrome.accent else chrome.onPage,
        border = BorderStroke(if (selected) 1.5.dp else Hairline, if (selected) chrome.accent else chrome.frameSoft),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}

@Composable
fun FrameButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    enabled: Boolean = true,
) {
    val chrome = LocalChrome.current
    val fill = if (primary) chrome.cardSelected else chrome.card
    val ink = when {
        !enabled -> chrome.muted
        primary -> chrome.accent
        else -> chrome.onPage
    }
    val stroke = if (primary) chrome.accent else chrome.frameSoft
    Surface(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(52.dp),
        shape = TileShape,
        color = fill,
        contentColor = ink,
        border = BorderStroke(if (primary) 1.5.dp else Hairline, stroke),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(
            Modifier.fillMaxSize().padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                color = ink,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun FrameChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalChrome.current
    Surface(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        shape = TileShape,
        color = if (selected) chrome.cardSelected else chrome.tile,
        contentColor = if (selected) chrome.accent else chrome.onPage,
        border = BorderStroke(if (selected) 1.5.dp else Hairline, if (selected) chrome.accent else chrome.frameSoft),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Box(Modifier.fillMaxHeight().padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Text(
                label,
                color = if (selected) chrome.accent else chrome.onPage,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun FrameMenuTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: (@Composable () -> Unit)? = null,
    wordmark: String? = null,
) {
    val chrome = LocalChrome.current
    Surface(
        onClick = onClick,
        modifier = modifier.height(64.dp),
        shape = CardShape,
        color = if (selected) chrome.cardSelected else chrome.card,
        contentColor = chrome.accent,
        border = BorderStroke(if (selected) 1.5.dp else Hairline, if (selected) chrome.accent else chrome.frame),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp,
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (wordmark != null) {
                Text(wordmark, color = chrome.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            } else if (icon != null) {
                icon()
            }
            Text(
                label,
                color = chrome.accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
fun FrameTopBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    back: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val chrome = LocalChrome.current
    Row(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (onBack != null && back != null) {
            FrameTile(onClick = onBack, content = back)
        }
        Text(
            title,
            color = chrome.onPage,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        actions()
    }
}

@Composable
fun FrameSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalChrome.current
    FrameCard(modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = chrome.onPage, modifier = Modifier.weight(1f).padding(end = 12.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = chrome.onAccent,
                    checkedTrackColor = chrome.accent,
                    uncheckedThumbColor = chrome.muted,
                    uncheckedTrackColor = chrome.track,
                    uncheckedBorderColor = chrome.frameSoft,
                ),
            )
        }
    }
}

@Composable
fun FrameProgress(
    fraction: Float,
    modifier: Modifier = Modifier,
) {
    val chrome = LocalChrome.current
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(chrome.track),
    ) {
        Box(
            Modifier
                .fillMaxWidth(clamped)
                .fillMaxHeight()
                .background(chrome.accent),
        )
    }
}

@Composable
fun FrameAlertDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirm: @Composable () -> Unit,
    dismiss: (@Composable () -> Unit)? = null,
    text: @Composable () -> Unit,
) {
    val chrome = LocalChrome.current
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirm,
        dismissButton = dismiss,
        title = { Text(title, color = chrome.onPage) },
        text = { text() },
        containerColor = chrome.card,
        titleContentColor = chrome.onPage,
        textContentColor = chrome.onPage,
        tonalElevation = 0.dp,
        properties = DialogProperties(),
        shape = CardShape,
    )
}

@Composable
fun framedBorder(selected: Boolean = false, playing: Boolean = false): Modifier {
    val chrome = LocalChrome.current
    val stroke = when {
        playing || selected -> chrome.accent
        else -> chrome.frame
    }
    val fill = when {
        playing || selected -> chrome.cardSelected
        else -> chrome.card
    }
    return Modifier
        .clip(CardShape)
        .background(fill)
        .border(Hairline, stroke, CardShape)
}

@Composable
fun MutedText(text: String, modifier: Modifier = Modifier) {
    Text(text, color = LocalChrome.current.muted, modifier = modifier, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun FrameSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = LocalChrome.current.onPage,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 8.dp),
    )
}

@Composable
fun AccentLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = LocalChrome.current.accent,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.Medium,
        modifier = modifier,
    )
}

@Composable
fun SpacerH(width: Dp) {
    Spacer(Modifier.width(width))
}

@Composable
fun chromeInk(selected: Boolean = false): Color {
    val chrome = LocalChrome.current
    return if (selected) chrome.accent else chrome.onPage
}
