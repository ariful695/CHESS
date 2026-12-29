package com.example.chess

import android.os.Bundle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.chesscore.Game

private data class BoardTheme(val name: String, val light: Color, val dark: Color, val back: Color)
private val themes = listOf(
    BoardTheme("Club", Color(0xFFE9E6D2), Color(0xFF5E7D57), Color(0xFF172018)),
    BoardTheme("Walnut", Color(0xFFDDBB8C), Color(0xFF80532F), Color(0xFF22150D)),
    BoardTheme("Neon", Color(0xFF4A3F78), Color(0xFF221A45), Color(0xFF0D0920)),
    BoardTheme("Ocean", Color(0xFFBFE3E0), Color(0xFF23707F), Color(0xFF08222B)),
    BoardTheme("Royal", Color(0xFFE6DCF5), Color(0xFF6A4C9C), Color(0xFF160F26)),
    BoardTheme("Rose", Color(0xFFF7DDE2), Color(0xFFA9546B), Color(0xFF281017)),
    BoardTheme("Emerald", Color(0xFFD8F0D2), Color(0xFF1F7A5C), Color(0xFF06221A)),
    BoardTheme("Gold", Color(0xFFF0D58C), Color(0xFF3A3A46), Color(0xFF121218)),
)
internal data class Sprite(val id: Int, val code: Char, val at: Int)

/** Keeps each piece's identity between positions so it can glide. */
private class Tracker {
    private var old = emptyList<Sprite>()
    private var next = 0
    var lost = emptyList<Sprite>()
    fun update(squares: String): List<Sprite> {
        val stay = old.filter { squares[it.at] == it.code }
        val gone = (old - stay.toSet()).toMutableList()
        val taken = stay.map { it.at }.toSet()
        val arrived = (0..63).filter { squares[it] != '.' && it !in taken }.map { i ->
            val from = gone.firstOrNull { it.code == squares[i] }
            val promotedPawn = if (i / 8 == 0 || i / 8 == 7) gone.firstOrNull { it.code == if (squares[i].isUpperCase()) 'P' else 'p' } else null
            val identity = from ?: promotedPawn
            if (identity != null) gone.remove(identity)
            Sprite(identity?.id ?: next++, squares[i], i)
        }
        old = stay + arrived
        lost = gone
        return old
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { Surface(Modifier.fillMaxSize()) { var ready by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { delay(1200); ready = true }
            androidx.compose.animation.Crossfade(ready, label = "load") { if (it) ChessScreen() else Loading() } } } }
    }
}

