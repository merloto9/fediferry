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
package app.fediferry.ui.sources

import android.app.Application
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.fediferry.R
import app.fediferry.data.model.Source
import app.fediferry.data.model.SourceKind
import app.fediferry.di.ServiceLocator
import app.fediferry.feed.FeedException
import app.fediferry.feed.FeedImage
import app.fediferry.feed.FeedReader
import app.fediferry.feed.FeedSort
import app.fediferry.feed.SourceFeed
import app.fediferry.module.Modules
import app.fediferry.upload.UploadWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

data class SourcesState(
    /** What is followed; null until it has been read. */
    val sources: List<Source>? = null,
    /** The one source shown, by its id, or null for all of them together. */
    val selected: String? = null,
    val sort: FeedSort = FeedSort.HOT,
    /** The orders on offer for what is shown; empty when there is no choice. */
    val sorts: List<FeedSort> = emptyList(),
    val asGrid: Boolean = false,
    val posts: List<FeedReader.Entry> = emptyList(),
    /** Reading from the start; [posts] are still the old ones then. */
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    /** Whether there is nothing after [posts]. */
    val done: Boolean = false,
    /** Why a source could not be read, by its id. */
    val failed: Map<String, Int> = emptyMap(),
    /** The address being checked before it is added. */
    val checking: String? = null,
    val picking: Boolean = false,
    val message: String? = null,
)

/**
 * The Sources space: everything followed as one feed, or one source of it.
 *
 * Only the subscriptions are stored. Posts are read live and kept as long as
 * the screen is; the picture actually chosen becomes a draft.
 */
class SourcesViewModel(app: Application) : AndroidViewModel(app) {

    private val dao = ServiceLocator.database(app).sources()
    private val settings = ServiceLocator.settings(app)
    private val feeds = ServiceLocator.feeds()

    private val _state = MutableStateFlow(SourcesState())
    val state: StateFlow<SourcesState> = _state.asStateFlow()

    private var reader: FeedReader? = null
    private var reading: Job? = null

    init {
        viewModelScope.launch { settings.settings.collect { s -> _state.update { it.copy(asGrid = s.sourcesAsGrid) } } }
        viewModelScope.launch {
            dao.observeAll().collect { sources ->
                val before = _state.value.sources?.map { it.id }?.toSet()
                _state.update { s -> s.copy(sources = sources, selected = s.selected?.takeIf { id -> sources.any { it.id == id } }) }
                // A sync writes the same ones again; the feed stays as it is then.
                if (before != sources.map { it.id }.toSet()) reload()
            }
        }
    }

    /** Null for a source that is read on its own pages. */
    private fun feedOf(source: Source): SourceFeed? = feeds.firstOrNull { it.source == source.kind.source }

    private fun text(@StringRes id: Int, vararg args: Any?): String = getApplication<Application>().getString(id, *args)

    // --- reading ------------------------------------------------------------

    fun select(sourceId: String?) {
        if (_state.value.selected == sourceId) return
        _state.update { it.copy(selected = sourceId, posts = emptyList()) }
        reload()
    }

    fun sort(sort: FeedSort) {
        if (_state.value.sort == sort) return
        _state.update { it.copy(sort = sort, posts = emptyList()) }
        reload()
    }

    fun showAsGrid(grid: Boolean) = viewModelScope.launch { settings.setSourcesAsGrid(grid) }

    fun reload() {
        reading?.cancel()
        val s = _state.value
        val shown = s.sources.orEmpty().filter { s.selected == null || it.id == s.selected }
            .mapNotNull { source -> feedOf(source)?.let { source to it } }
        val fresh = FeedReader(shown.map { (source, feed) -> FeedReader.Followed(source.id, source.handle, feed) }, s.sort)
        reader = fresh
        _state.update {
            it.copy(
                sorts = shown.flatMap { (_, feed) -> feed.sorts }.distinct(),
                posts = it.posts.takeIf { shown.isNotEmpty() }.orEmpty(),
                loading = shown.isNotEmpty(), loadingMore = false, done = false, failed = emptyMap(),
            )
        }
        if (shown.isEmpty()) return
        reading = viewModelScope.launch {
            val batch = fresh.next()
            ensureActive()
            _state.update { it.copy(posts = batch.entries, loading = false, done = batch.done, failed = batch.failed.mapValues { (_, e) -> reasonOf(e) }) }
        }
    }

    /** Reads on, when the end of what is there comes near. */
    fun more() {
        val s = _state.value
        val from = reader ?: return
        if (s.loading || s.loadingMore || s.done || s.posts.isEmpty()) return
        _state.update { it.copy(loadingMore = true) }
        reading = viewModelScope.launch {
            val batch = from.next()
            ensureActive()
            _state.update {
                it.copy(
                    posts = it.posts + batch.entries, loadingMore = false, done = batch.done,
                    failed = it.failed + batch.failed.mapValues { (_, e) -> reasonOf(e) },
                )
            }
        }
    }

