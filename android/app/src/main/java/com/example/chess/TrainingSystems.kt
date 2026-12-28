package com.example.chess

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * Lichess puzzle record. The CSV columns used by the public puzzle database are:
 * PuzzleId,FEN,Moves,Rating,RatingDeviation,Popularity,NbPlays,Themes,GameUrl
 */
data class ChessPuzzle(
    val id: String,
    val fen: String,
    val movesUci: List<String>,
    val rating: Int,
    val ratingDeviation: Int,
    val popularity: Int,
    val themes: Set<String>,
    val gameUrl: String
) {
    init {
        require(id.isNotBlank())
        require(fen.split(' ').size >= 4)
        require(movesUci.isNotEmpty() && movesUci.all { it.length in 4..5 })
        require(rating > 0)
    }

    companion object {
        /** Parses one RFC-4180-style CSV record, including quoted fields and escaped quotes. */
        fun fromCsvLine(line: String): ChessPuzzle? {
            val fields = mutableListOf<String>()
            val cell = StringBuilder()
            var quoted = false
            var i = 0
            while (i < line.length) {
                val ch = line[i]
                when {
                    ch == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> {
                        cell.append('"'); i++
                    }
                    ch == '"' -> quoted = !quoted
                    ch == ',' && !quoted -> { fields += cell.toString(); cell.setLength(0) }
                    else -> cell.append(ch)
                }
                i++
            }
            if (quoted) return null
            fields += cell.toString()
            if (fields.size < 9 || fields[0] == "PuzzleId") return null
            return runCatching {
                ChessPuzzle(
                    id = fields[0],
                    fen = fields[1],
                    movesUci = fields[2].trim().split(Regex("\\s+")).filter(String::isNotBlank),
                    rating = fields[3].toInt(),
                    ratingDeviation = fields[4].toInt(),
                    popularity = fields[5].toInt(),
                    themes = fields[7].split(' ').filter(String::isNotBlank).toSet(),
                    gameUrl = fields[8]
                )
            }.getOrNull()
        }
    }
}

enum class ReviewGrade { AGAIN, HARD, GOOD, EASY }

data class PuzzleSchedule(
    val puzzleId: String,
    val repetitions: Int = 0,
    val easeFactor: Double = 2.5,
    val intervalDays: Int = 0,
    val dueEpochDay: Long = LocalDate.now().toEpochDay(),
    val lapses: Int = 0,
    val lastReviewedAt: Long = 0L
) {
    fun review(grade: ReviewGrade, today: Long = LocalDate.now().toEpochDay(), now: Long = System.currentTimeMillis()): PuzzleSchedule {
        val q = when (grade) {
            ReviewGrade.AGAIN -> 0
            ReviewGrade.HARD -> 3
            ReviewGrade.GOOD -> 4
            ReviewGrade.EASY -> 5
        }
        if (q < 3) {
            return copy(repetitions = 0, easeFactor = (easeFactor - 0.2).coerceAtLeast(1.3),
                intervalDays = 1, dueEpochDay = today + 1, lapses = lapses + 1, lastReviewedAt = now)
        }
        val ease = (easeFactor + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02))).coerceAtLeast(1.3)
        val interval = when (repetitions) {
            0 -> if (grade == ReviewGrade.EASY) 4 else 1
            1 -> if (grade == ReviewGrade.EASY) 7 else 6
            else -> (intervalDays * ease * if (grade == ReviewGrade.HARD) 1.2 else 1.0).toInt().coerceAtLeast(intervalDays + 1)
        }
        return copy(repetitions = repetitions + 1, easeFactor = ease, intervalDays = interval,
            dueEpochDay = today + interval, lastReviewedAt = now)
    }
}

/** Small offline-first persistence layer; puzzle content is cached separately from review state. */
class PuzzleProgressStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("puzzle_review_v1", Context.MODE_PRIVATE)

    @Synchronized
    fun get(puzzleId: String): PuzzleSchedule {
        val raw = prefs.getString(puzzleId, null) ?: return PuzzleSchedule(puzzleId)
        return runCatching {
            val o = JSONObject(raw)
            PuzzleSchedule(
                puzzleId = puzzleId,
                repetitions = o.optInt("repetitions"),
                easeFactor = o.optDouble("easeFactor", 2.5),
                intervalDays = o.optInt("intervalDays"),
                dueEpochDay = o.optLong("dueEpochDay", LocalDate.now().toEpochDay()),
                lapses = o.optInt("lapses"),
                lastReviewedAt = o.optLong("lastReviewedAt")
            )
        }.getOrDefault(PuzzleSchedule(puzzleId))
    }

    @Synchronized
    fun put(schedule: PuzzleSchedule) {
        val o = JSONObject().put("repetitions", schedule.repetitions)
            .put("easeFactor", schedule.easeFactor).put("intervalDays", schedule.intervalDays)
            .put("dueEpochDay", schedule.dueEpochDay).put("lapses", schedule.lapses)
            .put("lastReviewedAt", schedule.lastReviewedAt)
        prefs.edit().putString(schedule.puzzleId, o.toString()).apply()
    }

    fun dueIds(today: Long = LocalDate.now().toEpochDay()): List<String> =
        prefs.all.keys.filter { get(it).dueEpochDay <= today }

    fun record(puzzleId: String, grade: ReviewGrade, today: Long = LocalDate.now().toEpochDay()) {
        put(get(puzzleId).review(grade, today))
    }
}

/** UCI protocol adapter. The caller supplies a bundled Stockfish executable path. */
class StockfishUci(private val executablePath: String) : AutoCloseable {
    private var process: Process? = null
    private var input: java.io.BufferedWriter? = null
    private var output: java.io.BufferedReader? = null

    @Synchronized
    fun start(): Boolean = runCatching {
        if (process?.isAlive == true) return true
        val p = ProcessBuilder(executablePath).redirectErrorStream(true).start()
        process = p
        input = p.outputStream.bufferedWriter()
        output = p.inputStream.bufferedReader()
        send("uci")
        awaitLine("uciok", 5000)
        send("isready")
        awaitLine("readyok", 5000)
        true
    }.getOrDefault(false)

    @Synchronized
    fun analyse(fen: String, depth: Int = 12, multiPv: Int = 2, timeoutMs: Long = 8000): List<String> {
        require(depth in 1..30 && multiPv in 1..5)
        if (!start()) return emptyList()
        send("setoption name MultiPV value $multiPv")
        send("position fen $fen")
        send("go depth $depth")
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        val lines = mutableListOf<String>()
        while (System.nanoTime() < deadline) {
            val line = output?.readLine() ?: break
            if (line.startsWith("info ") && line.contains(" pv ")) lines += line
            if (line.startsWith("bestmove ")) { lines += line; break }
        }
        if (lines.none { it.startsWith("bestmove ") }) send("stop")
        return lines
    }

    private fun send(command: String) { input?.apply { write(command); newLine(); flush() } }
    private fun awaitLine(expected: String, timeoutMs: Long): Boolean {
        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
        while (System.nanoTime() < deadline) if (output?.readLine()?.contains(expected) == true) return true
        return false
    }

    @Synchronized
    override fun close() {
        runCatching { send("quit") }
        runCatching { process?.destroy() }
        process = null; input = null; output = null
    }
}

/** Purely visual state vocabulary shared by Owl and board effects. */
enum class OwlMood { THINKING, HAPPY, SAD, VICTORY, NEUTRAL }
