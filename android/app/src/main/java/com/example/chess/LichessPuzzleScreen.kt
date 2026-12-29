package com.example.chess

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.luben.zstd.ZstdInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.chesscore.Game
import java.net.HttpURLConnection
import java.net.URL

private class LichessPuzzleDatabase(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "lichess_puzzles.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE puzzles(id TEXT PRIMARY KEY, fen TEXT NOT NULL, moves TEXT NOT NULL,
            rating INTEGER NOT NULL, deviation INTEGER NOT NULL, popularity INTEGER NOT NULL,
            themes TEXT NOT NULL, game_url TEXT NOT NULL)""")
        db.execSQL("CREATE INDEX puzzle_rating_idx ON puzzles(rating)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
    fun count() = readableDatabase.rawQuery("SELECT COUNT(*) FROM puzzles", null).use {
        if (it.moveToFirst()) it.getInt(0) else 0
    }
    fun randomPuzzle() = readableDatabase.rawQuery(
        "SELECT id,fen,moves,rating,deviation,popularity,themes,game_url FROM puzzles ORDER BY RANDOM() LIMIT 1",
        null
    ).use { if (it.moveToFirst()) readPuzzle(it) else null }
    fun puzzle(id: String) = readableDatabase.query("puzzles", null, "id=?", arrayOf(id), null, null, null, "1")
        .use { if (it.moveToFirst()) readPuzzle(it) else null }
    private fun readPuzzle(c: android.database.Cursor) = ChessPuzzle(
        c.getString(0), c.getString(1),
        org.json.JSONArray(c.getString(2)).let { a -> (0 until a.length()).map(a::getString) },
        c.getInt(3), c.getInt(4), c.getInt(5),
        org.json.JSONArray(c.getString(6)).let { a -> (0 until a.length()).map(a::getString).toSet() },
        c.getString(7)
    )

    /** Streams a bounded sample from Lichess's official Zstandard CSV database. */
    fun importOfficialSample(progress: (Long, Int) -> Unit): Int {
        val connection = (URL("https://database.lichess.org/lichess_db_puzzle.csv.zst")
            .openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 120_000
            setRequestProperty("User-Agent", "CHESS-Android/1.0")
        }
        var saved = 0
        var bytes = 0L
        try {
            check(connection.responseCode == 200) { "Lichess download failed: HTTP ${connection.responseCode}" }
            val counted = object : java.io.FilterInputStream(connection.inputStream) {
                var total = 0L
                override fun read(): Int { val n = super.read(); if (n >= 0) total++; return n }
                override fun read(b: ByteArray, off: Int, len: Int): Int {
                    val n = super.read(b, off, len); if (n > 0) total += n; return n
                }
            }
            ZstdInputStream(counted).bufferedReader(Charsets.UTF_8).use { reader ->
                val db = writableDatabase
                db.beginTransaction()
                try {
                    reader.readLine()
                    var scanned = 0
                    while (saved < 10_000) {
                        val line = reader.readLine() ?: break
                        scanned++
                        val p = ChessPuzzle.fromCsvLine(line) ?: continue
                        if (p.popularity < 75 || p.rating !in 600..2400) continue
                        val values = android.content.ContentValues().apply {
                            put("id", p.id); put("fen", p.fen)
                            put("moves", org.json.JSONArray(p.movesUci).toString())
                            put("rating", p.rating); put("deviation", p.ratingDeviation)
                            put("popularity", p.popularity)
                            put("themes", org.json.JSONArray(p.themes.toList()).toString())
                            put("game_url", p.gameUrl)
                        }
                        db.insertWithOnConflict("puzzles", null, values, SQLiteDatabase.CONFLICT_REPLACE)
                        saved++
                        if (scanned % 500 == 0) progress(counted.total, saved)
                    }
                    db.setTransactionSuccessful()
                } finally { db.endTransaction() }
            }
            bytes = counted.total
        } finally { connection.disconnect() }
        progress(bytes, saved)
        return saved
    }
}

@Composable
fun LichessPuzzleScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val db = remember { LichessPuzzleDatabase(context) }
    val schedule = remember { PuzzleProgressStore(context) }
    var count by remember { mutableIntStateOf(0) }
    var puzzle by remember { mutableStateOf<ChessPuzzle?>(null) }
    var game by remember { mutableStateOf<Game?>(null) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var moveIndex by remember { mutableIntStateOf(1) }
    var revision by remember { mutableIntStateOf(0) }
    var mistakes by remember { mutableIntStateOf(0) }
    var hint by remember { mutableStateOf(false) }
    var solved by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var imported by remember { mutableIntStateOf(0) }
    var bytes by remember { mutableLongStateOf(0L) }
    var message by remember { mutableStateOf("Import the official Lichess database to begin offline puzzle practice.") }
    val due = remember(count, revision) { schedule.dueIds().size }
    LaunchedEffect(Unit) { count = withContext(Dispatchers.IO) { db.count() } }
    DisposableEffect(db) { onDispose { db.close() } }

    fun start(p: ChessPuzzle) {
        val g = Game.fromFen(p.fen)
        val first = p.movesUci.firstOrNull()
        if (first == null || first.length < 4) { message = "Invalid puzzle solution data."; return }
        fun sq(s: String) = (s[1] - '1') * 8 + (s[0] - 'a')
        if (!g.play(sq(first.take(2)).toUByte(), sq(first.drop(2).take(2)).toUByte())) {
            message = "Could not initialize this puzzle. Choose another."; return
        }
        puzzle = p; game = g; selected = null; moveIndex = 1; mistakes = 0
        hint = false; solved = false; revision++
        message = "Find the continuation • Rating ${p.rating}"
    }
    fun next() {
        scope.launch {
            busy = true
            val p = withContext(Dispatchers.IO) { db.randomPuzzle() }
            if (p == null) message = "No cached puzzles. Import the Lichess database first." else start(p)
            busy = false
        }
    }
    fun dueNext() {
        scope.launch {
            busy = true
            val p = withContext(Dispatchers.IO) { schedule.dueIds().shuffled().firstNotNullOfOrNull { db.puzzle(it) } }
            if (p == null) message = "No puzzles are due for review." else start(p)
            busy = false
        }
    }
    fun tap(square: Int) {
        val g = game ?: return
        val p = puzzle ?: return
        if (busy || solved) return
        val from = selected
        val targets = from?.let { origin -> g.targets(origin.toUByte()).map { target -> target.toInt() } }.orEmpty()
        if (from == null || square !in targets) {
            selected = square.takeIf { g.squares()[it] != '.' }
            return
        }
        val expected = p.movesUci.getOrNull(moveIndex)
        val attempted = "${'a' + from % 8}${from / 8 + 1}${'a' + square % 8}${square / 8 + 1}"
        if (expected == null || !expected.startsWith(attempted)) {
            mistakes++; schedule.record(p.id, ReviewGrade.AGAIN)
            selected = null; message = "Not quite. Try another move."; revision++; return
        }
        if (!g.play(from.toUByte(), square.toUByte())) return
        moveIndex++; selected = null
        if (moveIndex >= p.movesUci.size) {
            solved = true
            schedule.record(p.id, if (mistakes == 0) ReviewGrade.EASY else ReviewGrade.GOOD)
            message = if (mistakes == 0) "Solved perfectly!" else "Puzzle solved. Practice this pattern again."
            revision++; return
        }
        val reply = p.movesUci.getOrNull(moveIndex)
        if (reply != null && reply.length >= 4) {
            val a = (reply[1] - '1') * 8 + (reply[0] - 'a')
            val b = (reply[3] - '1') * 8 + (reply[2] - 'a')
            if (g.play(a.toUByte(), b.toUByte())) moveIndex++
        }
        revision++; message = "Correct. Continue the line."
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Lichess Puzzles", color = Color.White, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Close") }
        }
        Text("Cached: $count  •  Due: $due", color = Color.LightGray)
        if (puzzle == null) {
            Text(message, color = Color.LightGray)
            Button(enabled = !busy, onClick = {
                busy = true; imported = 0; bytes = 0
                message = "Streaming the official Lichess database. This uses mobile data; import may take time."
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            db.importOfficialSample { b, n -> scope.launch { bytes = b; imported = n } }
                        }
                    }
                    result.onSuccess {
                        count = withContext(Dispatchers.IO) { db.count() }
                        message = "Imported $it puzzles for offline practice."
                    }.onFailure { message = "Import failed: ${it.message ?: "unknown error"}" }
                    busy = false
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Importing…" else "Download Lichess puzzle database") }
            if (busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("${bytes / (1024 * 1024)} MB streamed • $imported saved", color = Color.LightGray)
            }
            Button(enabled = !busy && count > 0, onClick = ::next, modifier = Modifier.fillMaxWidth()) { Text("Random puzzle") }
            OutlinedButton(enabled = !busy && due > 0, onClick = ::dueNext, modifier = Modifier.fillMaxWidth()) { Text("Review due puzzles") }
        } else {
            val p = puzzle!!
            val g = game!!
            val squares = remember(g, revision) { g.squares() }
            val targets = remember(g, revision, selected) {
                selected?.let { origin -> g.targets(origin.toUByte()).map { target -> target.toInt() }.toSet() }.orEmpty()
            }
            Text("Rating ${p.rating}  •  ${p.themes.take(4).joinToString(" · ")}", color = Color(0xFFFFD166))
            PuzzleBoard(squares, selected, targets, ::tap)
            Text(message, color = Color.White)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { hint = true }) { Text("Hint") }
                OutlinedButton(onClick = { message = "Solution: " + p.movesUci.drop(1).joinToString(" ") }) { Text("Show solution") }
                Button(enabled = solved, onClick = ::next) { Text("Next") }
            }
            if (hint && !solved) Text("Hint: ${p.movesUci.getOrNull(moveIndex)?.take(2) ?: "Review the position"}", color = Color(0xFF8EE3B4))
            TextButton(onClick = { puzzle = null; game = null; selected = null; revision++ }) { Text("Puzzle library") }
        }
    }
}

@Composable
private fun PuzzleBoard(squares: String, selected: Int?, targets: Set<Int>, onTap: (Int) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio(1f)) {
        val cell = maxWidth / 8
        Column {
            for (row in 0..7) Row {
                for (file in 0..7) {
                    val sq = (7 - row) * 8 + file
                    val piece = squares.getOrElse(sq) { '.' }
                    val glyph = when (piece) {
                        'P' -> "♙"; 'N' -> "♘"; 'B' -> "♗"; 'R' -> "♖"; 'Q' -> "♕"; 'K' -> "♔"
                        'p' -> "♟"; 'n' -> "♞"; 'b' -> "♝"; 'r' -> "♜"; 'q' -> "♛"; 'k' -> "♚"; else -> ""
                    }
                    val base = if ((row + file) % 2 == 0) Color(0xFF77936B) else Color(0xFFE9E2CC)
                    Box(Modifier.size(cell).background(when {
                        sq == selected -> Color(0xFFE7C65B)
                        sq in targets -> Color(0xFF8FC69B)
                        else -> base
                    }).clickable { onTap(sq) }, contentAlignment = Alignment.Center) {
                        if (glyph.isNotEmpty()) Text(glyph, fontSize = (cell.value * 0.76f).sp,
                            color = if (piece.isUpperCase()) Color(0xFFF9F8F2) else Color(0xFF18202B))
                        if (sq in targets && piece == '.') Box(
                            Modifier.size(cell * 0.18f).background(Color(0x770D261A), androidx.compose.foundation.shape.CircleShape)
                        )
                    }
                }
            }
        }
    }
}
