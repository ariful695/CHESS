package com.example.chess

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PuzzleDataTest {
    private val validFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

    @Test
    fun parsesQuotedFieldsAndCommaInsideGameUrl() {
        val row = "puzzle-1,$validFen,\"e2e4 e7e5\",1500,80,95,1200,\"fork pin\",\"https://lichess.org/training?x=1,2\""
        val puzzle = ChessPuzzle.fromCsvLine(row)
        assertNotNull(puzzle)
        assertEquals("puzzle-1", puzzle!!.id)
        assertEquals(listOf("e2e4", "e7e5"), puzzle.movesUci)
        assertEquals(setOf("fork", "pin"), puzzle.themes)
        assertEquals("https://lichess.org/training?x=1,2", puzzle.gameUrl)
    }

    @Test
    fun parsesEscapedQuotesInsideQuotedField() {
        val row = "puzzle-2,$validFen,\"e2e4\",1400,70,90,1000,opening,\"https://example.org/\"\"quoted\"\"\""
        assertEquals("https://example.org/\"quoted\"", ChessPuzzle.fromCsvLine(row)?.gameUrl)
    }

    @Test
    fun rejectsMalformedOrAmbiguousCsvRows() {
        assertNull(ChessPuzzle.fromCsvLine("puzzle-1,$validFen,\"e2e4,1500,80,95,1200,fork,url"))
        assertNull(ChessPuzzle.fromCsvLine("puzzle-1,$validFen,e2e4\",1500,80,95,1200,fork,url"))
        assertNull(ChessPuzzle.fromCsvLine("puzzle-1,$validFen,e2e4,1500,80,95,1200,fork,url,extra"))
        assertNull(ChessPuzzle.fromCsvLine("puzzle-1,$validFen,e2e4,1500,80,95,1200,fork,url\ncontinued"))
    }

    @Test
    fun rejectsInvalidNumbersAndMoveTokens() {
        assertNull(ChessPuzzle.fromCsvLine("puzzle-1,$validFen,e2e4,not-a-number,80,95,1200,fork,url"))
        assertNull(ChessPuzzle.fromCsvLine("puzzle-1,$validFen,not-a-move,1500,80,95,1200,fork,url"))
    }
}

class PuzzleScheduleTest {
    @Test
    fun goodReviewsIncreaseIntervalAndAgainResetsRepetitions() {
        val first = PuzzleSchedule("p1").review(ReviewGrade.GOOD, today = 100, now = 1_000)
        assertEquals(1, first.repetitions)
        assertEquals(1, first.intervalDays)
        assertEquals(101L, first.dueEpochDay)

        val second = first.review(ReviewGrade.GOOD, today = 101, now = 2_000)
        assertEquals(2, second.repetitions)
        assertEquals(6, second.intervalDays)
        assertEquals(107L, second.dueEpochDay)

        val retry = second.review(ReviewGrade.AGAIN, today = 107, now = 3_000)
        assertEquals(0, retry.repetitions)
        assertEquals(1, retry.intervalDays)
        assertEquals(108L, retry.dueEpochDay)
        assertEquals(1, retry.lapses)
        assertEquals(3_000L, retry.lastReviewedAt)
    }

    @Test
    fun easyFirstReviewGetsLongerInitialInterval() {
        val schedule = PuzzleSchedule("p2").review(ReviewGrade.EASY, today = 50, now = 99)
        assertEquals(1, schedule.repetitions)
        assertEquals(4, schedule.intervalDays)
        assertEquals(54L, schedule.dueEpochDay)
    }
}
