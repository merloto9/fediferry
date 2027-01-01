/*
 * FediFerry — share a meme screenshot straight to Mastodon.
 * Copyright (C) 2026 Jasper Ramthun
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package app.fediferry.drafts

import app.fediferry.api.PostDto
import app.fediferry.backend.PostBackend
import app.fediferry.client.ServerException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** What was typed into a draft and has not been saved yet. */
@Serializable
data class UnsavedEdit(
    /** Whose draft it is: [PostBackend.key]. */
    val project: String,
    /** The draft the edit was made on. */
    val base: PostDto,
    val edited: PostDto,
    /** Saving it was tried and failed; false while it is on its way. */
    val failed: Boolean = false,
)

/**
 * Saves a draft after its editor has closed, so going back never waits for
 * the server. An edit is kept in a file until it is saved: without a
 * connection it waits for the next try, or for the draft to be opened again.
 *
 * An edit another phone's change got ahead of is given up, as in the editor:
 * nobody's text is written over unseen. [lost] says so.
 */
class UnsavedEdits(private val file: File, private val scope: CoroutineScope) {

    private val json = Json { ignoreUnknownKeys = true }
    // Left from before the app was stopped: whatever was on its way then did not arrive for certain.
    private val _all = MutableStateFlow(read().map { it.copy(failed = true) })
    val all: StateFlow<List<UnsavedEdit>> = _all.asStateFlow()

    private val _lost = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** Error codes, for [ServerMessages]. */
    val lost: SharedFlow<String> = _lost

    private val running = ConcurrentHashMap<String, Job>()

    fun of(project: String, postId: String): UnsavedEdit? = _all.value.firstOrNull { it.project == project && it.base.id == postId }

    /** Waits for a save of this draft that is under way. */
    suspend fun settle(postId: String) {
        running[postId]?.join()
    }

    fun forget(postId: String) {
        if (_all.value.any { it.base.id == postId }) change { all -> all.filterNot { it.base.id == postId } }
    }

    /**
     * Saves what differs between [base] and [edited], then lets go of the
     * draft's lock. Both are null when nothing could be edited. [latest] gives
     * them again once a save the editor had already started is through.
     */
    fun leave(backend: PostBackend, postId: String, base: PostDto?, edited: PostDto?, latest: suspend () -> Pair<PostDto, PostDto>?) {
        keep(backend, base, edited)
        run(postId) {
            latest()?.let { (from, to) -> if (DraftEditorViewModel.diff(from, to) == null) forget(postId) else keep(backend, from, to) }
            val edit = of(backend.key, postId)
            if (edit == null) attempt { backend.unlockPost(postId) } else save(backend, edit)
        }
    }

    /** Tries again to save what could not be. */
    fun retry(backend: PostBackend) = _all.value.filter { it.project == backend.key && it.failed }.forEach { edit ->
        val id = edit.base.id
        if (running[id]?.isActive != true) run(id) { of(backend.key, id)?.let { save(backend, it) } }
    }

    private fun run(postId: String, block: suspend () -> Unit) {
        val before = running[postId]
        val job = scope.launch {
            before?.join()
            block()
        }
        running[postId] = job
        job.invokeOnCompletion { running.remove(postId, job) }
    }

    private suspend fun save(backend: PostBackend, edit: UnsavedEdit) {
        val id = edit.base.id
        val patch = DraftEditorViewModel.diff(edit.base, edit.edited) ?: return forget(id)
        // The lock may have run out since the edit was made.
        val failure = attempt {
            backend.lockPost(id)
            backend.patchPost(id, edit.base.version, patch)
        }
        when (failure?.code) {
            null -> if (failure == null) forget(id) else markFailed(id)
            "post.version_conflict" -> {
                // Saved after all, only the answer got lost? Then nothing is missing.
                var now: PostDto? = null
                if (attempt { now = backend.post(id) } != null) return markFailed(id)
                forget(id)
                if (now?.let { DraftEditorViewModel.diff(it, edit.edited) } != null) _lost.tryEmit(LOST)
            }
            "post.not_draft", "not_found" -> {
                forget(id)
                _lost.tryEmit(LOST)
            }
            else -> markFailed(id)
        }
        if (failure?.unreachable != true) attempt { backend.unlockPost(id) }
    }

    /** Null when [block] went through. */
    private suspend fun attempt(block: suspend () -> Unit): ServerException? = try {
        block()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: ServerException) {
        e
    } catch (_: Exception) {
        ServerException(500, "client.unknown")
    }

    private fun keep(backend: PostBackend, base: PostDto?, edited: PostDto?) {
        if (base == null || edited == null || DraftEditorViewModel.diff(base, edited) == null) return
        change { all -> all.filterNot { it.base.id == base.id } + UnsavedEdit(backend.key, base, edited) }
    }

    private fun markFailed(postId: String) = change { all -> all.map { if (it.base.id == postId) it.copy(failed = true) else it } }

    private fun change(block: (List<UnsavedEdit>) -> List<UnsavedEdit>) {
        _all.update(block)
        scope.launch { write() }
    }

    private fun read(): List<UnsavedEdit> = runCatching { json.decodeFromString<List<UnsavedEdit>>(file.readText()) }.getOrDefault(emptyList())

    @Synchronized
    private fun write() {
        // Without the file, an edit not saved before the app is stopped is gone; while it runs, nothing is.
        runCatching {
            val edits = _all.value
            if (edits.isEmpty()) {
                file.delete()
                return
            }
            val next = File(file.parentFile, file.name + ".new")
            next.writeText(json.encodeToString(edits))
            next.renameTo(file)
        }
    }

    companion object {
        const val LOST = "edit.lost"
    }
}
