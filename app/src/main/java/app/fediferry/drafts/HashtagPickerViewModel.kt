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

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.fediferry.api.ActiveHashtagDto
import app.fediferry.backend.PostBackend
import app.fediferry.client.ServerException
import app.fediferry.data.model.Hashtags
import app.fediferry.di.ServiceLocator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Something asked of the instance or the model. A failure only ever leaves its own list empty. */
sealed interface Answer<out T> {
    data object Waiting : Answer<Nothing>
    data class Failed(val code: String, val args: Map<String, String> = emptyMap()) : Answer<Nothing>
    data class Got<T>(val value: T) : Answer<T>
}

data class HashtagPickerState(
    val open: Boolean = false,
    /** The post's hashtags as they are while the picker is open; the draft gets them when it closes. */
    val picked: List<String> = emptyList(),
    /** [picked] as of the last change of page: what the lists are worked out from, so ticking never moves them. */
    val basis: List<String> = emptyList(),
    val addSource: Boolean = false,
    val active: Answer<List<ActiveHashtagDto>> = Answer.Waiting,
    /** What the instance found, and for which text. */
    val found: Pair<String, Answer<List<ActiveHashtagDto>>>? = null,
    /** Null until the model is asked. */
    val fromPicture: Answer<List<String>>? = null,
)

/**
 * The hashtag picker's picks and what it asks others about. It keeps its own
 * copy of the picks: writing each one into the draft would recompose the
 * screen under the sheet, which settles the sheet closed (see
 * ContentWarningField).
 */
class HashtagPickerViewModel(app: Application) : AndroidViewModel(app) {

    private val backend: PostBackend? get() = ServiceLocator.backend(getApplication())
    private val _state = MutableStateFlow(HashtagPickerState())
    val state: StateFlow<HashtagPickerState> = _state.asStateFlow()

    private var channelId: String? = null
    /** The picture [HashtagPickerState.fromPicture] is about. */
    private var pictureId: String? = null
    private var asking: Job? = null
    private var looking: Job? = null

    /** [ask]: the user's own hashtags to look up on the instance, the most important first. */
    fun open(picked: List<String>, addSource: Boolean, channelId: String?, pictureId: String?, ask: List<String>) {
        if (this.pictureId != pictureId) {
            looking?.cancel()
            _state.update { it.copy(fromPicture = null) }
        }
        this.channelId = channelId
        this.pictureId = pictureId
        _state.update {
            it.copy(open = true, picked = picked, basis = picked, addSource = addSource, active = Answer.Waiting, found = null)
        }
        asking?.cancel()
        asking = viewModelScope.launch { _state.update { it.copy(active = active(channelId, ask)) } }
    }

    private suspend fun active(channelId: String?, tags: List<String>): Answer<List<ActiveHashtagDto>> {
        val api = backend
        if (api == null || channelId == null) return Answer.Failed("channel.no_account")
        val key = "${api.key}/$channelId"
        val now = System.currentTimeMillis()
        kept[key]?.takeIf { now - it.first in 0 until FRESH_MS }?.let { return Answer.Got(it.second) }
        return answer { api.activeHashtags(channelId, tags) }.also { if (it is Answer.Got) kept[key] = now to it.value }
    }

    fun close() {
        asking?.cancel()
        _state.update { it.copy(open = false) }
    }

    fun toggle(tag: String) = _state.update {
        it.copy(picked = if (Hashtags.contains(it.picked, tag)) it.picked.filterNot { p -> p.equals(tag, ignoreCase = true) } else it.picked + tag)
    }

    fun add(tag: String) = _state.update { it.copy(picked = Hashtags.union(it.picked, listOf(tag))) }

    /** Another page is showing: its list may now follow what was picked. */
    fun turned() = _state.update { it.copy(basis = it.picked) }

    /** Adds or takes away the source's hashtags, keeping any the channel's settings pick too. */
    fun setAddSource(on: Boolean, fromSource: List<String>, fromChannel: List<String>) = _state.update { s ->
        val next = if (on) {
            Hashtags.union(s.picked, fromSource)
        } else {
            s.picked.filterNot { Hashtags.contains(fromSource, it) && !Hashtags.contains(fromChannel, it) }
        }
        s.copy(addSource = on, picked = next)
    }

    /** Asks the instance for [query]; the caller waits for a pause in typing and cancels when it goes on. */
    suspend fun search(query: String) {
        val api = backend
        val channel = channelId
        if (api == null || channel == null) {
            _state.update { it.copy(found = query to Answer.Failed("channel.no_account")) }
            return
        }
        _state.update { it.copy(found = query to Answer.Waiting) }
        val answer = answer { api.searchHashtags(channel, query) }
        _state.update { it.copy(found = query to answer) }
    }

    /** Sends the picture to the alt-text model. Only ever called from the button that says so. */
    fun askAboutPicture(postId: String, position: Int, known: List<String>, modelId: String?) {
        if (_state.value.fromPicture == Answer.Waiting) return
        val api = backend ?: return
        _state.update { it.copy(fromPicture = Answer.Waiting) }
        looking = viewModelScope.launch {
            val answer = answer { api.suggestHashtags(postId, position, known, modelId) }
            _state.update { it.copy(fromPicture = answer) }
        }
    }

    private suspend fun <T> answer(ask: suspend () -> T): Answer<T> = try {
        Answer.Got(ask())
    } catch (e: CancellationException) {
        throw e
    } catch (e: ServerException) {
        // An address the server does not know: it is older than this app.
        if (e.status == 404) Answer.Failed("hashtags.old_server") else Answer.Failed(e.code, e.args)
    } catch (e: Exception) {
        Answer.Failed("hashtags.unreachable")
    }

    private companion object {
        /** What is active changes slowly, and asking takes some twenty requests. Gone with the app. */
        val kept = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<ActiveHashtagDto>>>()
        const val FRESH_MS = 6 * 60 * 60 * 1000L
    }
}
