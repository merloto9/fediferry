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
import app.fediferry.data.model.Hashtags
import app.fediferry.data.model.Source
import app.fediferry.di.ServiceLocator
import app.fediferry.feed.FeedException
import app.fediferry.feed.FeedImage
import app.fediferry.feed.FeedQuery
import app.fediferry.feed.FeedReader
import app.fediferry.feed.FeedSort
import app.fediferry.feed.hashtags
import app.fediferry.find.Choice
import app.fediferry.insights.Period
import app.fediferry.upload.UploadWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

data class SourcesState(
    /** What is followed; null until it has been read. */
    val sources: List<Source>? = null,
    /** Followed, but left out here, by id. */
    val hidden: Set<String> = emptySet(),
    /** The feeds shown, by id; empty for all of them. */
    val picked: Set<String> = emptySet(),
    val text: String = "",
    val hashtag: String? = null,
    /** Null for posts from any time. */
    val period: Period? = null,
    /** The order asked for, or null for the one that suits what is shown. */
    val pickedSort: FeedSort? = null,
    /** The orders on offer for what is shown; empty when there is no choice. */
    val sorts: List<FeedSort> = emptyList(),
    /** The hashtags of the posts read, before one was picked. */
    val hashtags: List<Choice> = emptyList(),
    val asGrid: Boolean = false,
    val posts: List<FeedReader.Entry> = emptyList(),
    /** Reading from the start; [posts] are still the old ones then. */
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    /** Whether there is nothing after [posts]. */
    val done: Boolean = false,
    /** Nothing more that fits was found in a while; reading on is up to the user. */
    val paused: Boolean = false,
    /** How far back has been read, when that is known. */
    val readBackTo: Long? = null,
    /** Why a source could not be read, by its id. */
    val failed: Map<String, Int> = emptyMap(),
    val picking: Boolean = false,
    val message: String? = null,
) {
    /** The feeds that can be shown here. */
    val feeds: List<Source> get() = sources.orEmpty().filter { !it.opensInBrowser && it.id !in hidden }

    /** What is read on its own pages. */
    val pages: List<Source> get() = sources.orEmpty().filter { it.opensInBrowser }

    /** Popular posts are mostly recent ones, so a time is read by time. */
    val sort: FeedSort get() = pickedSort ?: if (period != null) FeedSort.NEW else FeedSort.HOT

    val isNarrowed: Boolean get() = picked.isNotEmpty() || query().isActive

    fun query(today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): FeedQuery {
        val days = period?.range(today)
        fun start(day: LocalDate) = day.atStartOfDay(zone).toInstant().toEpochMilli()
        return FeedQuery(text, hashtag, days?.let { start(it.start) }, days?.let { start(it.endInclusive.plusDays(1)) })
    }
}

/**
 * The Sources space: everything followed as one feed, or the part of it that
 * is looked for.
 *
 * Only the subscriptions are stored. Posts are read live and kept as long as
 * the screen is; the picture actually chosen becomes a draft.
 */
class SourcesViewModel(app: Application) : AndroidViewModel(app) {

    private val settings = ServiceLocator.settings(app)
    private val feeds = ServiceLocator.feeds()

    private val _state = MutableStateFlow(SourcesState())
    val state: StateFlow<SourcesState> = _state.asStateFlow()

    private var reader: FeedReader? = null
    private var reading: Job? = null

    init {
        viewModelScope.launch {
            combine(ServiceLocator.database(app).sources().observeAll(), settings.settings) { sources, s -> Triple(sources, s.hiddenSources, s.sourcesAsGrid) }
                .distinctUntilChanged()
                .collect { (sources, hidden, asGrid) ->
                    val first = _state.value.sources == null
                    val before = _state.value.feeds.map { it.id }.toSet()
                    _state.update { s ->
                        val next = s.copy(sources = sources, hidden = hidden, asGrid = asGrid)
                        next.copy(picked = s.picked.filter { id -> next.feeds.any { it.id == id } }.toSet())
                    }
                    // A sync writes the same ones again; the feed stays as it is then.
                    if (first || before != _state.value.feeds.map { it.id }.toSet()) reload()
                }
        }
    }

    private fun text(@StringRes id: Int, vararg args: Any?): String = getApplication<Application>().getString(id, *args)

    // --- narrowing down -----------------------------------------------------

    fun search(text: String) = narrow(wait = TYPING_MS) { it.copy(text = text) }

