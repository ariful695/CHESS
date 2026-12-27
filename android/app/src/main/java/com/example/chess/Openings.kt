package com.example.chess

data class Opening(val name: String, val idea: String, val moves: String)

val openings = listOf(
    Opening("Italian Game", "Aim the bishop at the weak f7 square.", "e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6"),
    Opening("Ruy Lopez", "Pressure the knight that defends e5.", "e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1"),
    Opening("Queen's Gambit", "Offer a side pawn to win the centre.", "d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7"),
    Opening("London System", "A solid setup you can play against most replies.", "d2d4 d7d5 c1f4 g8f6 e2e3 e7e6 g1f3 c7c5"),
)
