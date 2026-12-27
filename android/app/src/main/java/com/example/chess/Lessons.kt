package com.example.chess

data class Lesson(val title: String, val task: String, val fen: String, val move: String, val kind: String)

val lessons = listOf(
    Lesson("Rook", "Rooks move in straight lines. Take the knight.", "4k3/8/8/3n4/8/8/8/3RK3 w - - 0 1", "d1d5", "basics"),
    Lesson("Bishop", "Bishops move diagonally. Take the rook.", "4k3/8/8/6r1/8/8/8/2B1K3 w - - 0 1", "c1g5", "basics"),
    Lesson("Promotion", "A pawn reaching the last rank becomes a queen.", "8/4P1k1/8/8/8/8/8/4K3 w - - 0 1", "e7e8", "basics"),
    Lesson("Back rank", "The king is trapped by its own pawns. Checkmate it.", "6k1/5ppp/8/8/8/8/8/R5K1 w - - 0 1", "a1a8", "mate"),
    Lesson("Queen and king", "Let your king protect the queen. Checkmate.", "7k/8/5K2/8/8/8/6Q1/8 w - - 0 1", "g2g7", "mate"),
    Lesson("Knight fork", "Attack the king and rook at once.", "r3k3/8/8/1N6/8/8/8/4K3 w - - 0 1", "b5c7", "tactic"),
    Lesson("Skewer", "Check the king to win the queen behind it.", "4q3/8/8/4k3/8/8/8/R5K1 w - - 0 1", "a1e1", "tactic"),
    Lesson("Smothered mate", "The king has no room. Use your knight.", "6rk/6pp/8/6N1/8/8/8/6K1 w - - 0 1", "g5f7", "mate"),
    Lesson("King escape", "Your king can capture too. Take the queen.", "7k/8/8/8/8/8/3q4/4K3 w - - 0 1", "e1d2", "basics"),
    Lesson("Pawn capture", "Pawns capture diagonally.", "4k3/8/8/3r4/4P3/8/8/4K3 w - - 0 1", "e4d5", "basics"),
    Lesson("Queen", "The queen moves in any straight line. Take the bishop.", "4k3/8/8/8/b7/8/8/3QK3 w - - 0 1", "d1a4", "basics"),
    Lesson("Castling", "Tuck your king away: castle.", "4k3/8/8/8/8/8/8/4K2R w K - 0 1", "e1g1", "basics"),
    Lesson("En passant", "Capture the pawn that just ran past you.", "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1", "e5d6", "basics"),
    Lesson("Two rooks", "Use both rooks to checkmate.", "7k/1R6/8/8/8/8/8/R5K1 w - - 0 1", "a1a8", "mate"),
    Lesson("Arabian mate", "Rook and knight work together. Checkmate.", "7k/R7/5N2/8/8/8/8/6K1 w - - 0 1", "a7h7", "mate"),
    Lesson("Scholar's mate", "Strike the weak f7 square.", "r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5Q2/PPPP1PPP/RNB1K1NR w KQkq - 0 1", "f3f7", "mate"),
    Lesson("Pin", "Pin the queen against the king.", "4k3/4q3/8/8/8/8/3K4/R7 w - - 0 1", "a1e1", "tactic"),
    Lesson("Pawn fork", "One pawn, two targets.", "4k3/8/2n1b3/8/3P4/8/8/4K3 w - - 0 1", "d4d5", "tactic"),
    Lesson("Discovered attack", "Move the bishop with check to uncover your rook.", "4q1k1/8/8/8/4B3/8/8/4R1K1 w - - 0 1", "e4h7", "tactic"),
    Lesson("Queen fork", "Check the king and hit the rook.", "r3k3/8/8/8/8/8/8/3QK3 w - - 0 1", "d1a4", "tactic"),
)
