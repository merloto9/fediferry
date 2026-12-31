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
package app.fediferry.review

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.fediferry.api.ChannelDto
import app.fediferry.api.LabelDto
import app.fediferry.api.PostDto
import app.fediferry.api.PostStages
import app.fediferry.api.ReviewFolderDto
import app.fediferry.api.ReviewFolderInput
import app.fediferry.api.ReviewPatch
import app.fediferry.api.PlanModes
import app.fediferry.api.PlanRequest
import app.fediferry.backend.PostBackend
import app.fediferry.backend.ScreenCache
import app.fediferry.client.ServerException
import app.fediferry.di.ServiceLocator
import app.fediferry.find.Choice
import app.fediferry.find.Facet
import app.fediferry.find.PostFinder
import app.fediferry.find.PostQuery
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ReviewState(
    val posts: List<PostDto> = emptyList(),
    val folders: List<ReviewFolderDto> = emptyList(),
    val labels: List<LabelDto> = emptyList(),
    val channels: List<ChannelDto> = emptyList(),
    /** The open folder; null at the top. */
    val folderId: String? = null,
    val query: PostQuery = PostQuery(),
    val loadedOnce: Boolean = false,
    val error: String? = null,
) {
    private val finder get() = PostFinder(channels, folders)

    val folder: ReviewFolderDto? get() = folders.firstOrNull { it.id == folderId }

    /** Where [query] looks: the open folder, or at the top every post, whatever folder it is in. */
    val within: List<PostDto> by lazy { folder?.let(::postsIn) ?: posts }

    /**
     * The posts shown as tiles. Like a file manager: a folder shows its own
     * posts, and the top those in none, beside the folders.
     */
    val shown: List<PostDto> by lazy {
        val here = if (folder == null && !query.isActive) posts.filter { p -> folders.none { it.id == p.reviewFolderId } } else within
        finder.find(here, query)
    }
    val choices: Map<Facet, List<Choice>> by lazy { Facet.entries.associateWith { finder.choices(within, query, it) } }
    val withoutAltText: Int by lazy { finder.withoutAltText(within, query) }

    fun postsIn(folder: ReviewFolderDto): List<PostDto> = posts.filter { it.reviewFolderId == folder.id }
}

/**
 * The project's ready posts: frozen, waiting to be scheduled, and sorted into
 * review folders and labels. Follows the change feed like the drafts do.
 */
class ReviewViewModel(app: Application) : AndroidViewModel(app) {

    private val backend: PostBackend? get() = ServiceLocator.backend(getApplication())

    // What this tab showed last, at once; it is read again in the background.
    private val _state = MutableStateFlow(ScreenCache.get<ReviewState>(ServiceLocator.backend(app), SCREEN)?.copy(error = null) ?: ReviewState())
    val state: StateFlow<ReviewState> = _state

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    private var follow: Job? = null

    init {
        viewModelScope.launch {
            _state.collect { if (it.loadedOnce) ScreenCache.put(ServiceLocator.backend(getApplication()), SCREEN, it) }
        }
    }

    fun start() {
        refresh()
        if (follow?.isActive == true) return
        val source = backend ?: return
        follow = viewModelScope.launch {
            // Back in reach after a gap: read again rather than wait for the next change.
            launch {
                var wasOk = source.reachable.value.ok
                source.reachable.collect { r -> if (r.ok && !wasOk) refresh(); wasOk = r.ok }
            }
            source.changes().collect { types -> if (types.any { it in WATCHED }) refresh() }
        }
    }

    fun stop() {
        follow?.cancel()
        follow = null
    }

    /** Opens a folder, or with null goes back to the top; either way with everything in it. */
    fun openFolder(id: String?) = _state.update { it.copy(folderId = id, query = it.query.cleared()) }

    fun setQuery(query: PostQuery) = _state.update { it.copy(query = query) }

    fun refresh() = viewModelScope.launch {
        val api = backend ?: return@launch
        runCatching { Loaded(api.posts(PostStages.READY), api.reviewFolders(), api.labels(), api.channels()) }
            .onSuccess { l ->
                _state.update { s ->
                    s.copy(
                        posts = l.posts.sortedByDescending { it.readyAt ?: it.updatedAt },
                        folders = l.folders, labels = l.labels, channels = l.channels,
                        loadedOnce = true, error = null,
                        // A folder gone on another phone falls back to the top.
                        folderId = s.folderId?.takeIf { id -> l.folders.any { it.id == id } },
                    )
                }
            }
            .onFailure { e -> _state.update { it.copy(loadedOnce = true, error = (e as? ServerException)?.code ?: "client.unknown") } }
    }

    private data class Loaded(val posts: List<PostDto>, val folders: List<ReviewFolderDto>, val labels: List<LabelDto>, val channels: List<ChannelDto>)

    fun move(ids: Collection<String>, folderId: String?) = act { api -> ids.forEach { api.sortForReview(it, ReviewPatch(folderId = folderId ?: "")) } }

    /** Puts [label] on every post in [ids], or takes it off every one. */
    fun setLabel(ids: Collection<String>, label: String, on: Boolean) = act { api ->
        val name = label.trim().removePrefix("#").takeIf { it.isNotEmpty() } ?: return@act
        _state.value.posts.filter { it.id in ids }.forEach { post ->
            val has = post.labels.any { it.equals(name, ignoreCase = true) }
            if (has != on) {
                api.sortForReview(post.id, ReviewPatch(labels = if (on) post.labels + name else post.labels.filterNot { it.equals(name, ignoreCase = true) }))
            }
        }
    }

    fun createFolder(name: String, moveIds: Collection<String> = emptyList()) = act { api ->
        val folder = api.createReviewFolder(ReviewFolderInput(name.trim()))
        moveIds.forEach { api.sortForReview(it, ReviewPatch(folderId = folder.id)) }
    }

    fun renameFolder(folder: ReviewFolderDto, name: String) = act { it.updateReviewFolder(folder.id, ReviewFolderInput(name.trim())) }

    fun deleteFolder(folder: ReviewFolderDto) = act { it.deleteReviewFolder(folder.id) }

    /**
     * Plans each post into the next free slot of its channel, in the order
     * shown, so the first in the list goes out first. Stops at the first
     * refusal (no schedule, no free slot) and says why.
     */
    fun planIntoSlots(ids: Collection<String>, onPlanned: (Int) -> Unit) = viewModelScope.launch {
        val api = backend ?: return@launch
        var planned = 0
        for (post in _state.value.shown.filter { it.id in ids }) {
            val failed = runCatching { api.plan(post.id, PlanRequest(PlanModes.NEXT_SLOT)) }.exceptionOrNull()
            if (failed != null) {
                _messages.tryEmit((failed as? ServerException)?.code ?: "client.unknown")
                break
            }
            planned++
        }
        if (planned > 0) onPlanned(planned)
        refresh()
    }

    fun delete(ids: Collection<String>) = act { api -> ids.forEach { api.deletePost(it) } }

    fun thumbnailUrl(assetId: String): String? = backend?.thumbnailUrl(assetId)

    private fun act(block: suspend (PostBackend) -> Unit) = viewModelScope.launch {
        val api = backend ?: return@launch
        runCatching { block(api) }.onFailure { e -> _messages.tryEmit((e as? ServerException)?.code ?: "client.unknown") }
        refresh()
    }

    override fun onCleared() = stop()

    private companion object {
        const val SCREEN = "review"
        val WATCHED = setOf("post", "review_folder", "channel")
    }
}
