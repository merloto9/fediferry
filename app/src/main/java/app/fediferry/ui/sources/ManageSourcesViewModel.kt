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
import app.fediferry.data.model.ContentSource
import app.fediferry.data.model.PlaceholderKey
import app.fediferry.data.model.Source
import app.fediferry.data.model.SourceKind
import app.fediferry.di.ServiceLocator
import app.fediferry.feed.FeedSort
import app.fediferry.feed.SourceFeed
import app.fediferry.module.Modules
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/** What a look at a feed found: its newest post, or the [problem] in the way. */
data class FeedStatus(val newestAt: Long? = null, @StringRes val problem: Int? = null)

data class ManageSourcesState(
    /** What is followed; null until it has been read. */
    val sources: List<Source>? = null,
    /** Followed, but left out of Sources, by id. */
    val hidden: Set<String> = emptySet(),
    /** By a feed's id; missing while it is being looked at. */
    val status: Map<String, FeedStatus> = emptyMap(),
    val placeholderKeys: List<PlaceholderKey> = emptyList(),
    /** The address being checked before it is added. */
    val checking: String? = null,
    val message: String? = null,
)

/** Everything there is to set about sources: what is followed, and what each platform's posts bring into a draft. */
class ManageSourcesViewModel(app: Application) : AndroidViewModel(app) {

    private val dao = ServiceLocator.database(app).sources()
    private val keys = ServiceLocator.database(app).placeholderKeys()
    private val settings = ServiceLocator.settings(app)
    private val feeds = ServiceLocator.feeds()

    private val _state = MutableStateFlow(ManageSourcesState())
    val state: StateFlow<ManageSourcesState> = _state.asStateFlow()

    private val lookedAt = mutableSetOf<String>()

    init {
        viewModelScope.launch { settings.settings.collect { s -> _state.update { it.copy(hidden = s.hiddenSources) } } }
        viewModelScope.launch { keys.observeAll().collect { list -> _state.update { it.copy(placeholderKeys = list) } } }
        viewModelScope.launch {
            dao.observeAll().collect { sources ->
                _state.update { it.copy(sources = sources) }
                sources.filter { lookedAt.add(it.id) }.forEach(::lookAt)
            }
        }
    }

    /** Null for a source that is read on its own pages. */
    private fun feedOf(source: Source): SourceFeed? = feeds.firstOrNull { it.source == source.kind.source }

    private fun lookAt(source: Source) {
        val feed = feedOf(source) ?: return
        viewModelScope.launch {
            val status = feed.page(source.handle, FeedSort.NEW).fold(
                onSuccess = { page -> FeedStatus(newestAt = page.posts.mapNotNull { it.publishedAt }.maxOrNull()) },
                onFailure = { FeedStatus(problem = feedProblem(it)) },
            )
            _state.update { it.copy(status = it.status + (source.id to status)) }
        }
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
            onFailure = { e -> say(text(R.string.sources_failed_line, source.address, text(feedProblem(e)))) },
        )
    }

    /**
     * A platform newer than the placeholders has no recipes on an install from
     * before it; they start when its first feed is added. YouTube and
     * Reddit were there first, so a missing one was taken out on purpose.
     */
    private suspend fun startRecipes(kind: SourceKind) {
        if (kind != SourceKind.LEMMY || dao.all().any { it.kind == kind }) return
        val recipes = Modules.of(kind.source).defaultRecipes
        keys.all().forEach { key ->
            val recipe = recipes[key.name] ?: return@forEach
            if (kind.source.name !in key.mappings) keys.upsert(key.copy(mappings = key.mappings + (kind.source.name to recipe)))
        }
    }

    fun setShown(id: String, shown: Boolean) = viewModelScope.launch { settings.setSourceHidden(id, hidden = !shown) }

    fun remove(id: String) = viewModelScope.launch {
        dao.delete(id)
        settings.setSourceHidden(id, hidden = false)
    }

    // --- what comes into a draft --------------------------------------------

    /** Saves one platform's recipes, for every placeholder at once. */
    fun saveRecipes(source: ContentSource, recipes: Map<String, String>) = viewModelScope.launch {
        _state.value.placeholderKeys.forEach { key ->
            val recipe = recipes[key.id]?.trim() ?: return@forEach
            if (recipe == key.recipeFor(source)) return@forEach
            val mappings = if (recipe.isEmpty()) key.mappings - source.name else key.mappings + (source.name to recipe)
            keys.upsert(key.copy(mappings = mappings))
        }
        say(text(R.string.settings_saved, source.label))
    }

    private fun text(@StringRes id: Int, vararg args: Any?): String = getApplication<Application>().getString(id, *args)

    private fun say(message: String) = _state.update { it.copy(message = message) }

    fun noBrowser() = say(text(R.string.sources_no_browser))

    fun clearMessage() = _state.update { it.copy(message = null) }
}
