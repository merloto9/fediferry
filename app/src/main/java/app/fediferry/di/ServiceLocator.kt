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
package app.fediferry.di

import app.fediferry.alt.VisionModel
import app.fediferry.alt.VisionHashtagProvider
import app.fediferry.alt.HashtagProvider
import app.fediferry.connect.LocalImporter
import app.fediferry.connect.ProjectMerge
import app.fediferry.connect.ProjectSync
import app.fediferry.connect.ServerAuth
import app.fediferry.upload.PendingShares
import app.fediferry.backend.PostBackend
import app.fediferry.phone.PhoneBackend
import app.fediferry.link.MediaFetcher
import app.fediferry.backend.ServerBackend
import app.fediferry.connect.ServerConnection
import app.fediferry.connect.ServerConnections
import android.annotation.SuppressLint
import android.content.Context
import app.fediferry.R
import app.fediferry.alt.AltTextProvider
import app.fediferry.alt.VisionAltTextProvider
import app.fediferry.data.AiModels
import app.fediferry.data.ItemRepository
import app.fediferry.data.MediaVault
import app.fediferry.data.SettingsStore
import app.fediferry.data.TokenStore
import app.fediferry.data.db.AppDatabase
import app.fediferry.data.model.AiKind
import app.fediferry.drafts.UnsavedEdits
import java.io.File
import app.fediferry.data.model.AiModel
import app.fediferry.link.LinkResolver
import app.fediferry.link.OkHttpMediaFetcher
import app.fediferry.mastodon.AuthManager
import app.fediferry.mastodon.MastodonClient
import app.fediferry.media.cleanup.EditWireFormat
import app.fediferry.media.cleanup.HttpImageEditProvider
import app.fediferry.media.cleanup.ImageEditProvider
import app.fediferry.media.cleanup.MaskPolarity
import app.fediferry.media.cleanup.NoImageEditProvider
import app.fediferry.module.Modules
import app.fediferry.feed.SourceFeed
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

/**
 * Hand-rolled singletons. The app has one graph and no test doubles worth a DI
 * framework; workers and receivers reach in through [Context] alone.
 */
@SuppressLint("StaticFieldLeak") // every holder below is built from applicationContext
object ServiceLocator {

    @Volatile private var db: AppDatabase? = null
    @Volatile private var repo: ItemRepository? = null
    @Volatile private var http: OkHttpClient? = null
    @Volatile private var api: MastodonClient? = null
    @Volatile private var tokenStore: TokenStore? = null
    @Volatile private var serverConnections: ServerConnections? = null
    @Volatile private var pendingShares: PendingShares? = null
    @Volatile private var unsavedEdits: UnsavedEdits? = null
    @Volatile private var projectSync: ProjectSync? = null
    @Volatile private var aiModelStore: AiModels? = null
    @Volatile private var settingsStore: SettingsStore? = null
    @Volatile private var authManager: AuthManager? = null
    @Volatile private var resolverHttp: OkHttpClient? = null
    @Volatile private var sourceFeeds: List<SourceFeed>? = null

