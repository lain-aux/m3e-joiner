package com.auroxion.m3e.joiner

import android.net.Uri
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

data class PartItem(
    val uri: Uri,
    val name: String,
    val size: Long?,
)

enum class JoinStage { JOINING, WRITING, VERIFYING, DELETING }

sealed interface JoinState {

    data object Idle : JoinState

    data class Running(
        val stage: JoinStage,
        val partIndex: Int,
        val partCount: Int,
        val currentName: String,
        val bytesDone: Long,
        val bytesTotal: Long,
        val bytesPerSecond: Long,
    ) : JoinState

    data class Finished(
        val outputName: String,
        val outputBytes: Long,
        val destinationBytes: Long?,
        val deleteRequested: Boolean,
        val deletedParts: Int,
        val deleteFailures: List<String>,
    ) : JoinState

    data class Failed(val message: String) : JoinState

    data class Cancelled(val outputRemoved: Boolean) : JoinState
}

class JoinException(message: String) : Exception(message)

object Streams {

    private const val BUFFER_BYTES = 1 shl 20

    /**
     * Copies until the input ends, one megabyte at a time, so a multi-gigabyte part never sits in
     * memory. Cancelling the calling coroutine stops it at the next chunk.
     */
    suspend fun copy(input: InputStream, output: OutputStream, onChunk: (Long) -> Unit): Long {
        val buffer = ByteArray(BUFFER_BYTES)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read < 0) break
            if (read == 0) continue
            output.write(buffer, 0, read)
            total += read
            onChunk(total)
        }
        output.flush()
        return total
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "unknown"
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024.0
    var unit = 0
    while (value >= 1024.0 && unit < units.size - 1) {
        value /= 1024.0
        unit++
    }
    return if (value >= 100.0) {
        String.format(Locale.US, "%.0f %s", value, units[unit])
    } else {
        String.format(Locale.US, "%.1f %s", value, units[unit])
    }
}

fun formatRate(bytesPerSecond: Long): String =
    if (bytesPerSecond <= 0L) "" else formatBytes(bytesPerSecond) + "/s"
