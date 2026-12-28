package de.jenz.nahtlos.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.jenz.nahtlos.core.sync.SettingsStore
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabeledIconButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    content: @Composable () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        FrameTile(
            onClick = onClick,
            modifier = modifier,
            selected = selected,
            enabled = enabled,
            content = content,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabeledFilledIconButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        FrameTile(
            onClick = onClick,
            modifier = modifier,
            selected = true,
            enabled = enabled,
            size = 72.dp,
            content = content,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IconTextButton(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
    ) {
        FrameChip(
            label = label,
            selected = false,
            onClick = onClick,
            modifier = modifier,
        )
    }
}

@HiltViewModel
class ThemeViewModel @Inject constructor(
    private val store: ThemeStore,
) : ViewModel() {
    val mode = store.observe().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), store.read())

    fun setMode(mode: ThemeMode) {
        store.save(mode)
    }
}

@HiltViewModel
class GestureHintViewModel @Inject constructor(
    private val settings: SettingsStore,
) : ViewModel() {
    val seen = settings.observeGesturesHint().stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        settings.gesturesHintSeen(),
    )

    fun dismiss() {
        settings.markGesturesHintSeen()
    }
}

@Composable
fun GestureHint(modifier: Modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
    val viewModel: GestureHintViewModel = hiltViewModel()
    val seen by viewModel.seen.collectAsStateWithLifecycle()
    if (seen) return
    FrameCard(modifier) {
        Text(
            "In der Folgenliste wischt du nach rechts für Gehört und nach links für die Playlist. Langes Drücken wählt mehrere. Die Playlist selbst hat kein Wischen.",
            style = MaterialTheme.typography.bodyMedium,
            color = LocalChrome.current.muted,
        )
        FrameButton(
            label = "Verstanden",
            onClick = viewModel::dismiss,
            primary = false,
            modifier = Modifier.padding(top = 10.dp).width(160.dp),
        )
    }
}
