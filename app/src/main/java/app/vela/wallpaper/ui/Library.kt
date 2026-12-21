package app.vela.wallpaper.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val Clip.poster: Int?
    get() = if (uri.startsWith("android.resource:") && uri.endsWith("/meadow")) R.drawable.meadow else null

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
internal fun LibraryCard(model: EditorModel, small: Boolean, visible: Boolean, open: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(24.dp)
    val count = model.library.size
    val hearts = model.favorites.size
    val animated = LocalMotion.current && visible
    BoxWithConstraints(
        Modifier.fillMaxWidth().heightIn(min = if (small) 88.dp else 108.dp)
            .pressFeedback(source, .975f).clip(shape)
            .background(Brush.horizontalGradient(listOf(Color(0xFFE0ECD3), Color(0xFFEDF1D5), Color(0xFFF8EDBF))))
            .border(1.dp, Color(0x242C6446), shape)
            .clickable(source, ripple(), role = Role.Button, onClick = open),
    ) {
        val compact = maxWidth < 312.dp * LocalDensity.current.fontScale
        val gardenWidth = if (compact) .41f else .49f
        Box(Modifier.matchParentSize()) {
            Garden(Modifier.align(Alignment.BottomEnd).fillMaxHeight().fillMaxWidth(gardenWidth), animated)
        }
        Column(Modifier.fillMaxWidth(1f - gardenWidth).align(Alignment.CenterStart)
            .padding(start = if (compact) 14.dp else 20.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("My library", Modifier.weight(1f, fill = false), fontFamily = DisplayFace,
                    fontWeight = FontWeight.Bold, fontSize = if (compact) 20.sp else 24.sp, letterSpacing = (-.6).sp)
                Spacer(Modifier.width(5.dp))
                Glyph(R.drawable.ic_arrow, size = 17, tint = Accent)
            }
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (count == 1) "1 wallpaper" else "$count wallpapers",
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Soft)
                if (!compact && hearts > 0) {
                    Text("   ·   ", color = Soft)
                    Glyph(R.drawable.ic_heart_filled, "Favorites", 14, Color(0xFFB74B35))
                    Spacer(Modifier.width(4.dp))
                    Swap(hearts) { Text("$it", fontSize = 13.sp, color = Soft, fontWeight = FontWeight.Bold) }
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
    val motion = LocalMotion.current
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
            Row(Modifier.fillMaxWidth().then(if (motion) Modifier.animateItem() else Modifier)
                .clip(RoundedCornerShape(16.dp))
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
    val animate = LocalMotion.current
    val burst = remember { Animatable(1f) }
    var wasFavorite by remember { mutableStateOf(favorite) }
    LaunchedEffect(favorite, animate) {
        val added = favorite && !wasFavorite
        wasFavorite = favorite
        if (added && animate) {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(530, easing = LinearOutSlowInEasing))
        } else burst.snapTo(1f)
    }
    val peach = if (overlay) Color(0xFFFFA090) else Color(0xFFB74B35)
    val rays = remember { List(8) { i ->
        val angle = (i + .25) * PI / 4
        Offset(cos(angle).toFloat(), sin(angle).toFloat())
    } }
    Box(Modifier.drawBehind {
        val t = burst.value
        if (t < 1f) {
            val distance = (11f + 22f * t).dp.toPx()
            rays.forEachIndexed { i, direction ->
                drawCircle(if (i % 2 == 0) peach else Sunlight, (3f * (1f - t)).dp.toPx(),
                    center + direction * distance + Offset(0f, 4.dp.toPx() * t * t))
            }
        }
    }) {
        RoundButton(
            if (favorite) R.drawable.ic_heart_filled else R.drawable.ic_heart,
            if (favorite) "Remove from favorites" else "Add to favorites",
            if (overlay) Glass else Color.Transparent, size = 38, iconSize = 21,
            tint = if (favorite) peach else if (overlay) Cream else Ink,
            onClick = onClick,
        )
    }
}
