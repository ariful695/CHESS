package com.example.chess

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.chesscore.Game

private data class BoardTheme(val name: String, val light: Color, val dark: Color)
private val themes = listOf(
    BoardTheme("Club", Color(0xFFE9E6D2), Color(0xFF5E7D57)),
    BoardTheme("Walnut", Color(0xFFDDBB8C), Color(0xFF80532F)),
    BoardTheme("Slate", Color(0xFFD3DAE0), Color(0xFF536779)),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Surface(Modifier.fillMaxSize()) { ChessScreen() } } }
    }
}

@Composable
private fun ChessScreen() {
    val game = remember { Game() }
    val scope = rememberCoroutineScope()
    var version by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var last by remember { mutableStateOf(emptyList<Int>()) }
    var thinking by remember { mutableStateOf(false) }
    var level by remember { mutableIntStateOf(2) }
    var theme by remember { mutableIntStateOf(0) }

    val squares = remember(version) { game.squares() }
    val status = remember(version) { game.status() }
    val check = remember(version) { game.checkedKing()?.toInt() }
    val targets = remember(version, selected) {
        selected?.let { s -> game.targets(s.toUByte()).map { it.toInt() } }.orEmpty()
    }

    fun tap(i: Int) {
        if (thinking) return
        val from = selected
        if (from == null || i !in targets) {
            selected = i.takeIf { squares[it].isUpperCase() }
            return
        }
        if (!game.play(from.toUByte(), i.toUByte())) return
        selected = null; last = listOf(from, i); version++
        if (game.isOver()) return
        thinking = true
        scope.launch {
            val m = withContext(Dispatchers.Default) { game.botMove(level.toUByte()).map { it.toInt() } }
            if (m.size == 2 && game.play(m[0].toUByte(), m[1].toUByte())) last = m
            thinking = false; version++
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (thinking) "Thinking…" else status, style = MaterialTheme.typography.headlineMedium)
        BoxWithConstraints(Modifier.widthIn(max = 480.dp).fillMaxWidth().aspectRatio(1f).align(Alignment.CenterHorizontally)) {
            val cell = maxWidth / 8
            val glyphSize = with(LocalDensity.current) { (cell * 0.72f).toSp() }
            Column {
                for (rank in 7 downTo 0) Row {
                    for (file in 0..7) {
                        val i = rank * 8 + file
                        val t = themes[theme]
                        val base = if ((rank + file) % 2 == 0) t.dark else t.light
                        val mark = when (i) {
                            check -> Color(0xCCD93A2B)
                            selected -> Color(0xAAF2C94C)
                            in last -> Color(0x66F2C94C)
                            else -> Color.Transparent
                        }
                        Box(Modifier.size(cell).background(base).background(mark).clickable { tap(i) }
                            .drawWithContent {
                                drawContent()
                                if (i in targets) drawCircle(Color(0x66000000),
                                    size.minDimension * if (squares[i] == '.') 0.15f else 0.46f)
                            }, contentAlignment = Alignment.Center) {
                            Piece(squares[i], glyphSize)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = !thinking, onClick = { game.reset(); selected = null; last = emptyList(); version++ }) { Text("New game") }
            OutlinedButton(enabled = !thinking, onClick = { game.undo(); selected = null; last = emptyList(); version++ }) { Text("Undo") }
        }
        Text("Opponent")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1 to "Beginner", 2 to "Casual", 4 to "Club").forEach { (d, name) ->
                FilterChip(selected = level == d, enabled = !thinking, onClick = { level = d }, label = { Text(name) })
            }
        }
        Text("Board")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            themes.forEachIndexed { n, t -> FilterChip(selected = theme == n, onClick = { theme = n }, label = { Text(t.name) }) }
        }
    }
}

@Composable
private fun Piece(code: Char, size: androidx.compose.ui.unit.TextUnit) {
    if (code == '.') return
    // Filled glyphs for both sides; U+FE0E stops the pawn rendering as emoji.
    val glyph = when (code.lowercaseChar()) {
        'k' -> "♚"; 'q' -> "♛"; 'r' -> "♜"; 'b' -> "♝"; 'n' -> "♞"; else -> "♟"
    } + "\uFE0E"
    val white = code.isUpperCase()
    Text(glyph, style = TextStyle(fontSize = size, color = if (white) Color(0xFFFFFCF2) else Color(0xFF17171A),
        shadow = Shadow(if (white) Color.Black else Color.White, blurRadius = 4f)))
}
