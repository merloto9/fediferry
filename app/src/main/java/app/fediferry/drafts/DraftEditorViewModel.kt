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
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.fediferry.R
import app.fediferry.api.ChannelDto
import app.fediferry.api.CleanupArea
import app.fediferry.api.CropRect
import app.fediferry.api.DeriveRequest
import app.fediferry.api.PostDto
import app.fediferry.api.PostMediaPatch
import app.fediferry.api.PostPatch
import app.fediferry.api.PostStages
import app.fediferry.api.Violation
import app.fediferry.channel.PostValidator
import app.fediferry.backend.PostBackend
import app.fediferry.backend.ScreenCache
import app.fediferry.client.ServerException
import app.fediferry.data.model.AiKind
import app.fediferry.data.model.AiModel
import app.fediferry.data.model.CleanupProfile
import app.fediferry.data.model.ProfileRule
import app.fediferry.media.cleanup.TreatmentKind
import java.util.UUID
import app.fediferry.data.model.ContentSource
import app.fediferry.data.model.Hashtags
import app.fediferry.api.PostStatsDto
import app.fediferry.data.model.PlaceholderKey
import app.fediferry.template.TemplateSpec
import app.fediferry.di.ServiceLocator
import app.fediferry.template.TemplateEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Whether this phone may edit the draft right now. */
sealed interface EditLock {
    data object Asking : EditLock
    data object Held : EditLock
    /** Another phone is editing; [until] is when its lock runs out if it goes quiet. */
    data class Elsewhere(val device: String, val until: Long) : EditLock
    /** The post moved on from draft and can no longer be edited. */
    data class Frozen(val stage: String) : EditLock
    /** The server could not be reached to ask. */
    data object Offline : EditLock
}

data class DraftEditorState(
    /** The draft as shown: the server's copy with this phone's unsaved edits on top. */
    val post: PostDto? = null,
    val loaded: Boolean = false,
    /** The settings and channels [issues] are judged by are there; before, it would complain about what is merely not read yet. */
    val settingsRead: Boolean = false,
    val channelsRead: Boolean = false,
    val lock: EditLock = EditLock.Asking,
    /** Edits not on the server yet. */
    val unsaved: Boolean = false,
    val channels: List<ChannelDto> = emptyList(),
    val placeholderKeys: List<PlaceholderKey> = emptyList(),
    val hashtagList: List<String> = emptyList(),
    val hashtagUses: Map<String, Int> = emptyMap(),
    val rememberSentHashtags: Boolean = false,
    /** Each channel's own posts, which hashtags are suggested from; a channel not read is missing. */
    val hashtagPosts: Map<String, List<PostStatsDto>> = emptyMap(),
    /** [hashtagPosts] are still on their way. */
    val hashtagPostsLoading: Boolean = true,
    val profiles: List<CleanupProfile> = emptyList(),
    /** Alt-text models, and the one picked for this post; null is the default from Settings. */
    val altModels: List<AiModel> = emptyList(),
    val altModelId: String? = null,
    /** Image models for Clean up's "Erase with AI". */
    val imageModels: List<AiModel> = emptyList(),
    /** The instruction Clean up starts from: the one in Settings. */
    val imageInstruction: String = "",
    /** Pictures, by position, waiting for a description from the server's model. */
    val altBusy: Set<Int> = emptySet(),
    /** A picture is being cropped or cleaned on the server. */
    val mediaBusy: Boolean = false,
    /** Asking the server to freeze the draft. */
    val readying: Boolean = false,
    /** Why the server refused "ready", when it disagreed with the phone's own check. */
    val refusals: List<Violation> = emptyList(),
    /** An error code with its details, for the screen to word. */
    val message: Pair<String, Map<String, String>>? = null,
) {
    val editable: Boolean get() = lock == EditLock.Held
    val altModel: AiModel? get() = AiModel.pick(altModels, altModelId)
    val channel: ChannelDto? get() = channels.firstOrNull { it.id == post?.channelId }
    /** The list in Settings, and what the channels start their posts with, which need not be on it. */
    val ownHashtags: List<String> get() = Hashtags.union(hashtagList, channels.flatMap { it.post.hashtagList })
    /** How posts on the draft's channel start: its text, hashtags and the rest. */
    val template: TemplateSpec? get() = channel?.post

    /** What the channel would refuse, and what the person should know, as of the text on screen. */
    val issues: List<Violation> by lazy {
        if (!settingsRead || !channelsRead) emptyList()
        else post?.let { PostValidator.check(it, channel, placeholderKeys.map { k -> k.name }) }.orEmpty()
    }
}

