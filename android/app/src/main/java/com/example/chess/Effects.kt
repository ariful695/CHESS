package com.example.chess

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool

class Sounds(context: Context) {
    var muted = false
    private val pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).build()).build()
    private val ids = listOf(R.raw.move, R.raw.capture, R.raw.check, R.raw.correct, R.raw.wrong, R.raw.win)
        .associateWith { pool.load(context, it, 1) }
    fun play(sound: Int) { if (!muted) ids[sound]?.let { pool.play(it, 1f, 1f, 1, 0, 1f) } }
    fun release() = pool.release()
}