    @StringRes
    private fun reasonOf(e: Throwable): Int = when ((e as? FeedException)?.reason) {
        FeedException.Reason.NOT_FOUND -> R.string.sources_error_not_found
        FeedException.Reason.NOT_SUPPORTED -> R.string.sources_error_not_supported
        FeedException.Reason.NO_POSTS -> R.string.sources_error_no_posts
        FeedException.Reason.REFUSED -> R.string.sources_error_refused
        FeedException.Reason.UNREADABLE -> R.string.sources_error_unreadable
        null -> R.string.sources_error_network
    }

    // --- what is followed ---------------------------------------------------

    /**
     * Adds a feed, after checking it can be read: saving first and failing
     * later would leave one that never loads. Its name comes with the check.
     */
    fun add(input: String) = viewModelScope.launch {
        val page = Modules.pages().firstNotNullOfOrNull { p -> p.handleOf(input)?.let { p.source to it } }
        val (platform, handle) = page ?: feeds.firstNotNullOfOrNull { f -> f.handleOf(input)?.let { f.source to it } }
            ?: return@launch say(text(R.string.sources_not_recognised))
        val source = Source(id = UUID.randomUUID().toString(), kind = SourceKind.of(platform), handle = handle, displayName = handle)
        if (dao.byHandle(source.kind.name, handle) != null) return@launch say(text(R.string.sources_already_here, source.address))

        // Nothing to check where only the browser may look.
        val feed = feedOf(source) ?: return@launch dao.upsert(source.copy(displayName = source.address, sortOrder = dao.count()))

        _state.update { it.copy(checking = source.address, message = null) }
        val name = feed.find(handle)
        _state.update { it.copy(checking = null) }
        name.fold(
            onSuccess = {
                startRecipes(source.kind)
                dao.upsert(source.copy(displayName = it, sortOrder = dao.count()))
            },
            onFailure = { e -> say(text(R.string.sources_failed_line, source.address, text(reasonOf(e)))) },
        )
    }

    /**
     * A platform newer than the placeholders has no recipes on an install from
     * before it; they start when its first feed is added. YouTube and
     * Reddit were there first, so a missing one was taken out on purpose.
     */
    private suspend fun startRecipes(kind: SourceKind) {
        if (kind != SourceKind.LEMMY || dao.all().any { it.kind == kind }) return
        val keys = ServiceLocator.database(getApplication()).placeholderKeys()
        val recipes = Modules.of(kind.source).defaultRecipes
        keys.all().forEach { key ->
            val recipe = recipes[key.name] ?: return@forEach
            if (kind.source.name !in key.mappings) keys.upsert(key.copy(mappings = key.mappings + (kind.source.name to recipe)))
        }
    }

    fun remove(id: String) = viewModelScope.launch { dao.delete(id) }

    // --- picking ------------------------------------------------------------

    /**
     * Makes a draft of the chosen picture in the project the phone works on,
     * with the post's link and everything it says for the placeholders;
     * [onReady] gets the draft's id.
     */
    fun pick(entry: FeedReader.Entry, image: FeedImage, onReady: (String) -> Unit) {
        val source = _state.value.sources.orEmpty().firstOrNull { it.id == entry.followedId } ?: return
        if (_state.value.picking) return
        _state.update { it.copy(picking = true) }
        viewModelScope.launch {
            val made = runCatching {
                if (ServiceLocator.serverConnections(getApplication()).current() != null) toServer(source, entry, image) else toPhone(source, entry, image)
            }
            _state.update { it.copy(picking = false) }
            made.fold(onSuccess = onReady, onFailure = { e ->
                if (e is CancellationException) throw e
                say(text(R.string.sources_pick_failed, e.message ?: text(R.string.sources_error_network)))
            })
        }
    }

    private suspend fun toPhone(source: Source, entry: FeedReader.Entry, image: FeedImage): String {
        val app = getApplication<Application>()
        val item = ServiceLocator.items(app).ingestFromSource(source.kind.source, image, entry.post.permalink, entry.post.fields).getOrThrow()
        return ServiceLocator.phone(app).adopt(item).postId
    }

    /** A server's project: the picture goes up like a share, with what its post says. */
    private suspend fun toServer(source: Source, entry: FeedReader.Entry, image: FeedImage): String = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        val connections = ServiceLocator.serverConnections(app)
        val connection = connections.current() ?: error("no server")
        val bytes = ServiceLocator.mediaFetcher().fetch(image.url).getOrThrow()
        val pending = ServiceLocator.pendingShares(app)
        val id = UUID.randomUUID().toString()
        val file = File.createTempFile("source", null, app.cacheDir)
        try {
            file.writeBytes(bytes)
            pending.addFile(id, entry.post.permalink, file, image.type, System.currentTimeMillis(), source.kind.source.name, entry.post.fields)
        } finally {
            file.delete()
        }
        val share = pending.all.value.first { it.id == id }
        try {
            UploadWorker.send(app, connections.client(connection), share) ?: error("no draft")
        } catch (e: Exception) {
            // The user is told it failed, so it must not turn up by itself later.
            pending.remove(share)
            throw e
        }
    }

    private fun say(message: String) = _state.update { it.copy(message = message) }

    fun noBrowser() = say(text(R.string.sources_no_browser))

    fun clearMessage() = _state.update { it.copy(message = null) }
}