/**
 * Edits one draft on the server. The phone takes the draft's edit lock when it
 * opens it and renews it every minute, so two people never write over each
 * other; edits are saved a moment after typing stops, naming the version they
 * were made on. Losing the lock — another phone took over — stops editing and
 * says who has it.
 *
 * It opens with what the list of drafts already has, to look at while the
 * draft itself, its lock and the rest are read; editing starts once both the
 * newest text and the lock are there. Leaving hands what is not saved yet to
 * [UnsavedEdits], so nobody waits for the server on the way out.
 */
class DraftEditorViewModel(app: Application) : AndroidViewModel(app) {

    private val backend: PostBackend? get() = ServiceLocator.backend(getApplication())
    private val db = ServiceLocator.database(app)
    private val unsavedEdits = ServiceLocator.unsavedEdits(app)

    private val _state = MutableStateFlow(DraftEditorState())
    val state: StateFlow<DraftEditorState> = _state.asStateFlow()

    /** The server's last word on the draft; edits are what differs from it. */
    private var base: PostDto? = null
    private var postId: String? = null
    private val saving = Mutex()
    private var saveJob: Job? = null
    /** Opening the draft, then keeping its lock. */
    private var session: Job? = null
    private var closed = false

    fun load(id: String) {
        if (postId == id) return
        postId = id
        val api = backend ?: return
        val listed = ScreenCache.get<DraftsState>(api, DraftsViewModel.SCREEN)
        val kept = unsavedEdits.of(api.key, id)
        _state.update {
            it.copy(
                unsaved = kept != null,
                post = kept?.edited ?: listed?.drafts?.firstOrNull { d -> d.id == id },
                channels = listed?.channels.orEmpty(),
                channelsRead = listed != null,
            )
        }
        viewModelScope.launch { readSettings() }
        session = viewModelScope.launch {
            open(api, id)
            keepAlive()
        }
        viewModelScope.launch {
            runCatching { api.channels() }.onSuccess { channels -> _state.update { it.copy(channels = channels, channelsRead = true) } }
            // Never waited for: reading a channel's posts may take a while.
            val connected = _state.value.channels.filter { it.account != null }.map { it.id }.toSet()
            HashtagHistory(getApplication()).load(api, connected) { posts -> _state.update { it.copy(hashtagPosts = posts) } }
            _state.update { it.copy(hashtagPostsLoading = false) }
        }
    }

    private suspend fun readSettings() {
        val settings = ServiceLocator.settings(getApplication()).current()
        val models = ServiceLocator.aiModels(getApplication())
        val keys = db.placeholderKeys().all()
        val hashtags = db.hashtags().all().map { h -> h.tag }
        val uses = db.hashtagUsage().all().associate { u -> u.key to u.uses }
        val profiles = db.cleanup().profiles()
        val altModels = models.ofKind(AiKind.ALT_TEXT)
        val imageModels = models.ofKind(AiKind.IMAGE_EDIT)
        _state.update {
            it.copy(
                placeholderKeys = keys,
                hashtagList = hashtags,
                hashtagUses = uses,
                rememberSentHashtags = settings.rememberSentHashtags,
                profiles = profiles,
                altModels = altModels,
                imageModels = imageModels,
                imageInstruction = settings.imageInstruction,
                settingsRead = true,
            )
        }
    }

    /** Reads the draft and asks for its lock at the same time. */
    private suspend fun open(api: PostBackend, id: String) {
        // Left a moment ago and still being saved: that comes first.
        unsavedEdits.settle(id)
        coroutineScope {
            val lock = async { runCatching { api.lockPost(id) } }
            reload()
            val answer = lock.await()
            val post = base ?: return@coroutineScope
            answer.onSuccess {
                // Read while another phone still held it: that phone may have saved since.
                if (post.lock != null && post.lock?.deviceId != api.deviceId) reload()
                hold()
            }.onFailure { handle(it) }
        }
    }

