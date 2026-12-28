package com.example.chess

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.unit.dp
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
fun BoardModeSelector(
    boardMode: BoardRenderMode,
    onModeChange: (BoardRenderMode) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = boardMode == BoardRenderMode.CLASSIC,
            onClick = { onModeChange(BoardRenderMode.CLASSIC) },
            label = { Text("Classic 2D") }
        )
        FilterChip(
            selected = boardMode == BoardRenderMode.PERSPECTIVE,
            onClick = { onModeChange(BoardRenderMode.PERSPECTIVE) },
            label = { Text("3D Preview") }
        )
    }
}
