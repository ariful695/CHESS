package com.example.chess

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * Keep the board-mode controls on one clipped, horizontally scrollable line.
 * This prevents the chips from compressing into each other on narrow phones
 * or when the system font scale is increased.
 */
@Composable
fun BoardModeSelector(
    boardMode: BoardRenderMode,
    onModeChange: (BoardRenderMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = boardMode == BoardRenderMode.CLASSIC,
            onClick = { onModeChange(BoardRenderMode.CLASSIC) },
            label = { Text("2D Board", maxLines = 1, softWrap = false) }
        )
        FilterChip(
            selected = boardMode == BoardRenderMode.PERSPECTIVE,
            onClick = { onModeChange(BoardRenderMode.PERSPECTIVE) },
            label = { Text("3D Board", maxLines = 1, softWrap = false) }
        )
    }
}