    /** The lock and the newest text are here: editing can start, with what was left unsaved last time. */
    private fun hold() {
        val fresh = base ?: return
        val kept = backend?.let { unsavedEdits.of(it.key, fresh.id) }
        if (kept != null) {
            if (kept.base.version == fresh.version) {
                _state.update { it.copy(post = kept.edited.copy(lock = fresh.lock), lock = EditLock.Held) }
                edit { it }
                return
            }
            unsavedEdits.forget(fresh.id)
            if (diff(fresh, kept.edited) != null) _state.update { it.copy(message = UnsavedEdits.LOST to emptyMap()) }
        }
        _state.update { it.copy(lock = EditLock.Held) }
    }

    /** Reads the draft again; edits not yet saved are dropped. */
    private suspend fun reload() {
        val api = backend ?: return
        val id = postId ?: return
        runCatching { api.post(id) }
            .onSuccess { post -> base = post; _state.update { it.copy(post = post, loaded = true, unsaved = false) } }
            .onFailure { e ->
                val code = (e as? ServerException)?.code
                _state.update { it.copy(loaded = true, post = if (code == "not_found" || (e as? ServerException)?.status == 404) null else it.post) }
                // Never read, for whatever reason: there is nothing to edit yet, and it is tried again.
                if (_state.value.post != null && (base == null || (e as? ServerException)?.unreachable == true)) _state.update { it.copy(lock = EditLock.Offline) }
            }
    }

    /** Asks for the edit lock; [force] takes it from another phone. */
    fun takeOver() = viewModelScope.launch { acquire(force = true) }

    fun retry() = viewModelScope.launch {
        reload()
        acquire(force = false)
    }

    private suspend fun acquire(force: Boolean) {
        val api = backend ?: return
        val id = postId ?: return
        val post = _state.value.post ?: return
        if (post.stage != PostStages.DRAFT) {
            _state.update { it.copy(lock = EditLock.Frozen(post.stage)) }
            return
        }
        runCatching { api.lockPost(id, force) }
            .onSuccess {
                // What the other phone saved last is what we edit.
                reload()
                hold()
            }
            .onFailure { handle(it) }
    }

    /** Renews the lock while editing; while someone else edits, keeps the view current. */
    private suspend fun keepAlive() {
        while (viewModelScope.isActive) {
            when (_state.value.lock) {
                EditLock.Held -> {
                    delay(RENEW_MS)
                    if (_state.value.lock != EditLock.Held) continue
                    flush()
                    val api = backend ?: continue
                    runCatching { api.lockPost(postId ?: return) }.onFailure { handle(it) }
                }
                is EditLock.Elsewhere, EditLock.Offline -> {
                    delay(WATCH_MS)
                    reload()
                    // The other phone let go, or its lock ran out: carry on here.
                    val lock = _state.value.post?.lock
                    if (lock == null || lock.expiresAt < System.currentTimeMillis()) acquire(force = false)
                }
                else -> delay(WATCH_MS)
            }
        }
    }

    private suspend fun handle(e: Throwable) {
        val error = e as? ServerException
        when (error?.code) {
            "post.locked" -> _state.update {
                it.copy(lock = EditLock.Elsewhere(error.args["device"].orEmpty(), error.args["until"]?.toLongOrNull() ?: 0L))
            }
            "post.lock_required" -> _state.update { it.copy(lock = EditLock.Elsewhere("", 0L)) }
            "post.not_draft" -> _state.update { it.copy(lock = EditLock.Frozen(error.args["stage"].orEmpty())) }
            "post.version_conflict" -> {
                postId?.let(unsavedEdits::forget)
                reload()
                _state.update { it.copy(message = error.code to error.args) }
            }
            else -> {
                // Whatever kept it from opening: say so, and try again.
                if (_state.value.lock == EditLock.Asking || (error?.unreachable == true && _state.value.lock != EditLock.Held)) _state.update { it.copy(lock = EditLock.Offline) }
                _state.update { it.copy(message = (error?.code ?: "client.unknown") to error?.args.orEmpty()) }
            }
        }
    }

