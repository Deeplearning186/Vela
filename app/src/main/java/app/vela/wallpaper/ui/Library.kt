package app.vela.wallpaper.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.wallpaper.EditorModel
import app.vela.wallpaper.R
import app.vela.wallpaper.data.*

internal val Clip.poster: Int?
    get() = when {
        !uri.startsWith("android.resource:") -> null
        uri.endsWith("/meadow") -> R.drawable.meadow
        uri.endsWith("/moonrise") -> R.drawable.moonrise
        uri.endsWith("/aurora") -> R.drawable.aurora
        uri.endsWith("/solstice") -> R.drawable.solstice
        else -> null
    }

@Composable
internal fun thumbnail(clip: Clip, importer: VideoImporter): Painter? {
    val frame by produceState(importer.cachedThumbnail(clip), clip) {
        value = importer.thumbnail(clip, clip.poster)
    }
    return remember(frame) { frame?.let { BitmapPainter(it.asImageBitmap()) } }
}

@Composable
internal fun Still(painter: Painter?, look: Look, dim: Int = 0, fit: Boolean = false) {
    if (painter == null) {
        Glyph(R.drawable.ic_play, size = 18)
        return
    }
    val filter = remember(look, dim) {
        if (look == Look.ORIGINAL && dim == 0) null
        else ColorFilter.colorMatrix(ColorMatrix(look.colorMatrix(dim)))
    }
    Image(painter, null, Modifier.fillMaxSize(), colorFilter = filter,
        contentScale = if (fit) ContentScale.Fit else ContentScale.Crop)
}

@Composable
internal fun SceneStrip(model: EditorModel, small: Boolean, viewAll: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(if (small) 42.dp else 48.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("Wallpapers", fontFamily = DisplayFace, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxHeight().clip(CircleShape).clickable(role = Role.Button, onClick = viewAll)
            .padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("View all", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Accent)
            Spacer(Modifier.width(4.dp))
            Glyph(R.drawable.ic_arrow, size = 16, tint = Accent)
        }
    }
    val items = model.library
    val current = model.selection.clip.uri
    val state = rememberLazyListState()
    LaunchedEffect(current) {
        val index = items.indexOfFirst { it.clip.uri == current }
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none {
            it.index == index && it.offset >= 0 && it.offset + it.size <= state.layoutInfo.viewportEndOffset
        }) state.scrollToItem(index)
    }
    BoxWithConstraints(Modifier.fillMaxWidth().height(if (small) 78.dp else 98.dp)) {
        val spacing = 3.dp
        val minWidth = 80.dp * LocalDensity.current.fontScale
        // Fit the whole starter collection. Leave the next title peeking in for longer libraries.
        val width = ((maxWidth - spacing * 3) / (if (items.size > 4) 3.65f else 4f)).coerceAtLeast(minWidth)
        LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(spacing)) {
            items(items, key = { it.clip.uri }) { item ->
                val selected = item.clip.uri == current
                Box(
                    Modifier.width(width).fillMaxHeight()
                        .selectable(selected, role = Role.RadioButton) { if (!selected) model.edit(item) }
                        .selectionFrame(selected),
                    contentAlignment = Alignment.Center,
                ) {
                    Still(thumbnail(item.clip, model.importer), item.settings.look, item.settings.dim)
                    Spacer(Modifier.fillMaxWidth().fillMaxHeight(.58f).align(Alignment.BottomCenter)
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE60A2016)))))
                    Text(item.clip.title, Modifier.align(Alignment.BottomCenter).padding(horizontal = 5.dp, vertical = 7.dp),
                        color = Cream, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    if (selected) {
                        Box(Modifier.align(Alignment.TopEnd).padding(6.dp)
                            .background(Cream, CircleShape).padding(3.dp)) {
                            Glyph(R.drawable.ic_check, size = 13, tint = Ink)
                        }
                    }
                }
            }
        }
    }
}

private enum class Filter(val title: String) { ALL("All"), FAVORITES("Favorites"), IMPORTS("Imported") }

