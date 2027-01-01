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

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.fediferry.R
import app.fediferry.api.CropRect
import app.fediferry.api.PostMediaDto
import app.fediferry.data.model.AiModel
import app.fediferry.di.ServiceLocator
import app.fediferry.ui.FullscreenImage
import app.fediferry.ui.ModelPicker
import app.fediferry.ui.StableTextField
import app.fediferry.ui.crop.CropCanvas
import app.fediferry.ui.crop.NormalisedCrop
import coil3.compose.AsyncImage
import coil3.request.ImageRequest

/** At most this much of the window, so a long screenshot still leaves the start of the text in view. */
private const val MOST_OF_WINDOW = 0.7f

/**
 * How high the pictures stand, in pixels: as high as the tallest needs to fill
 * the window's width. Known before any is loaded, so nothing below them moves
 * once they are there.
 */
internal fun pictureHeight(media: List<PostMediaDto>, window: IntSize): Int {
    val tallest = media.maxOfOrNull { m ->
        val w = m.asset.width ?: 0
        val h = m.asset.height ?: 0
        if (w > 0 && h > 0) window.width.toFloat() * h / w else window.width.toFloat()
    } ?: return 0
    return tallest.coerceAtMost(window.height * MOST_OF_WINDOW).toInt()
}

/** The post's pictures, one at a time and side by side to swipe; a tap fills the screen with one. */
@Composable
internal fun Pictures(media: List<PostMediaDto>, pages: PagerState, height: Dp, busy: Boolean) {
    val context = LocalContext.current
    val backend = remember { ServiceLocator.backend(context) }
    var fullScreen by remember { mutableStateOf<PostMediaDto?>(null) }
    fullScreen?.let { shown -> FullscreenImage(backend.mediaUrl(shown.asset.id), shown.altText, onDismiss = { fullScreen = null }) }

    Box(Modifier.fillMaxWidth().height(height).background(MaterialTheme.colorScheme.surfaceContainer)) {
        // The next one is loaded before it is swiped to.
        HorizontalPager(pages, beyondViewportPageCount = 1, modifier = Modifier.fillMaxSize(), key = { media.getOrNull(it)?.position ?: it }) { page ->
            val shown = media.getOrNull(page) ?: return@HorizontalPager
            val picture = remember(shown.asset.id) {
                ImageRequest.Builder(context)
                    .data(backend.mediaUrl(shown.asset.id))
                    // The tile the draft was opened from, until the whole picture is there.
                    .placeholderMemoryCacheKey(backend.thumbnailUrl(shown.asset.id))
                    .build()
            }
            AsyncImage(
                model = picture,
                contentDescription = shown.altText?.ifBlank { null } ?: stringResource(R.string.media_shared_image),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .clickable(onClickLabel = stringResource(R.string.media_show_full_screen)) { fullScreen = shown },
            )
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.BottomCenter))
    }
}