    fun show(ids: Set<String>) = narrow { s -> s.copy(picked = ids.takeIf { it.size < s.feeds.size }.orEmpty()) }

    fun during(period: Period?) = narrow { it.copy(period = period) }

    fun tagged(hashtag: String?) = narrow { it.copy(hashtag = hashtag) }

    fun sort(sort: FeedSort) = narrow { it.copy(pickedSort = sort) }

    fun clear() = narrow { it.copy(text = "", picked = emptySet(), period = null, hashtag = null) }

    /** What is there already is narrowed at once; the feeds are then asked again. */
    private fun narrow(wait: Long = 0, change: (SourcesState) -> SourcesState) {
        val before = _state.value
        val next = change(before)
        if (next == before) return
        val query = next.query()
        _state.value = next.copy(
            posts = if (next.sort != before.sort) emptyList()
            else next.posts.filter { (next.picked.isEmpty() || it.followedId in next.picked) && query.fits(it.post) },
        )
        reload(wait)
    }

    fun showAsGrid(grid: Boolean) = viewModelScope.launch { settings.setSourcesAsGrid(grid) }

    // --- reading ------------------------------------------------------------

    fun reload() = reload(wait = 0)

    private fun reload(wait: Long) {
        reading?.cancel()
        val s = _state.value
        val shown = s.feeds.filter { s.picked.isEmpty() || it.id in s.picked }
            .mapNotNull { source -> feeds.firstOrNull { it.source == source.kind.source }?.let { source to it } }
        val fresh = FeedReader(shown.map { (source, feed) -> FeedReader.Followed(source.id, source.handle, feed) }, s.sort, s.query())
        reader = fresh
        _state.update {
            it.copy(
                sorts = shown.flatMap { (_, feed) -> feed.sorts }.distinct(),
                posts = it.posts.takeIf { shown.isNotEmpty() }.orEmpty(),
                loading = shown.isNotEmpty(), loadingMore = false, done = false, paused = false, readBackTo = null, failed = emptyMap(),
            )
        }
        if (shown.isEmpty()) return
        reading = viewModelScope.launch {
            delay(wait)
            val batch = fresh.next()
            ensureActive()
            _state.update { it.copy(posts = emptyList()).with(batch).copy(loading = false) }
        }
    }

    /** Reads on, when the end of what is there comes near or the user asks to. */
    fun more() {
        val s = _state.value
        val from = reader ?: return
        if (s.loading || s.loadingMore || s.done) return
        _state.update { it.copy(loadingMore = true, paused = false) }
        reading = viewModelScope.launch {
            val batch = from.next()
            ensureActive()
            _state.update { it.with(batch).copy(loadingMore = false) }
        }
    }

    private fun SourcesState.with(batch: FeedReader.Batch): SourcesState {
        val all = posts + batch.entries
        return copy(
            posts = all, done = batch.done, paused = batch.paused, readBackTo = batch.readBackTo,
            failed = failed + batch.failed.mapValues { (_, e) -> feedProblem(e) },
            // With one picked, the others would disappear from the choice.
            hashtags = if (hashtag != null) hashtags else hashtagsOf(all),
        )
    }

    private fun hashtagsOf(posts: List<FeedReader.Entry>): List<Choice> =
        posts.flatMap { it.post.hashtags() }.groupBy(Hashtags::key).values
            .map { same -> Choice(same.first(), same.first(), same.size) }
            .sortedWith(compareByDescending<Choice> { it.count }.thenBy { it.value.lowercase() })
            .take(MOST_HASHTAGS)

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

    private companion object {
        /** How long typing has to rest before the feeds are asked. */
        const val TYPING_MS = 600L
        const val MOST_HASHTAGS = 40
    }
}

/** Why a feed could not be read, to go after its name. */
@StringRes
internal fun feedProblem(e: Throwable): Int = when ((e as? FeedException)?.reason) {
    FeedException.Reason.NOT_FOUND -> R.string.sources_error_not_found
    FeedException.Reason.NOT_SUPPORTED -> R.string.sources_error_not_supported
    FeedException.Reason.NO_POSTS -> R.string.sources_error_no_posts
    FeedException.Reason.REFUSED -> R.string.sources_error_refused
    FeedException.Reason.UNREADABLE -> R.string.sources_error_unreadable
    null -> R.string.sources_error_network
}