@Composable
internal fun ColumnScope.Library(model: EditorModel, close: () -> Unit, choose: () -> Unit) {
    var removing by remember { mutableStateOf<Clip?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(Filter.ALL) }
    val applied = if (model.active) model.applied.clip.uri else null
    val shown = model.library.filter { item ->
        item.clip.title.contains(query.trim(), ignoreCase = true) && when (filter) {
            Filter.ALL -> true
            Filter.FAVORITES -> item.clip.uri in model.favorites
            Filter.IMPORTS -> !model.store.isBuiltIn(item.clip)
        }
    }
    val list = rememberLazyListState()
    LaunchedEffect(query, filter) { list.scrollToItem(0) }
    LazyColumn(Modifier.weight(1f, fill = false).heightIn(min = 360.dp).fillMaxWidth(), state = list) {
        item {
            OutlinedTextField(value = query, onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
                singleLine = true, placeholder = { Text("Search wallpapers") },
                leadingIcon = { Glyph(R.drawable.ic_search, tint = Soft) },
                trailingIcon = {
                    if (query.isNotEmpty()) RoundButton(R.drawable.ic_close, "Clear search") { query = "" }
                })
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Filter.entries.forEach { option ->
                    FilterChip(filter == option, { filter = option }, { Text(option.title) },
                        shape = CircleShape, colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent, selectedLabelColor = Cream))
                }
            }
        }
        if (shown.isEmpty()) {
            item {
                Text(when {
                    query.isNotBlank() -> "No matches. Try another name."
                    filter == Filter.FAVORITES -> "Tap the heart on a wallpaper to save it here."
                    else -> "Import a video to add it to your library."
                }, Modifier.padding(vertical = 24.dp), fontSize = 15.sp, color = Soft)
            }
        }
        items(shown, key = { it.clip.uri }) { saved ->
            val clip = saved.clip
            val selected = clip.uri == model.selection.clip.uri
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                .background(if (selected) Raised else Color.Transparent)
                .selectable(selected, role = Role.RadioButton) {
                    if (!selected) model.edit(saved)
                    close()
                }.padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(54.dp, 64.dp).clip(RoundedCornerShape(12.dp)).background(Background),
                    contentAlignment = Alignment.Center) {
                    Still(thumbnail(clip, model.importer), saved.settings.look, saved.settings.dim)
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(clip.title, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = if (selected) Accent else Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                    Text(if (applied == clip.uri) "Current wallpaper"
                        else "${clip.width} × ${clip.height}  •  ${durationText(saved.playTimeMs, saved.playTimeMs % 1000 != 0L)}",
                        fontSize = 13.sp, color = Soft)
                }
                FavoriteButton(clip.uri in model.favorites) { model.toggleFavorite(clip) }
                if (!model.store.isBuiltIn(clip) && clip.uri != applied) {
                    RoundButton(R.drawable.ic_bin, "Remove ${clip.title}", iconSize = 19) { removing = clip }
                }
            }
        }
    }
    Spacer(Modifier.height(18.dp))
    ActionButton("Import video", R.drawable.ic_add, onClick = choose)
    removing?.let { clip ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${clip.title}?") },
            text = { Text("This removes the video and its edits from Vela. Your original file stays on your device.") },
            confirmButton = { TextButton({ model.remove(clip); removing = null }) { Text("Remove") } },
            dismissButton = { TextButton({ removing = null }) { Text("Cancel") } },
        )
    }
}

@Composable
internal fun FavoriteButton(favorite: Boolean, overlay: Boolean = false, onClick: () -> Unit) {
    RoundButton(
        if (favorite) R.drawable.ic_heart_filled else R.drawable.ic_heart,
        if (favorite) "Remove from favorites" else "Add to favorites",
        if (overlay) Glass else Color.Transparent, size = 38, iconSize = 21,
        tint = when {
            favorite && overlay -> Color(0xFFFFA090)
            favorite -> Color(0xFFB74B35)
            overlay -> Cream
            else -> Ink
        },
        onClick = onClick,
    )
}