/** What can be done to the picture in view, and which one that is. Below it, never on it: a meme's words reach its edges. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PictureActions(media: PostMediaDto, place: Int, of: Int, state: DraftEditorState, viewModel: DraftEditorViewModel) {
    val context = LocalContext.current
    val url = remember(media.asset.id) { ServiceLocator.backend(context).mediaUrl(media.asset.id) }
    var cropping by remember(media.asset.id) { mutableStateOf(false) }
    var cleaning by remember(media.asset.id) { mutableStateOf(false) }
    val still = media.asset.mime.startsWith("image/") && media.asset.mime != "image/gif"
    val free = !state.mediaBusy

    if (cropping) {
        CropDialog(
            model = url,
            aspect = media.asset.width?.let { w -> media.asset.height?.takeIf { it > 0 }?.let { h -> w.toFloat() / h } } ?: 1f,
            // An untouched screenshot starts on the suggested trim; an edited picture on its whole.
            startOnSuggestion = media.asset.parentId == null,
            onApply = { cropping = false; viewModel.crop(media.position, it) },
            onDismiss = { cropping = false },
        )
    }
    if (cleaning) {
        CleanupDialog(
            model = url,
            pictureKey = media.asset.id,
            state = state,
            viewModel = viewModel,
            onApply = { areas, instruction, modelId -> cleaning = false; viewModel.cleanUp(media.position, areas, instruction, modelId) },
            onDismiss = { cleaning = false },
        )
    }

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // Shown before they can be used, so they do not push the text down a moment later.
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (still) {
                Tool(Icons.Default.Crop, stringResource(R.string.editor_trim), state.editable && free) { cropping = true }
                Tool(Icons.Default.AutoFixHigh, stringResource(R.string.editor_clean_up), state.editable && free) { cleaning = true }
            }
            if (media.asset.parentId != null) {
                TextButton(onClick = { viewModel.undoEdit(media.position) }, enabled = state.editable && free) { Text(stringResource(R.string.draft_undo_edit)) }
            }
            if (of > 1) {
                TextButton(onClick = { viewModel.removePicture(media.position) }, enabled = state.editable && free) { Text(stringResource(R.string.draft_remove_picture)) }
            }
        }
        if (of > 1) {
            Text(
                stringResource(R.string.draft_picture_of, place, of),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 8.dp).align(Alignment.Top).padding(top = 14.dp),
            )
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, name: String, enabled: Boolean, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, enabled = enabled, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Text(name, modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
    }
}

/** The description of the picture in view, for whoever cannot see it. */
@Composable
internal fun Description(
    media: PostMediaDto,
    title: String,
    editable: Boolean,
    busy: Boolean,
    models: List<AiModel>,
    /** Which model writes the description, for this post; the default is set in Settings. */
    model: AiModel?,
    viewModel: DraftEditorViewModel,
) {
    PartTitle(title) {
        if (busy) {
            CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp))
        } else {
            TextButton(onClick = { viewModel.suggestAlt(media.position) }, enabled = editable) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Text(stringResource(R.string.draft_suggest), modifier = Modifier.padding(start = ButtonDefaults.IconSpacing))
            }
        }
    }
    StableTextField(
        key = Triple(media.asset.id, busy, editable),
        value = media.altText.orEmpty(),
        onValueChange = { viewModel.setAltText(media.position, it) },
        label = stringResource(R.string.editor_alt_text),
        showLabel = false,
        enabled = editable,
        minLines = 2,
        supportingText = {
            when {
                busy -> Text(stringResource(R.string.editor_alt_text_busy))
                media.altFailed -> Text(stringResource(R.string.editor_alt_text_failed), color = MaterialTheme.colorScheme.error)
                else -> Text(stringResource(R.string.editor_alt_text_hint))
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    if (editable && models.size > 1) ModelPicker(models = models, current = model, onPick = viewModel::setAltModel)
}

/**
 * Crops on the phone's screen; the backend makes the cropped picture from the
 * rectangle. The trim the screenshot detector finds is offered as
 * "Suggested", and set from the start when [startOnSuggestion].
 */
@Composable
private fun CropDialog(model: Any, aspect: Float, startOnSuggestion: Boolean, onApply: (CropRect) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var crop by remember { mutableStateOf(NormalisedCrop()) }
    var suggestion by remember { mutableStateOf<NormalisedCrop?>(null) }
    LaunchedEffect(model) {
        suggestion = PictureTools.load(context, model)?.let { PictureTools.suggestedCrop(it) }
        if (startOnSuggestion && crop.isWholeImage) suggestion?.let { crop = it }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().padding(vertical = 16.dp)) {
                Text(
                    stringResource(R.string.crop_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                CropCanvas(
                    model = model,
                    crop = crop,
                    onCropChange = { crop = it },
                    aspect = aspect,
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp),
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.delete_back)) }
                    TextButton(onClick = { crop = NormalisedCrop() }) { Text(stringResource(R.string.crop_whole_image)) }
                    suggestion?.let { s -> TextButton(onClick = { crop = s }) { Text(stringResource(R.string.crop_suggested)) } }
                    Button(
                        onClick = { onApply(CropRect(crop.left, crop.top, crop.right, crop.bottom)) },
                        enabled = !crop.isWholeImage,
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.crop_use_this)) }
                }
            }
        }
    }
}
