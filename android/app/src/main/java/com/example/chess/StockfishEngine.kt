package com.example.chess

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * Downloads the official Stockfish 19 Android build on demand, verifies the
 * published release-asset SHA-256, then runs it from app-private storage.
 * Only the ABI matching the device is downloaded (the archives are ~80 MB).
 */
object StockfishEngine {
    private data class ReleaseAsset(val url: String, val sha256: String)

    private val assets = mapOf(
        "arm64-v8a" to ReleaseAsset(
            "https://github.com/official-stockfish/Stockfish/releases/download/sf_19/stockfish-android-arm64-universal.tar.gz",
            "ebb24051aa4a222b4daaf049b882ecf1163d370c128fe02316602643f4d5e426"
        ),
        "armeabi-v7a" to ReleaseAsset(
            "https://github.com/official-stockfish/Stockfish/releases/download/sf_19/stockfish-android-armv7-neon.tar.gz",
            "47c34963f1cdf4a6af34c1b5294f7a4e2679b3eb52698c324855af2c6486024b"
        )
    )

    suspend fun analyse(context: Context, fen: String): List<String> = withContext(Dispatchers.IO) {
        val executable = installIfNeeded(context.applicationContext)
        StockfishUci(executable.absolutePath).use { engine ->
            check(engine.start()) { "Stockfish did not complete the UCI handshake." }
            engine.analyse(fen, depth = 14, multiPv = 1, timeoutMs = 20_000L)
        }
    }

    private fun installIfNeeded(context: Context): File {
        val abi = Build.SUPPORTED_ABIS.firstOrNull { it in assets }
            ?: error("This device architecture is not supported by the bundled Stockfish builds.")
        val target = File(context.filesDir, "engines/stockfish-19-$abi")
        if (target.isFile && target.canExecute()) return target

        val asset = assets.getValue(abi)
        val archive = File(context.cacheDir, "stockfish-19-$abi.tar.gz")
        download(asset.url, archive)
        check(sha256(archive).equals(asset.sha256, ignoreCase = true)) {
            "Stockfish download checksum did not match the official release."
        }

        target.parentFile?.mkdirs()
        val temporary = File(target.parentFile, target.name + ".tmp")
        try {
            extractStockfish(archive, temporary)
            check(temporary.length() > 1_000_000L) { "Downloaded Stockfish executable is incomplete." }
            check(temporary.setExecutable(true, true) || temporary.canExecute()) {
                "Could not mark Stockfish executable."
            }
            check(temporary.renameTo(target)) { "Could not install Stockfish in app storage." }
        } finally {
            temporary.delete()
            archive.delete()
        }
        check(target.canExecute()) { "Stockfish executable permission is missing." }
        return target
    }

    private fun download(url: String, destination: File) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true
            connectTimeout = 20_000
            readTimeout = 90_000
            setRequestProperty("User-Agent", "ChessCoach-Android")
        }
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK) {
                "Stockfish download failed (HTTP ${connection.responseCode})."
            }
            connection.inputStream.use { input ->
                FileOutputStream(destination).use { output -> input.copyTo(output, 128 * 1024) }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(128 * 1024).use { input ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Extract only the engine executable from the official gzip-compressed tar archive. */
    private fun extractStockfish(archive: File, destination: File) {
        GZIPInputStream(BufferedInputStream(archive.inputStream(), 128 * 1024)).use { input ->
            val header = ByteArray(512)
            while (true) {
                readFully(input, header)
                if (header.all { it == 0.toByte() }) break
                val name = tarString(header, 0, 100)
                val prefix = tarString(header, 345, 155)
                val path = if (prefix.isEmpty()) name else "$prefix/$name"
                val size = tarOctal(header, 124, 12)
                val type = header[156].toInt().toChar()
                val isRegular = type == '\u0000' || type == '0'
                if (isRegular && path.substringAfterLast('/') == "stockfish") {
                    FileOutputStream(destination).use { output -> copyExactly(input, output, size) }
                    skipExactly(input, padding(size))
                    return
                }
                skipExactly(input, size + padding(size))
            }
        }
        error("The official Stockfish archive did not contain a stockfish executable.")
    }

    private fun tarString(bytes: ByteArray, offset: Int, length: Int): String {
        val end = (offset until offset + length).firstOrNull { bytes[it] == 0.toByte() } ?: offset + length
        return String(bytes, offset, end - offset, Charsets.UTF_8)
    }

    private fun tarOctal(bytes: ByteArray, offset: Int, length: Int): Long {
        val raw = tarString(bytes, offset, length).trim().trim('\u0000', ' ')
        return if (raw.isEmpty()) 0L else raw.toLong(8)
    }

    private fun padding(size: Long): Long = (512L - size % 512L) % 512L

    private fun readFully(input: java.io.InputStream, buffer: ByteArray) {
        var offset = 0
        while (offset < buffer.size) {
            val count = input.read(buffer, offset, buffer.size - offset)
            if (count < 0) throw java.io.EOFException("Unexpected end of Stockfish archive.")
            offset += count
        }
    }

    private fun copyExactly(input: java.io.InputStream, output: FileOutputStream, length: Long) {
        var remaining = length
        val buffer = ByteArray(128 * 1024)
        while (remaining > 0) {
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (count < 0) throw java.io.EOFException("Stockfish executable was truncated.")
            output.write(buffer, 0, count)
            remaining -= count
        }
    }

    private fun skipExactly(input: java.io.InputStream, length: Long) {
        var remaining = length
        val buffer = ByteArray(8192)
        while (remaining > 0) {
            val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (count < 0) throw java.io.EOFException("Unexpected end of Stockfish archive.")
            remaining -= count
        }
    }
}
