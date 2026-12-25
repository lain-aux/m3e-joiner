package com.auroxion.m3e.joiner

import android.app.Application
import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class JoinerViewModel(application: Application) : AndroidViewModel(application) {

    private val resolver: ContentResolver get() = getApplication<Application>().contentResolver
    private val cache get() = getApplication<Application>().cacheDir

    private val _parts = MutableStateFlow<List<PartItem>>(emptyList())
    val parts: StateFlow<List<PartItem>> = _parts.asStateFlow()

    private val _state = MutableStateFlow<JoinState>(JoinState.Idle)
    val state: StateFlow<JoinState> = _state.asStateFlow()

    private var job: Job? = null

    val busy: Boolean get() = job?.isActive == true

    fun addUris(uris: List<Uri>) {
        if (busy) return
        val known = _parts.value.mapTo(HashSet()) { it.uri }
        val fresh = ArrayList<PartItem>()
        for (uri in uris) {
            if (!known.add(uri)) continue
            val info = Saf.info(resolver, uri)
            fresh += PartItem(uri, info?.name ?: uri.lastPathSegment ?: "unnamed", info?.size)
        }
        if (fresh.isEmpty()) return
        _parts.value = naturalSort(_parts.value + fresh)
        if (_state.value !is JoinState.Running) _state.value = JoinState.Idle
    }

    fun addFolder(treeUri: Uri) {
        if (busy) return
        viewModelScope.launch(Dispatchers.IO) {
            val children = Saf.children(resolver, treeUri)
            if (children.isEmpty()) return@launch
            val known = _parts.value.mapTo(HashSet()) { it.uri }
            val fresh = children.filter { known.add(it.uri) }.map { PartItem(it.uri, it.name, it.size) }
            if (fresh.isEmpty()) return@launch
            _parts.value = naturalSort(_parts.value + fresh)
        }
    }

    fun sortNaturally() {
        if (busy) return
        _parts.value = naturalSort(_parts.value)
    }

    fun move(index: Int, offset: Int) {
        if (busy) return
        val list = _parts.value.toMutableList()
        val target = index + offset
        if (index !in list.indices || target !in list.indices) return
        list.add(target, list.removeAt(index))
        _parts.value = list
    }

    fun remove(index: Int) {
        if (busy) return
        _parts.value = _parts.value.filterIndexed { i, _ -> i != index }
    }

    fun clear() {
        if (busy) return
        _parts.value = emptyList()
        _state.value = JoinState.Idle
    }

    fun dismissResult() {
        if (_state.value !is JoinState.Running) _state.value = JoinState.Idle
    }

    fun cancel() {
        job?.cancel()
    }

    fun totalKnownBytes(): Long = _parts.value.sumOf { it.size ?: 0L }

    fun anySizeUnknown(): Boolean = _parts.value.any { it.size == null }

    fun suggestedName(): String = suggestOutputName(_parts.value.map { it.name })

    fun start(outputUri: Uri, deleteParts: Boolean) {
        if (busy) return
        val snapshot = _parts.value
        if (snapshot.isEmpty()) return
        job = viewModelScope.launch(Dispatchers.IO) { run(snapshot, outputUri, deleteParts) }
    }

    private suspend fun run(parts: List<PartItem>, outputUri: Uri, deleteParts: Boolean) {
        val temp = File.createTempFile("join-", ".tmp", cache)
        try {
            val declaredTotal = sumSizes(parts)
            val total = declaredTotal ?: parts.sumOf { it.size ?: 0L }

            var lastEmitAt = 0L
            var lastEmitBytes = 0L
            var rate = 0L
            fun emit(stage: JoinStage, index: Int, name: String, done: Long) {
                val now = System.currentTimeMillis()
                if (now - lastEmitAt < 120L) return
                val span = now - lastEmitAt
                if (span > 0) rate = (done - lastEmitBytes) * 1000L / span
                lastEmitAt = now
                lastEmitBytes = done
                _state.value = JoinState.Running(stage, index, parts.size, name, done, total, rate)
            }

            _state.value = JoinState.Running(JoinStage.JOINING, 0, parts.size, parts.first().name, 0L, total, 0L)

            var written = 0L
            FileOutputStream(temp).use { sink ->
                parts.forEachIndexed { index, part ->
                    val source = resolver.openInputStream(part.uri)
                        ?: throw JoinException("Could not open \"" + part.name + "\" for reading.")
                    source.use { input ->
                        written += Streams.copy(input, sink) { done ->
                            emit(JoinStage.JOINING, index, part.name, written + done)
                        }
                    }
                    _state.value = JoinState.Running(JoinStage.JOINING, index + 1, parts.size, part.name, written, total, rate)
                    lastEmitBytes = written
                    lastEmitAt = System.currentTimeMillis()
                }
            }

            val joinedBytes = temp.length()
            if (declaredTotal != null && joinedBytes != declaredTotal) {
                throw JoinException(
                    "The joined file is " + formatBytes(joinedBytes) + " but the parts add up to " +
                        formatBytes(declaredTotal) + ". Nothing was deleted.",
                )
            }

            _state.value = JoinState.Running(JoinStage.WRITING, parts.size, parts.size, "Writing the destination", 0L, joinedBytes, 0L)
            val destination = resolver.openOutputStream(outputUri, "wt")
                ?: throw JoinException("Could not open the destination for writing.")
            var copied = 0L
            destination.use { sink ->
                FileInputStream(temp).use { input ->
                    copied = Streams.copy(input, sink) { done ->
                        emit(JoinStage.WRITING, parts.size, "Writing the destination", done)
                    }
                }
            }
            if (copied != joinedBytes) {
                val removed = Saf.delete(resolver, outputUri)
                val tail = if (removed) {
                    "The partial file was removed and no part was deleted."
                } else {
                    "No part was deleted; the partial file could not be removed, delete it by hand."
                }
                throw JoinException(
                    "Only " + formatBytes(copied) + " of " + formatBytes(joinedBytes) + " reached the destination. " + tail,
                )
            }

            _state.value = JoinState.Running(JoinStage.VERIFYING, parts.size, parts.size, "Checking the sizes", joinedBytes, joinedBytes, 0L)
            val afterJoin = sumSizes(parts)
            if (afterJoin != null && afterJoin != copied) {
                val removed = Saf.delete(resolver, outputUri)
                val tail = if (removed) {
                    "The output was removed and no part was deleted."
                } else {
                    "No part was deleted; the output could not be removed, delete it by hand."
                }
                throw JoinException(
                    "The parts changed while joining: they now add up to " + formatBytes(afterJoin) +
                        " but the output is " + formatBytes(copied) + ". " + tail,
                )
            }
            val destinationBytes = Saf.size(resolver, outputUri)
            val outputName = Saf.name(resolver, outputUri) ?: outputUri.lastPathSegment ?: "output"

            var deleted = 0
            val failures = ArrayList<String>()
            if (deleteParts) {
                _state.value = JoinState.Running(JoinStage.DELETING, parts.size, parts.size, "Deleting the parts", joinedBytes, joinedBytes, 0L)
                for (part in parts) {
                    if (Saf.delete(resolver, part.uri)) deleted++ else failures += part.name
                }
            }

            temp.delete()
            _parts.value = if (deleteParts) parts.filter { it.name in failures } else parts
            _state.value = JoinState.Finished(
                outputName = outputName,
                outputBytes = copied,
                destinationBytes = destinationBytes,
                deleteRequested = deleteParts,
                deletedParts = deleted,
                deleteFailures = failures,
            )
        } catch (cancelled: CancellationException) {
            temp.delete()
            val removed = Saf.delete(resolver, outputUri)
            _state.value = JoinState.Cancelled(outputRemoved = removed)
            throw cancelled
        } catch (failure: Throwable) {
            temp.delete()
            Saf.delete(resolver, outputUri)
            _state.value = JoinState.Failed(failure.message ?: "The join failed.")
        }
    }

    /** Null when any part does not report a size; callers must then fall back to counting bytes. */
    private fun sumSizes(parts: List<PartItem>): Long? {
        var total = 0L
        for (part in parts) {
            val size = Saf.size(resolver, part.uri) ?: return null
            total += size
        }
        return total
    }

    private fun naturalSort(list: List<PartItem>): List<PartItem> =
        list.sortedWith(
            compareBy<PartItem, String>(NaturalOrder) { part -> part.name }
                .thenBy { part -> part.uri.toString() },
        )

    companion object {

        private val partSuffixes = listOf(
            Regex("(?i)[._-]part[._-]?\\d{1,4}$"),
            Regex("(?i)[._-]\\d{1,4}$"),
        )

        fun suggestOutputName(names: List<String>): String {
            val first = names.firstOrNull() ?: return "joined.bin"
            for (suffix in partSuffixes) {
                val stripped = first.replace(suffix, "")
                if (stripped.isNotEmpty() && stripped != first) return stripped
            }
            return first
        }
    }
}