    /**
     * For work that must finish even though the screen that started it is gone.
     *
     * Saving a setting is the case that matters: viewModelScope is cancelled
     * the moment the settings screen is left, so typing a value and going
     * straight back lost it.
     */
    val appScope: CoroutineScope by lazy {
        CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    fun database(context: Context): AppDatabase = db ?: synchronized(this) {
        db ?: AppDatabase.build(context.applicationContext).also { db = it }
    }

    fun items(context: Context): ItemRepository = repo ?: synchronized(this) {
        repo ?: run {
            val database = database(context)
            ItemRepository(
                items = database.items(),
                templates = database.templates(),
                accounts = database.accounts(),
                media = mediaVault(context),
                cleanupDao = database.cleanup(),
                editProvider = { imageEditProvider(context) },
                maskPolarity = { maskPolarity(context) },
                editInstruction = { settings(context).current().imageInstruction },
                resolvers = linkResolvers(),
                fetcher = OkHttpMediaFetcher(linkHttp()),
                placeholderKeys = database.placeholderKeys(),
                context = context.applicationContext,
                phoneUses = { path -> database.phone().anyAssetAt(path) },
            )
        }.also { repo = it }
    }

    fun http(): OkHttpClient = http ?: synchronized(this) {
        http ?: OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(120, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            // The project token, for pictures loaded from the FediFerry server only.
            .addInterceptor(ServerAuth)
            .build()
            .also { http = it }
    }

    /** The platforms whose posts can be browsed in the Sources space. */
    fun feeds(): List<SourceFeed> = sourceFeeds ?: synchronized(this) {
        sourceFeeds ?: Modules.feeds(linkHttp()).also { sourceFeeds = it }
    }

    /**
     * Services whose links can be turned back into media. Order matters only in
     * that the first match wins; no two resolvers claim the same host.
     */
    fun linkResolvers(): List<LinkResolver> =
        Modules.resolvers(linkHttp())

    /**
     * A tighter-deadline client for link resolution. A share must not sit
     * waiting on a slow third party — if it takes this long, fall back to the
     * screenshot flow instead.
     */
    private fun linkHttp(): OkHttpClient = resolverHttp ?: synchronized(this) {
        resolverHttp ?: http().newBuilder()
            .callTimeout(15, TimeUnit.SECONDS)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
            .also { resolverHttp = it }
    }

    fun mastodon(context: Context): MastodonClient = api ?: synchronized(this) {
        api ?: MastodonClient(http(), context.applicationContext).also { api = it }
    }

    fun localImporter(context: Context): LocalImporter =
        LocalImporter(context.applicationContext, database(context), pendingShares(context), phone(context))

    fun projectMerge(context: Context): ProjectMerge =
        ProjectMerge(context.applicationContext, database(context), tokens(context), auth(context), projectSync(context), localImporter(context))

    fun projectSync(context: Context): ProjectSync = projectSync ?: synchronized(this) {
        projectSync ?: ProjectSync(
            context.applicationContext, database(context), serverConnections(context), aiModels(context), appScope,
        ).also { projectSync = it }
    }

    fun unsavedEdits(context: Context): UnsavedEdits = unsavedEdits ?: synchronized(this) {
        unsavedEdits ?: UnsavedEdits(File(context.applicationContext.filesDir, "unsaved-edits.json"), appScope).also { unsavedEdits = it }
    }

    fun pendingShares(context: Context): PendingShares = pendingShares ?: synchronized(this) {
        pendingShares ?: PendingShares(context.applicationContext).also { pendingShares = it }
    }

    @Volatile private var serverBackend: Pair<ServerConnection, ServerBackend>? = null
    @Volatile private var phoneBackend: PhoneBackend? = null
    @Volatile private var vault: MediaVault? = null

    fun mediaVault(context: Context): MediaVault = vault ?: synchronized(this) {
        vault ?: MediaVault(context.applicationContext).also { vault = it }
    }

    /** Fetches media from services, with the client link resolvers use. */
    fun mediaFetcher(): MediaFetcher = OkHttpMediaFetcher(linkHttp())

    /** The phone's own project, there whether or not a server is connected. */
    fun phone(context: Context): PhoneBackend = phoneBackend ?: synchronized(this) {
        phoneBackend ?: PhoneBackend(context.applicationContext).also { phoneBackend = it }
    }

    /**
     * Where the screens' posts live: the connected server's project, or the
     * phone's own while the app works alone.
     */
    fun backend(context: Context): PostBackend {
        val connections = serverConnections(context)
        val connection = connections.current() ?: return phone(context)
        serverBackend?.takeIf { it.first == connection }?.let { return it.second }
        return synchronized(this) {
            ServerBackend(connections.client(connection), connections.deviceId, key = "server:${connection.address}/${connection.projectId}").also { serverBackend = connection to it }
        }
    }

    fun serverConnections(context: Context): ServerConnections = serverConnections ?: synchronized(this) {
        serverConnections ?: ServerConnections(context.applicationContext, tokens(context), http()).also { serverConnections = it }
    }

    fun tokens(context: Context): TokenStore = tokenStore ?: synchronized(this) {
        tokenStore ?: TokenStore(context.applicationContext).also { tokenStore = it }
    }

    fun settings(context: Context): SettingsStore = settingsStore ?: synchronized(this) {
        settingsStore ?: SettingsStore(context.applicationContext).also { settingsStore = it }
    }

    fun auth(context: Context): AuthManager = authManager ?: synchronized(this) {
        authManager ?: AuthManager(
            context = context.applicationContext,
            client = mastodon(context),
            accounts = database(context).accounts(),
            tokens = tokens(context),
        ).also { authManager = it }
    }

    /**
     * The image model behind the "Erase with AI" treatment, or
     * [NoImageEditProvider] when none is configured. The cleanup pipeline falls
     * back to a local fill either way, so an absent model is not an error.
     */
    suspend fun imageEditProvider(context: Context, modelId: String? = null): ImageEditProvider {
        val model = aiModels(context).pick(AiKind.IMAGE_EDIT, modelId) ?: return NoImageEditProvider
        return imageEditProvider(context, model)
    }

    fun imageEditProvider(context: Context, model: AiModel, client: OkHttpClient = http()): ImageEditProvider =
        HttpImageEditProvider(
            client = client,
            endpoint = model.endpoint,
            model = model.model,
            apiKey = aiModels(context).apiKey(model),
            wireFormat = runCatching { EditWireFormat.valueOf(model.wireFormat) }.getOrDefault(EditWireFormat.MULTIPART),
        )

    /** The mask style of the image model in use; each server wants its own. */
    suspend fun maskPolarity(context: Context, modelId: String? = null): MaskPolarity =
        maskPolarityOf(aiModels(context).pick(AiKind.IMAGE_EDIT, modelId))

    fun maskPolarityOf(model: AiModel?): MaskPolarity =
        runCatching { MaskPolarity.valueOf(model?.maskPolarity.orEmpty()) }.getOrDefault(MaskPolarity.TRANSPARENT_HOLE)

    /** The configured AI models, for alt text and image clean-up. */
    fun aiModels(context: Context): AiModels = aiModelStore ?: synchronized(this) {
        aiModelStore ?: AiModels(
            dao = database(context).aiModels(),
            keys = tokens(context),
            settings = settings(context),
        ).also { aiModelStore = it }
    }

    /**
     * The alt-text model [modelId] names, or the default. With none set up,
     * a provider that fails saying so — a missing model never blocks a post.
     */
    suspend fun visionProvider(context: Context, modelId: String? = null): AltTextProvider {
        val app = context.applicationContext
        val model = aiModels(context).pick(AiKind.ALT_TEXT, modelId)
            ?: return object : AltTextProvider {
                override suspend fun describe(image: ByteArray, mimeType: String): Result<String> =
                    Result.failure(IllegalStateException(app.getString(R.string.post_no_alt_model)))
            }
        return visionProvider(context, model)
    }

    suspend fun visionProvider(context: Context, model: AiModel, client: OkHttpClient = http()): VisionAltTextProvider =
        VisionAltTextProvider(visionModel(context, model, client), settings(context).current().visionPrompt)

    /** The same models suggest hashtags; null when none is set up. */
    suspend fun hashtagProvider(context: Context, modelId: String? = null): HashtagProvider? =
        aiModels(context).pick(AiKind.ALT_TEXT, modelId)?.let { VisionHashtagProvider(visionModel(context, it, http())) }

    private suspend fun visionModel(context: Context, model: AiModel, client: OkHttpClient) =
        VisionModel(client, model.endpoint, model.model, aiModels(context).apiKey(model))
}
