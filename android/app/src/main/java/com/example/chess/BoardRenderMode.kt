package com.example.chess

/**
 * Board presentation mode. CLASSIC remains the default and keeps the existing
 * flat board interaction model; PERSPECTIVE adds a lightweight 2.5D camera tilt.
 */
enum class BoardRenderMode(val storedValue: Int) {
    CLASSIC(0),
    PERSPECTIVE(1);

    companion object {
        fun fromStored(value: Int): BoardRenderMode =
            entries.firstOrNull { it.storedValue == value } ?: CLASSIC
    }
}
