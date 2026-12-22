package app.vela.wallpaper.ui

import android.text.format.Formatter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
    val garden = if (model.darkMode) listOf(Color(0xFF233E34), Color(0xFF27463F), Color(0xFF2A4C62))
        else listOf(Color(0xFFE5EBCB), Color(0xFFFFEFBB), Color(0xFFA6DBD2))
    var tilt by remember { mutableFloatStateOf(0f) }
    val lean = animateFloatAsState(if (animated) tilt else 0f,
        if (animated) spring(.63f, 370f) else androidx.compose.animation.core.snap(), label = "Shelf tilt")
    BoxWithConstraints(
        Modifier.fillMaxWidth().heightIn(min = if (small) 88.dp else 108.dp)
            .pointerInput(animated) {
                // Observe the finger without taking the vertical scroll or click.
                if (animated) awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    try {
                        var finger = down
                        while (finger.pressed) {
                            tilt = (2f * finger.position.x / size.width - 1f).coerceIn(-1f, 1f)
                            finger = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        }
                    } finally { tilt = 0f }
                }
            }
            .pressFeedback(source, .978f).graphicsLayer {
                rotationY = -lean.value * 7f
                cameraDistance = 12f * density
            }.shadow(3.dp, shape, clip = false).clip(shape)
            .background(Brush.horizontalGradient(garden))
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(.57f), Hairline)), shape)
            .clickable(source, ripple(), role = Role.Button, onClick = open),
    ) {
        val compact = maxWidth < 312.dp * LocalDensity.current.fontScale
        val gardenWidth = if (compact) .475f else .555f
        Box(Modifier.matchParentSize()) {
            Garden(Modifier.align(Alignment.BottomEnd).fillMaxHeight().fillMaxWidth(gardenWidth),
                animated, model.darkMode, lean)
        }
        Column(Modifier.fillMaxWidth(1.037f - gardenWidth).align(Alignment.CenterStart)
            .padding(start = if (compact) 14.dp else 20.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("My library", Modifier.weight(1f, fill = false), fontFamily = DisplayFace,
                    fontWeight = FontWeight.Bold, fontSize = if (compact) 20.sp else 24.sp, letterSpacing = (-.6).sp)
                Spacer(Modifier.width(5.dp))
                Glyph(R.drawable.ic_arrow, size = 17, tint = Leaf)
            }
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (count == 1) "1 wallpaper" else "$count wallpapers",
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Soft)
                if (!compact && hearts > 0 && this@BoxWithConstraints.maxWidth > 357.dp * LocalDensity.current.fontScale) {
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
    var collection by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var checked by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    var naming by rememberSaveable { mutableStateOf(false) }
    var style by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    val members = remember(collection, model.collections) { collection?.let { model.collections[it]?.toSet() } }
    val selectedUris = remember(checked) { checked.toSet() }
    fun finishSelection() {
        collection = editing
        editing = null
        choosing = false
        query = ""
        checked = emptyList()
    }
    val applied = if (model.active) model.applied.clip.uri else null
    val shown = model.library.filter { item ->
        item.clip.title.contains(query.trim(), ignoreCase = true) && (members?.contains(item.clip.uri) ?: when (filter) {
            Filter.ALL -> true
            Filter.FAVORITES -> item.clip.uri in model.favorites
            Filter.IMPORTS -> !model.store.isBuiltIn(item.clip)
        })
    }
    val motion = LocalMotion.current
    val list = rememberLazyListState()
    LaunchedEffect(query, filter, collection, choosing) { list.scrollToItem(0) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically) {
        if (choosing) {
            Text("${checked.size} selected", fontSize = 14.sp, color = Leaf, fontWeight = FontWeight.Bold)
            val all = shown.isNotEmpty() && shown.all { it.clip.uri in selectedUris }
            TextButton({
                val uris = shown.map { it.clip.uri }.toSet()
                checked = ArrayList(if (all) selectedUris - uris else selectedUris + uris)
            }) { Text(if (all) "Clear" else "Select all") }
            TextButton({ finishSelection() }) { Text("Cancel") }
        } else {
            TextButton({
                editing = collection
                checked = ArrayList(model.collections[collection].orEmpty())
                choosing = true
                if (collection != null) {
                    filter = Filter.ALL
                    collection = null
                    query = ""
                }
            }) {
                Glyph(R.drawable.ic_check, size = 17, tint = Leaf)
                Spacer(Modifier.width(6.dp))
                Text(if (collection == null) "Select" else "Edit collection")
            }
            if (collection == null) Text("Group or style wallpapers", fontSize = 12.sp, color = Soft)
            else TextButton({ delete = true }) { Text("Delete collection") }
        }
    }
    LazyColumn(Modifier.weight(1f, fill = false).heightIn(min = 340.dp).fillMaxWidth(), state = list) {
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
                    FilterChip(collection == null && filter == option, { filter = option; collection = null }, { Text(option.title) },
                        shape = CircleShape, colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent, selectedLabelColor = Cream))
                }
                for (name in model.collections.keys) {
                    FilterChip(collection == name, { collection = name }, { Text(name) }, shape = CircleShape,
                        leadingIcon = { Glyph(R.drawable.ic_folder, size = 16, tint = Leaf) })
                }
            }
        }
        if (shown.isEmpty()) {
            item {
                Text(when {
                    query.isNotBlank() -> "No matches. Try another name."
                    collection != null -> "Use Edit collection to add wallpapers."
                    filter == Filter.FAVORITES -> "Tap the heart on a wallpaper to save it here."
                    else -> "Import photos or videos to get started."
                }, Modifier.padding(vertical = 24.dp), fontSize = 15.sp, color = Soft)
            }
        }
        items(shown, key = { it.clip.uri }) { saved ->
            val clip = saved.clip
            val selected = if (choosing) clip.uri in selectedUris else clip.uri == model.selection.clip.uri
            Row(Modifier.fillMaxWidth().then(if (motion) Modifier.animateItem() else Modifier)
                .clip(RoundedCornerShape(16.dp))
                .background(if (selected) Raised else Color.Transparent)
                .selectable(selected, role = if (choosing) Role.Checkbox else Role.RadioButton) {
                    if (choosing) checked = ArrayList(if (selected) checked - clip.uri else checked + clip.uri)
                    else {
                        model.select(saved)
                        close()
                    }
                }.padding(start = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(54.dp, 64.dp).clip(RoundedCornerShape(12.dp)).background(Background),
                    contentAlignment = Alignment.Center) {
                    Still(thumbnail(clip, model.importer), saved.settings.look, saved.settings.dim)
                }
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(clip.title, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        color = if (selected) Leaf else Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(3.dp))
                    val type = if (clip.photo) "Photo" else durationText(saved.playTimeMs, saved.playTimeMs % 1000 != 0L)
                    Text(if (applied == clip.uri && !model.playlist.enabled) "Current wallpaper"
                        else "${clip.width} × ${clip.height}  ·  $type", fontSize = 13.sp, color = Soft)
                    if (clip.uri.startsWith("file:") && clip.bytes > 0) {
                        Text("${Formatter.formatFileSize(LocalContext.current, clip.bytes)} copy", color = Soft, fontSize = 12.sp)
                    }
                }
                if (choosing) Checkbox(selected, null, Modifier.padding(14.dp))
                else FavoriteButton(clip.uri in model.favorites) { model.toggleFavorite(clip) }
                if (!choosing && !model.store.isBuiltIn(clip)) {
                    RoundButton(R.drawable.ic_bin, "Remove ${clip.title}", iconSize = 19) { removing = clip }
                }
            }
        }
    }
    Spacer(Modifier.height(18.dp))
    if (!choosing) ActionButton("Import", R.drawable.ic_add, onClick = choose)
    else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) {
            ActionButton("Copy style", null, primary = false, enabled = checked.isNotEmpty()) { style = true }
        }
        Box(Modifier.weight(1.2f)) {
            ActionButton(if (editing == null) "Collection" else "Save", null, enabled = checked.isNotEmpty()) {
                val name = editing
                if (name == null) naming = true
                else { model.collection(name, selectedUris); finishSelection() }
            }
        }
    }
    if (naming) {
        var title by rememberSaveable { mutableStateOf("") }
        val clean = title.trim()
        val exists = model.collections.keys.any { it.equals(clean, ignoreCase = true) }
        AlertDialog(onDismissRequest = { naming = false }, title = { Text("New collection") },
            text = {
                OutlinedTextField(title, { title = it.take(64) }, singleLine = true,
                    label = { Text("Collection name") }, isError = exists,
                    supportingText = {
                        if (exists) Text("That name is already in use.")
                        else if (clean.isNotEmpty() && !validCollectionName(clean)) Text("Choose a name different from the built-in filters.")
                    })
            },
            confirmButton = { TextButton({
                model.collection(clean, selectedUris)
                editing = clean
                naming = false
                finishSelection()
            }, enabled = validCollectionName(clean) && !exists) { Text("Create") } },
            dismissButton = { TextButton({ naming = false }) { Text("Cancel") } })
    }
    if (style) {
        AlertDialog(onDismissRequest = { style = false }, title = { Text("Copy style to ${checked.size}?") },
            text = { Text("Use the framing, look, dimming, effects and video speed from ${model.selection.clip.title}. Each wallpaper keeps its own trim.") },
            confirmButton = { TextButton({
                model.copyStyle(selectedUris)
                style = false
                close()
            }) { Text("Apply") } },
            dismissButton = { TextButton({ style = false }) { Text("Cancel") } })
    }
    if (delete) {
        AlertDialog(onDismissRequest = { delete = false }, title = { Text("Delete $collection?") },
            text = { Text("Wallpapers stay in your library. A playlist using this collection will stop.") },
            confirmButton = { TextButton({
                collection?.let { model.collection(it, emptySet()) }
                collection = null
                delete = false
            }) { Text("Delete") } },
            dismissButton = { TextButton({ delete = false }) { Text("Cancel") } })
    }
    removing?.let { clip ->
        val replacement = if (clip.uri == applied) model.library.first { model.store.isBuiltIn(it.clip) } else null
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${clip.title}?") },
            text = {
                val warning = when {
                    replacement == null -> ""
                    model.playlist.enabled -> "Meadow will replace this wallpaper as the playlist fallback. "
                    else -> "This is your current wallpaper. Switch to Meadow, or cancel and apply another wallpaper first. "
                }
                Text(warning + "Removing it deletes its edits from Vela. Your original file stays on your device.")
            },
            confirmButton = {
                TextButton({ model.remove(clip, replacement); removing = null }) {
                    Text(if (replacement == null) "Remove" else "Use Meadow and remove")
                }
            },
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