    // --- editing -----------------------------------------------------------------

    private fun edit(block: (PostDto) -> PostDto) {
        if (closed || !_state.value.editable) return
        _state.update { s -> s.copy(post = s.post?.let(block), unsaved = true, refusals = emptyList()) }
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_DELAY_MS)
            save()
        }
    }

    fun setBody(text: String) = edit { it.copy(body = text) }
    fun setContentWarning(text: String) = edit { it.copy(contentWarning = text.ifBlank { null }) }
    fun setVisibility(name: String) = edit { it.copy(visibility = name) }
    fun setChannel(id: String) = edit { it.copy(channelId = id) }

    fun setAltText(position: Int, text: String) = edit { post ->
        post.copy(media = post.media.map { if (it.position == position) it.copy(altText = text, altFailed = false) else it })
    }

    fun toggleHashtag(tag: String) = edit { post ->
        val next = if (Hashtags.contains(post.hashtags, tag)) post.hashtags.filterNot { it.equals(tag, ignoreCase = true) } else post.hashtags + tag
        post.copy(hashtags = next)
    }

    /** What the hashtag picker was closed with. */
    fun setHashtags(tags: List<String>, addSource: Boolean) {
        val post = _state.value.post ?: return
        if (tags != post.hashtags || addSource != post.addSourceHashtags) edit { it.copy(hashtags = tags, addSourceHashtags = addSource) }
    }

    /** The hashtags this draft's source offers, whether or not they are ticked. */
    fun sourceHashtags(): List<String> {
        val s = _state.value
        val post = s.post ?: return emptyList()
        val template = s.template ?: return emptyList()
        return TemplateEngine.sourceHashtags(template, s.placeholderKeys, inputs(post))
    }

    /** Gives the picked hashtags a place in the text, below it. */
    fun insertTags() = edit { post ->
        post.copy(body = listOf(post.body.trimEnd(), PostValidator.TAGS).filter { it.isNotEmpty() }.joinToString("\n\n"))
    }

    /** Takes a link that may name its sharer out of the text. */
    fun removeLink() = edit { post ->
        val link = post.sourceUrl ?: return@edit post
        post.copy(
            body = post.body.replace(link, "").lines().joinToString("\n") { it.trimEnd() }
                .replace(Regex("\n{3,}"), "\n\n").trim(),
        )
    }

    /** Writes the text, hashtags, visibility and content warning again from the channel's settings; edits to them are replaced. */
    fun rewriteFromChannel() = change(PostPatch(rerender = true))

    fun removePicture(position: Int) = change(PostPatch(media = listOf(PostMediaPatch(position, remove = true))))

    fun crop(position: Int, rect: CropRect) = derive(position, DeriveRequest(crop = rect))

    fun cleanUp(position: Int, profileId: String) = derive(position, DeriveRequest(profileId = profileId))

    /**
     * Cleans one picture with areas drawn for it: [instruction] and [modelId]
     * go with the areas erased by the image model, for this picture only.
     */
    fun cleanUp(position: Int, areas: List<CleanupArea>, instruction: String, modelId: String?) =
        derive(position, DeriveRequest(areas = areas, instruction = instruction.ifBlank { null }, modelId = modelId))

    /** Keeps drawn areas as a profile's, so the next screenshot from the same app is cleaned without drawing. */
    fun saveProfile(profileId: String, areas: List<CleanupArea>) = ServiceLocator.appScope.launch {
        val dao = db.cleanup()
        dao.deleteRulesOf(profileId)
        dao.upsertRules(
            areas.mapIndexed { i, a ->
                ProfileRule(
                    id = UUID.randomUUID().toString(), profileId = profileId,
                    left = a.left, top = a.top, right = a.right, bottom = a.bottom,
                    treatment = runCatching { TreatmentKind.valueOf(a.treatment) }.getOrDefault(TreatmentKind.FILL),
                    sortOrder = i,
                )
            },
        )
        ServiceLocator.settings(getApplication()).setLastCleanupProfile(profileId)
    }

    /** A new, empty clean-up profile; the first one becomes the default. */
    suspend fun createProfile(name: String): CleanupProfile? {
        if (name.isBlank()) return null
        val dao = db.cleanup()
        val profile = CleanupProfile(UUID.randomUUID().toString(), name.trim(), isDefault = dao.profiles().isEmpty())
        dao.upsertProfile(profile)
        _state.update { it.copy(profiles = dao.profiles()) }
        return profile
    }

    suspend fun profileAreas(profileId: String): List<CleanupArea> =
        db.cleanup().enabledRules(profileId).map { CleanupArea(it.left, it.top, it.right, it.bottom, it.treatment.name) }

    suspend fun lastProfileId(): String? {
        val profiles = _state.value.profiles
        val remembered = ServiceLocator.settings(getApplication()).current().lastCleanupProfileId
        return profiles.firstOrNull { it.id == remembered }?.id ?: profiles.firstOrNull { it.isDefault }?.id ?: profiles.firstOrNull()?.id
    }

    /** Picks the alt-text model for this post; the default in Settings stays as it is. */
    fun setAltModel(id: String) = _state.update { it.copy(altModelId = id) }

    /** Goes back one edit: the picture this one was made from. */
    fun undoEdit(position: Int) {
        val parent = _state.value.post?.media?.firstOrNull { it.position == position }?.asset?.parentId ?: return
        change(PostPatch(media = listOf(PostMediaPatch(position, assetId = parent))))
    }

    private fun derive(position: Int, request: DeriveRequest) = viewModelScope.launch {
        val api = backend ?: return@launch
        val asset = _state.value.post?.media?.firstOrNull { it.position == position }?.asset ?: return@launch
        _state.update { it.copy(mediaBusy = true) }
        runCatching { api.derive(asset.id, request) }
            .onSuccess { made ->
                // Say when the model was not used: a local fill without a word looks like nothing happened.
                made.aiFailure?.let { why ->
                    Toast.makeText(getApplication(), getApplication<Application>().getString(R.string.cleanup_filled_locally, why), Toast.LENGTH_LONG).show()
                }
                send(PostPatch(media = listOf(PostMediaPatch(position, assetId = made.id))))
            }
            .onFailure { handle(it) }
        _state.update { it.copy(mediaBusy = false) }
    }

    /** Asks the project's model to describe a picture; the text lands in the field to check. */
    fun suggestAlt(position: Int) = viewModelScope.launch {
        val api = backend ?: return@launch
        val id = postId ?: return@launch
        _state.update { it.copy(altBusy = it.altBusy + position) }
        runCatching { api.suggestAlt(id, position, _state.value.altModelId) }
            .onSuccess { setAltText(position, it.text) }
            .onFailure { handle(it) }
        _state.update { it.copy(altBusy = it.altBusy - position) }
    }

    /** A change that cannot wait for typing to stop. Pending edits go first. */
    private fun change(patch: PostPatch) {
        if (!_state.value.editable) return
        viewModelScope.launch { send(patch) }
    }

    // Like a save, finished once started: the next change names the version this one makes.
    private suspend fun send(patch: PostPatch) = withContext(NonCancellable) {
        flush()
        saving.withLock {
            val api = backend ?: return@withLock
            val from = base ?: return@withLock
            runCatching { api.patchPost(from.id, from.version, patch) }
                .onSuccess { saved -> base = saved; _state.update { it.copy(post = saved) } }
                .onFailure { handle(it) }
        }
    }

    /** Saves now whatever differs from the server's copy, instead of after the typing pause. */
    suspend fun flush() {
        saveJob?.cancel()
        save()
    }

    // A save once started is finished even when typing cancels its job: cut
    // off after the patch landed, the next save would carry a stale version.
    private suspend fun save(): Unit = withContext(NonCancellable) { saveNow() }

    private suspend fun saveNow() {
        saving.withLock {
            val api = backend ?: return
            val from = base ?: return
            val edited = _state.value.post ?: return
            val patch = diff(from, edited) ?: run {
                _state.update { it.copy(unsaved = false) }
                unsavedEdits.forget(from.id)
                return
            }
            runCatching { api.patchPost(from.id, from.version, patch) }
                .onSuccess { saved ->
                    base = saved
                    unsavedEdits.forget(saved.id)
                    _state.update { s ->
                        // Typed on while saving: keep that, on the new version.
                        val now = s.post
                        if (now == edited) s.copy(post = saved, unsaved = false)
                        else s.copy(post = now?.copy(version = saved.version, lock = saved.lock), unsaved = true)
                    }
                }
                .onFailure { handle(it) }
        }
    }

    /**
     * Saves, then asks the server to freeze the draft for review. The server
     * checks again: it has the last word on what the channel takes.
     */
    fun markReady(onReady: (String) -> Unit) = viewModelScope.launch {
        val api = backend ?: return@launch
        val id = postId ?: return@launch
        _state.update { it.copy(readying = true, refusals = emptyList()) }
        flush()
        val version = base?.version
        if (version == null || _state.value.unsaved) {
            _state.update { it.copy(readying = false) }
            return@launch
        }
        runCatching { api.markReady(id, version) }
            .onSuccess {
                // The server let go of the lock with the freeze.
                _state.update { s -> s.copy(readying = false, lock = EditLock.Frozen(it.stage)) }
                onReady(it.id)
            }
            .onFailure { e ->
                _state.update { it.copy(readying = false, refusals = (e as? ServerException)?.violations.orEmpty()) }
                handle(e)
            }
    }

    /** Leaves the draft at once; what is not saved yet is saved behind it. */
    fun close(onDone: () -> Unit) {
        if (closed) return
        leave()
        onDone()
    }

    private fun leave() {
        closed = true
        val opening = session
        opening?.cancel()
        saveJob?.cancel()
        val api = backend ?: return
        val id = postId ?: return
        // Held, or asked for and perhaps granted by now; otherwise there is nothing to save or to let go of.
        val held = _state.value.lock == EditLock.Held
        if (!held && _state.value.lock != EditLock.Asking) return
        unsavedEdits.leave(api, id, base.takeIf { held }, _state.value.post.takeIf { held }) {
            opening?.join()
            saving.withLock { base?.let { from -> _state.value.post?.let { from to it } } }.takeIf { held }
        }
    }

    fun delete(onDone: () -> Unit) = viewModelScope.launch {
        val api = backend ?: return@launch
        val id = postId ?: return@launch
        saveJob?.cancel()
        runCatching { api.deletePost(id) }
            .onSuccess {
                closed = true
                unsavedEdits.forget(id)
                onDone()
            }
            .onFailure { handle(it) }
    }

    fun clearMessage() = _state.update { it.copy(message = null) }

    override fun onCleared() {
        // Left without "back" (the app was closed): save and let go anyway.
        if (!closed) leave()
    }

    private fun inputs(post: PostDto) = TemplateEngine.Inputs(
        link = post.sourceUrl,
        source = ContentSource.fromName(post.origin),
        fields = post.sourceFields,
    )

    companion object {
        const val SAVE_DELAY_MS = 1_000L
        /** The server's lock lasts five minutes; renewing every minute leaves room for a bad connection. */
        const val RENEW_MS = 60_000L
        const val WATCH_MS = 10_000L

        /** What changed between the server's copy and the edited one, as a patch; null when nothing did. */
        fun diff(from: PostDto, to: PostDto): PostPatch? {
            val media = to.media.mapNotNull { m ->
                val before = from.media.firstOrNull { it.position == m.position } ?: return@mapNotNull null
                if (before.altText.orEmpty() == m.altText.orEmpty()) null else PostMediaPatch(m.position, altText = m.altText.orEmpty())
            }
            val patch = PostPatch(
                body = to.body.takeIf { it != from.body },
                hashtags = to.hashtags.takeIf { it != from.hashtags },
                addSourceHashtags = to.addSourceHashtags.takeIf { it != from.addSourceHashtags },
                contentWarning = to.contentWarning.orEmpty().takeIf { it != from.contentWarning.orEmpty() },
                visibility = to.visibility.takeIf { it != from.visibility },
                channelId = to.channelId?.takeIf { it != from.channelId },
                media = media.ifEmpty { null },
            )
            return patch.takeIf { it != PostPatch() }
        }
    }
}