@Composable
private fun ChessScreen() {
    val prefs = LocalContext.current.getSharedPreferences("progress", 0)
    val scope = rememberCoroutineScope()
    val today = remember { java.time.LocalDate.now().toEpochDay() }
    var saved by remember { mutableIntStateOf(0) }
    fun read(key: String) = saved.let { prefs.getInt(key, 0) }
    fun daily(key: String) = read("$key$today")
    fun bump(key: String, by: Int = 1) { prefs.edit().putInt(key, prefs.getInt(key, 0) + by).apply(); saved++ }

    var theme by remember { mutableIntStateOf(prefs.getInt("theme", 0)) }
    var boardMode by remember { mutableStateOf(BoardRenderMode.fromStored(prefs.getInt("board_mode", 1))) }
    var cameraYaw by remember { mutableFloatStateOf(0f) }
    var cameraTilt by remember { mutableFloatStateOf(12f) }
    var stockfishReport by remember { mutableStateOf("") }
    var level by remember { mutableIntStateOf(1) }
    var lesson by remember { mutableStateOf<Int?>(null) }
    var tab by remember { mutableIntStateOf(0) }
    var game by remember { mutableStateOf(Game()) }
    var tracker by remember { mutableStateOf(Tracker()) }
    var version by remember { mutableIntStateOf(0) }
    var selected by remember { mutableStateOf<Int?>(null) }
    var misses by remember { mutableIntStateOf(0) }
    var friend by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf<Int?>(null) }
    var ply by remember { mutableIntStateOf(0) }
    var rush by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var minutes by remember { mutableIntStateOf(0) }
    var white by remember { mutableLongStateOf(0L) }
    var black by remember { mutableLongStateOf(0L) }
    var arrow by remember { mutableStateOf<Triple<Int, Int, Int>?>(null) }
    var last by remember { mutableStateOf(emptyList<Int>()) }
    var thinking by remember { mutableStateOf(false) }
    var coach by remember { mutableStateOf("I will comment on every move you make.") }
    var reviewItems by remember { mutableStateOf<List<uniffi.chesscore.MoveReview>>(emptyList()) }
    val burst = remember { Animatable(1f) }
    val party = remember { Animatable(1f) }
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sounds = remember { Sounds(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { sounds.release() } }
    var muted by remember { mutableStateOf(false) }
    var drag by remember { mutableStateOf<Offset?>(null) }
    fun celebrate() { sounds.play(R.raw.win); scope.launch { party.snapTo(0f); party.animateTo(1f, tween(1800, easing = LinearEasing)) } }
    fun feedback(capture: Boolean) {
        sounds.play(if (game.checkedKing() != null) R.raw.check else if (capture) R.raw.capture else R.raw.move)
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (capture || game.checkedKing() != null) scope.launch { burst.snapTo(0f); burst.animateTo(1f, tween(600)) }
    }

    fun open(l: Int?) {
        misses = 0; arrow = null; opening = null; ply = 0; white = minutes * 60000L; black = white; lesson = l; tab = 1; selected = null; last = emptyList(); tracker = Tracker()
        game = if (l == null) Game() else Game.fromFen(lessons[l].fen)
        coach = if (l == null) "I will comment on every move you make." else lessons[l].task
        version++
    }

    val squares = remember(version, game) { game.squares() }
    val sprites = remember(version, game) { tracker.update(squares) }
    val status = remember(version, game) { game.status() }
    val check = remember(version, game) { game.checkedKing()?.toInt() }
    val targets = remember(version, game, selected) {
        selected?.let { s -> game.targets(s.toUByte()).map { it.toInt() } }.orEmpty()
    }
    fun name(i: Int) = "${'a' + i % 8}${i / 8 + 1}"
    fun mine(c: Char) = c != '.' && c.isUpperCase() == !(friend && status == "Black to move")
    val flagged = minutes > 0 && lesson == null && opening == null && (white <= 0 || black <= 0)
    fun shown(text: String) = if (!friend) text else if (text.startsWith("Checkmate")) "Checkmate" else text.replace("Your move", "White to move")
    LaunchedEffect(game, minutes, tab) {
        while (minutes > 0 && tab == 1 && lesson == null && opening == null) {
            delay(200)
            if (last.isNotEmpty() && !game.isOver() && white > 0 && black > 0) {
                if (game.status() == "Black to move") black -= 200 else white -= 200
            }
        }
    }
    LaunchedEffect(rush > 0) {
        while (rush > 0) { delay(1000); rush-- ; if (rush == 0) {
            if (score > read("best")) { prefs.edit().putInt("best", score).apply(); saved++ }
            coach = "Time! You solved $score." } }
    }

    fun tap(i: Int) {
        if (thinking || flagged) return
        val from = selected
        if (from == null || i !in targets) { selected = i.takeIf { mine(squares[it]) }; return }
        val o = opening
        if (o != null) {
            val line = openings[o].moves.split(" ")
            if (ply >= line.size) return
            if (name(from) + name(i) != line[ply]) { sounds.play(R.raw.wrong); coach = "The book move is ${line[ply]}."; selected = null; return }
        }
        val capture = squares[i] != '.'
        if (o != null) {
            val line = openings[o].moves.split(" ")
            ply++
            thinking = true
            scope.launch {
                delay(500)
                if (ply < line.size) {
                    fun at(s: String) = (s[1] - '1') * 8 + (s[0] - 'a')
                    val a = at(line[ply].take(2)); val b = at(line[ply].drop(2))
                    if (game.play(a.toUByte(), b.toUByte())) { last = listOf(a, b); ply++; version++; feedback(false) }
                }
                if (ply >= line.size) { coach = "Line complete! ${openings[o].idea}"; celebrate() }
                thinking = false
            }
            return
        }
        val l = lesson
        if (l != null && read("done") > l && last.isNotEmpty()) return
        if (!game.play(from.toUByte(), i.toUByte())) return
        selected = null; last = listOf(from, i); version++
        feedback(capture)
        if (game.status() == "Checkmate, you won") celebrate()
        if (l != null) {
            val mated = game.status().startsWith("Checkmate")
            if (mated || name(from) + name(i) == lessons[l].move) {
                coach = "Correct! +10 XP";
                val stars = maxOf(1, 3 - misses)
                                if (stars > read("stars$l")) { prefs.edit().putInt("stars$l", stars).apply(); saved++ }
                sounds.play(R.raw.correct); celebrate(); bump("xp", 10); bump("solved$today")
                if (read("done") == l) bump("done")
                if (rush > 0) {
                    score++; thinking = true
                    scope.launch { delay(600); thinking = false; if (rush > 0) open(lessons.indices.random()) }
                }
                if (prefs.getLong("day", 0) != today) {
                    val run = if (prefs.getLong("day", 0) == today - 1) prefs.getInt("streak", 0) + 1 else 1
                    prefs.edit().putLong("day", today).putInt("streak", run).apply(); saved++
                }
            } else {
                thinking = true; misses++; sounds.play(R.raw.wrong)
                scope.launch { delay(700); game.undo(); last = emptyList(); coach = "Not quite. ${lessons[l].task}"; thinking = false; version++ }
            }
            return
        }
        if (friend) return
        thinking = true
        bump("moves$today")
        scope.launch {
            coach = withContext(Dispatchers.Default) { game.review() }
            if (coach.startsWith("Good") || coach.startsWith("Brilliant")) bump("good$today")
            val m = withContext(Dispatchers.Default) { game.styledMove(level.toUByte(), (level - 1).toUByte()).map { it.toInt() } }
            if (m.size == 2) {
                val hit = game.squares()[m[1]] != '.'
                if (game.play(m[0].toUByte(), m[1].toUByte())) {
                    last = m; version++; feedback(hit)
                }
            }
            thinking = false
        }
    }

    val t = themes[theme]
    MaterialTheme(colorScheme = darkColorScheme(primary = t.light, onPrimary = t.back, secondaryContainer = t.dark,
        onSecondaryContainer = Color.White, surface = t.back, surfaceContainer = t.back, background = t.back, outline = t.dark)) {
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(t.dark.copy(alpha = 0.55f).compositeOver(t.back), t.back, Color.Black))).safeDrawingPadding().padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        IconButton(onClick = { muted = !muted; sounds.muted = muted }, modifier = Modifier.align(Alignment.End)) {
            Icon(if (muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp, "Sound", tint = t.light)
        }
        Box(Modifier.weight(1f)) {
        if (tab == 4) LichessPuzzleScreen(onClose = { tab = 2 })
        else if (tab == 3) GameReviewScreen(
            reviews = reviewItems,
            onClose = { tab = 1 },
            onPractice = { fen ->
                game = Game.fromFen(fen)
                selected = null; last = emptyList(); arrow = null; tab = 1; version++
                coach = "Practice this position. Find the strongest continuation."
            }
        )
        else if (tab == 2) More(today, onOpening = { n -> friend = false; open(null); opening = n; coach = openings[n].idea + " Play White's first move." },
            onRush = { score = 0; rush = 60; open(lessons.indices.random()) },
            onPuzzles = { tab = 4 })
        else if (tab == 0) Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val xp = read("xp")
            val rank = listOf("Pawn", "Knight", "Bishop", "Rook", "Queen", "King", "Grandmaster")[minOf(6, xp / 50)]
            Surface(shape = RoundedCornerShape(20.dp), color = Color.White.copy(alpha = 0.1f)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Level ${xp / 50 + 1}: $rank", style = MaterialTheme.typography.headlineSmall, color = Color(0xFFFFD166))
                    LinearProgressIndicator(progress = { xp % 50 / 50f }, modifier = Modifier.fillMaxWidth().height(10.dp))
                    Text("$xp XP, ${read("streak")} day streak", color = Color.White)
                }
            }
            Text("Today's objectives", style = MaterialTheme.typography.titleMedium)
            listOf(Triple("Solve 2 lessons", daily("solved"), 2), Triple("Play 10 moves", daily("moves"), 10),
                Triple("Make 3 good moves", daily("good"), 3)).forEach { (label, have, need) ->
                Text("$label: ${minOf(have, need)}/$need")
                val fill by animateFloatAsState(minOf(1f, have.toFloat() / need), tween(800), label = "fill")
                LinearProgressIndicator(progress = { fill }, modifier = Modifier.fillMaxWidth())
            }
            val beat by rememberInfiniteTransition(label = "n").animateFloat(1f, 1.07f,
                infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "next")
            lessons.forEachIndexed { n, l ->
                mapOf(0 to "Beginner", 3 to "Intermediate", 5 to "Advanced", 8 to "All the moves", 13 to "Checkmate patterns", 16 to "Master tactics")[n]?.let {
                    Text(it, color = Color(0xFFFFD166), style = MaterialTheme.typography.titleLarge)
                }
                Button(onClick = { open(n) }, enabled = n <= read("done"),
                    modifier = Modifier.padding(start = listOf(0, 48, 96, 48)[n % 4].dp).width(210.dp).scale(if (n == read("done")) beat else 1f)) {
                    Text(if (n < read("done")) "${l.title} " + "★".repeat(maxOf(1, read("stars$n"))) else l.title)
                }
            }
        } else Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (rush > 0) Text("$rush s left, $score solved", color = Color(0xFFFFD166))
            if (minutes > 0 && lesson == null && opening == null) Text(
                "White ${white / 60000}:${(white / 1000 % 60).toString().padStart(2, '0')}   Black ${black / 60000}:${(black / 1000 % 60).toString().padStart(2, '0')}", color = Color.White)
            Text(if (flagged) (if (white <= 0) "White ran out of time" else "Black ran out of time")
                else if (thinking) "Thinking…" else lesson?.let { lessons[it].title } ?: opening?.let { openings[it].name } ?: shown(status), style = MaterialTheme.typography.headlineSmall)
            if (thinking) LinearProgressIndicator(Modifier.fillMaxWidth())
            val bob by rememberInfiniteTransition(label = "o").animateFloat(-1f, 1f,
                infiniteRepeatable(tween(if (thinking) 350 else 1400), RepeatMode.Reverse), label = "bob")
            val owlMood = when {
                thinking -> OwlMood.THINKING
                status.startsWith("Checkmate") && status.contains("won") -> OwlMood.VICTORY
                listOf("Blunder", "Mistake", "Not quite").any { coach.startsWith(it) } -> OwlMood.SAD
                coach.startsWith("Correct") || coach.startsWith("Brilliant") -> OwlMood.HAPPY
                else -> OwlMood.NEUTRAL
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OwlMascot(owlMood, Modifier.size(64.dp).graphicsLayer { translationY = bob * 3.dp.toPx(); rotationZ = if (thinking) bob * 8f else 0f })
            Surface(Modifier.weight(1f), shape = RoundedCornerShape(16.dp), color = Color.White.copy(alpha = 0.1f)) {
                AnimatedContent(coach, Modifier.fillMaxWidth().padding(12.dp),
                    transitionSpec = { (slideInVertically { it } + fadeIn()) togetherWith fadeOut() }, label = "coach") {
                    Text(it, color = Color.White)
                }
            }
            }
            if (stockfishReport.isNotBlank()) {
                Text(stockfishReport, color = Color(0xFF9ED9B6), style = MaterialTheme.typography.bodySmall)
            }
            val pulse by rememberInfiniteTransition(label = "p").animateFloat(0.35f, 0.95f,
                infiniteRepeatable(tween(550), RepeatMode.Reverse), label = "check")
            val onTap by rememberUpdatedState<(Int) -> Unit> { tap(it) }
            val pieces by rememberUpdatedState(squares)
            if (boardMode == BoardRenderMode.PERSPECTIVE) {
                Box(Modifier.widthIn(max = 480.dp).fillMaxWidth().aspectRatio(1f)) {
                    ThreeDimensionalBoard(
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            rotationY = cameraYaw
                            rotationX = cameraTilt
                            cameraDistance = 14f * density
                        },
                        squares = squares,
                        pieces = sprites,
                        captured = tracker.lost,
                        selected = selected,
                        check = check,
                        last = last,
                        targets = targets,
                        light = t.light,
                        dark = t.dark,
                        onSquareTap = { onTap(it) }
                    )
                    androidx.compose.animation.AnimatedVisibility(
                        visible = lesson == null && status.let { it.startsWith("Checkmate") || it.startsWith("Draw") },
                        modifier = Modifier.align(Alignment.Center).zIndex(5f),
                        enter = scaleIn(spring(0.45f, 250f)) + fadeIn(),
                        exit = fadeOut()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = Color(0xE6101418),
                            shadowElevation = 16.dp
                        ) {
                            Text(
                                shown(status),
                                Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                                color = Color(0xFFFFD166),
                                style = MaterialTheme.typography.headlineSmall
                            )
                        }
                    }
                }
            } else BoxWithConstraints(Modifier.widthIn(max = 480.dp).fillMaxWidth().aspectRatio(1f)
                .graphicsLayer {
                    rotationX = 0f
                    cameraDistance = 12f * density
                    transformOrigin = TransformOrigin(0.5f, 0.5f)
                    val b = burst.value
                    translationX = if (b < 1f) sin(b * 45f) * (1f - b) * (1f - b) * 7.dp.toPx() else 0f
                }.shadow(18.dp, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp))) {
                val cell = maxWidth / 8
                val px = with(LocalDensity.current) { cell.toPx() }
                fun squareAt(o: Offset) = (7 - (o.y / px).toInt().coerceIn(0, 7)) * 8 + (o.x / px).toInt().coerceIn(0, 7)
                for (i in 0..63) {
                    val light = (i / 8 + i % 8) % 2 != 0
                    val base = if (light) t.light else t.dark
                    val mark = when (i) {
                        check -> Color(0xFFD93A2B).copy(alpha = pulse)
                        selected -> Color(0xAAF2C94C)
                        in last -> Color(0x77F2C94C)
                        else -> Color.Transparent
                    }
                    val dot by animateFloatAsState(if (i in targets) 1f else 0f, spring(0.5f, 500f), label = "dot")
                    Box(Modifier.offset(cell * (i % 8), cell * (7 - i / 8)).size(cell)
                        .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.12f).compositeOver(base), base)))
                        .background(mark)
                        .drawBehind {
                            val r = size.minDimension
                            if (dot > 0f) {
                                if (squares[i] == '.') drawCircle(Color(0x66000000), r * 0.16f * dot)
                                else drawCircle(Color(0x77000000), r * 0.45f * dot, style = Stroke(r * 0.09f))
                            }
                        }.padding(2.dp)) {
                        val ink = if (light) t.dark else t.light
                        if (i % 8 == 0) Text("${i / 8 + 1}", color = ink, fontSize = 9.sp, lineHeight = 9.sp)
                        if (i / 8 == 0) Text("${'a' + i % 8}", color = ink, fontSize = 9.sp, lineHeight = 9.sp,
                            modifier = Modifier.align(Alignment.BottomEnd))
                    }
                }
                tracker.lost.forEach { p ->
                    key("lost", p.id) {
                        val gone = remember { Animatable(0f) }
                        LaunchedEffect(Unit) { gone.animateTo(1f, tween(450)) }
                        Piece(p.code, Modifier.offset(cell * (p.at % 8), cell * (7 - p.at / 8)).size(cell).graphicsLayer {
                            alpha = 1f - gone.value; scaleX = 1f + gone.value * 0.6f; scaleY = scaleX; rotationZ = gone.value * 40f
                        })
                    }
                }
                sprites.forEach { p ->
                    key(p.id) {
                        val home = Offset(px * (p.at % 8), px * (7 - p.at / 8))
                        val pos = remember { Animatable(Offset(home.x, home.y - px * 8), Offset.VectorConverter) }
                        val squash = remember { Animatable(1f) }
                        val held = if (selected == p.at) drag else null
                        LaunchedEffect(home, held) {
                            if (held != null) pos.snapTo(held - Offset(px / 2, px * 0.9f))
                            else if (pos.value != home) {
                                if (pos.value.y < -px / 2) delay((p.at % 8) * 45L)
                                pos.animateTo(home, tween(260, easing = FastOutSlowInEasing))
                                squash.snapTo(0.82f)
                                squash.animateTo(1f, spring(0.35f, 600f))
                            }
                        }
                        val lift by animateFloatAsState(if (held != null) 1.45f else if (selected == p.at || pos.isRunning) 1.15f else 1f,
                            spring(0.5f), label = "lift")
                        Piece(p.code, Modifier.offset { IntOffset(pos.value.x.roundToInt(), pos.value.y.roundToInt()) }
                            .zIndex(if (selected == p.at || pos.isRunning) 2f else 1f).size(cell).graphicsLayer {
                                scaleX = lift * (2f - squash.value); scaleY = lift * squash.value
                                transformOrigin = TransformOrigin(0.5f, 0.9f)
                            })
                    }
                }
                Canvas(Modifier.matchParentSize().zIndex(3f)) {
                    val to = last.getOrNull(1)
                    val c = size.width / 8
                    if (to != null && burst.value < 1f) {
                        val centre = Offset(c * (to % 8 + 0.5f), c * (7.5f - to / 8))
                        val fade = 1f - burst.value
                        drawCircle(Color(0xFFFFD166).copy(alpha = fade), c * 2 * burst.value, centre, style = Stroke(c * 0.2f * fade))
                        repeat(14) { n ->
                            val a = n * 0.449f
                            drawCircle(Color(0xFFFFF1B8).copy(alpha = fade), c * 0.1f * fade,
                                centre + Offset(cos(a), sin(a)) * (c * 1.8f * burst.value))
                        }
                    }
                    arrow?.takeIf { it.first == version }?.let { (_, a, b) ->
                        val start = Offset(c * (a % 8 + 0.5f), c * (7.5f - a / 8))
                        val end = Offset(c * (b % 8 + 0.5f), c * (7.5f - b / 8))
                        val green = Color(0xE632D583).copy(alpha = 0.5f + pulse * 0.4f)
                        val d = end - start
                        val u = d / d.getDistance()
                        val side = Offset(-u.y, u.x)
                        val neck = end - u * (c * 0.35f)
                        drawLine(green, start, neck, c * 0.16f, StrokeCap.Round)
                        drawPath(Path().apply {
                            moveTo(end.x, end.y)
                            lineTo(neck.x + side.x * c * 0.28f, neck.y + side.y * c * 0.28f)
                            lineTo(neck.x - side.x * c * 0.28f, neck.y - side.y * c * 0.28f)
                            close()
                        }, green)
                    }
                    val f = party.value
                    if (f < 1f) repeat(90) { n ->
                        val x = (n * 0.618f % 1f) * size.width + sin(f * 9 + n) * c * 0.3f
                        val y = f * size.height * (1.2f + n % 5 * 0.2f) - (n % 9) * c * 0.3f
                        rotate(f * 720 + n * 20, Offset(x, y)) {
                            drawRect(Color.hsv(n * 47f % 360, 0.75f, 1f), Offset(x, y), Size(c * 0.14f, c * 0.24f), alpha = 1f - f * f)
                        }
                    }
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = lesson == null && status.let { it.startsWith("Checkmate") || it.startsWith("Draw") },
                    modifier = Modifier.align(Alignment.Center).zIndex(3.5f),
                    enter = scaleIn(spring(0.45f, 250f)) + fadeIn(), exit = fadeOut()) {
                    Surface(shape = RoundedCornerShape(20.dp), color = Color(0xE6101418), shadowElevation = 12.dp) {
                        Text(shown(status), Modifier.padding(24.dp), color = Color(0xFFFFD166), style = MaterialTheme.typography.headlineSmall)
                    }
                }
                Box(Modifier.matchParentSize().zIndex(4f).pointerInput(px) {
                    detectDragGestures(
                        onDragStart = { o -> val i = squareAt(o); if (pieces[i] != '.') { onTap(i); drag = o } },
                        onDrag = { change, _ -> if (drag != null) { change.consume(); drag = change.position } },
                        onDragEnd = { drag?.let { onTap(squareAt(it)) }; drag = null },
                        onDragCancel = { drag = null })
                }.pointerInput(px) { detectTapGestures { onTap(squareAt(it)) } })
            }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (lesson == null && opening == null) {
                    Button(enabled = !thinking, onClick = { open(null) }) { Icon(Icons.Filled.Refresh, null); Text(" New") }
                    if (!friend) OutlinedButton(enabled = !thinking, onClick = { game.undo(); selected = null; last = emptyList(); version++ }) { Icon(Icons.AutoMirrored.Filled.Undo, null); Text(" Undo") }
                    OutlinedButton(enabled = !thinking, onClick = {
                        thinking = true
                        scope.launch {
                            val a = withContext(Dispatchers.Default) { game.advise() }
                            if (a != null) { coach = a.text; arrow = Triple(version, a.from.toInt(), a.to.toInt()) }
                            thinking = false
                        }
                    }) { Icon(Icons.Filled.Lightbulb, null); Text(" Best") }
                    OutlinedButton(enabled = !thinking, onClick = {
                        thinking = true
                        scope.launch {
                            val result = runCatching { StockfishEngine.analyse(context, game.fen(), depth = 14, multiPv = 3) }
                            result.onSuccess { lines ->
                                val uci = lines.lastOrNull { it.startsWith("bestmove ") }?.split(" ")?.getOrNull(1)
                                val depth = lines.lastOrNull { it.startsWith("info depth ") }
                                    ?.substringAfter("info depth ")?.substringBefore(' ') ?: "?"
                                val principalLines = lines.filter { it.startsWith("info depth ") && it.contains(" pv ") }
                                    .takeLast(3).mapIndexed { index, line -> "PV ${index + 1}: ${line.substringAfter(" pv ").take(42)}" }
                                val scoreLine = lines.lastOrNull { it.startsWith("info depth ") && it.contains(" score ") }
                                val scoreText = scoreLine?.let { Regex("score (cp|mate) (-?\\d+)").find(it)?.let { m -> "${m.groupValues[1]} ${m.groupValues[2]}" } } ?: "score unavailable"
                                stockfishReport = "Stockfish depth $depth • $scoreText\n" + principalLines.joinToString("\n")
                                if (uci != null && uci.length >= 4 && uci[0] in 'a'..'h' && uci[1] in '1'..'8'
                                    && uci[2] in 'a'..'h' && uci[3] in '1'..'8') {
                                    val from = (uci[1] - '1') * 8 + (uci[0] - 'a')
                                    val to = (uci[3] - '1') * 8 + (uci[2] - 'a')
                                    arrow = Triple(version, from, to)
                                    coach = "Stockfish 19 (depth $depth): best move $uci."
                                } else {
                                    coach = "Stockfish finished, but did not return a legal best-move line."
                                }
                            }.onFailure { error ->
                                coach = "Stockfish unavailable: ${error.message ?: "unknown error"}"
                            }
                            thinking = false
                        }
                    }) { Text("Stockfish") }
                    if (status.startsWith("Checkmate") || status.startsWith("Draw")) {
                        OutlinedButton(enabled = !thinking, onClick = {
                            thinking = true
                            scope.launch {
                                val baseReview = withContext(Dispatchers.Default) { game.reviewGame() }
                                reviewItems = runCatching { StockfishEngine.review(context, baseReview) }
                                    .getOrElse { baseReview }
                                tab = 3
                                thinking = false
                            }
                        }) { Text("Review Game") }
                    }
                } else Button(enabled = !thinking, onClick = { rush = 0; tab = if (opening != null) 2 else 0 }) { Text("Back") }
            }
            if (lesson == null && opening == null) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("Rosie (easy)", "Max (attacker)", "Vera (defender)").forEachIndexed { n, label ->
                    FilterChip(selected = !friend && level == n + 1, enabled = !thinking, onClick = { level = n + 1; friend = false; open(null) }, label = { Text(label) })
                }
                FilterChip(selected = friend, enabled = !thinking, onClick = { friend = true; open(null) }, label = { Text("Friend") })
            }
            if (lesson == null && opening == null) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0, 5, 10).forEach { m ->
                    FilterChip(selected = minutes == m, enabled = !thinking, onClick = { minutes = m; open(null) },
                        label = { Text(if (m == 0) "No clock" else "$m min") })
                }
            }
            BoardModeSelector(boardMode = boardMode, onModeChange = { mode ->
                boardMode = mode
                prefs.edit().putInt("board_mode", mode.storedValue).apply()
            })
            if (boardMode == BoardRenderMode.PERSPECTIVE) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { cameraYaw = (cameraYaw - 12f).coerceAtLeast(-36f) }) { Text("Orbit ◀") }
                    OutlinedButton(onClick = { cameraYaw = (cameraYaw + 12f).coerceAtMost(36f) }) { Text("Orbit ▶") }
                    OutlinedButton(onClick = { cameraTilt = (cameraTilt + 5f).coerceAtMost(32f) }) { Text("Tilt +") }
                    OutlinedButton(onClick = { cameraTilt = (cameraTilt - 5f).coerceAtLeast(0f) }) { Text("Tilt −") }
                    TextButton(onClick = { cameraYaw = 0f; cameraTilt = 12f }) { Text("Reset") }
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                themes.forEachIndexed { n, b ->
                    FilterChip(selected = theme == n, label = { Text(b.name, maxLines = 1, softWrap = false) },
                        onClick = { theme = n; prefs.edit().putInt("theme", n).apply() })
                }
            }
        }
        }
        NavigationBar {
            listOf("Learn" to Icons.Filled.School, "Play" to Icons.Filled.SportsEsports, "More" to Icons.Filled.EmojiEvents).forEachIndexed { n, (label, icon) ->
                NavigationBarItem(selected = tab == n, enabled = !thinking, icon = { Icon(icon, null) }, label = { Text(label) },
                    onClick = { rush = 0; if (n != 1) tab = n else if (lesson == null && opening == null) tab = 1 else open(null) })
            }
        }
    }
}

@Composable
private fun Loading() {
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.owl_happy), null, Modifier.size(140.dp))
        Spacer(Modifier.height(24.dp))
        CircularProgressIndicator()
        Text("Setting up the board", Modifier.padding(12.dp))
    }
}

@Composable
private fun Piece(code: Char, modifier: Modifier) {
    val art = when (code) {
        'P' -> R.drawable.wp; 'N' -> R.drawable.wn; 'B' -> R.drawable.wb; 'R' -> R.drawable.wr; 'Q' -> R.drawable.wq; 'K' -> R.drawable.wk
        'p' -> R.drawable.bp; 'n' -> R.drawable.bn; 'b' -> R.drawable.bb; 'r' -> R.drawable.br; 'q' -> R.drawable.bq; else -> R.drawable.bk
    }
    Image(painterResource(art), contentDescription = null, modifier = modifier)
}
