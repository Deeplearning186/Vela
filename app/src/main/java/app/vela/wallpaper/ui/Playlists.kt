package app.vela.wallpaper.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.wallpaper.EditorModel
import app.vela.wallpaper.R
import app.vela.wallpaper.data.*
import java.time.LocalTime
import org.json.JSONObject

private val PlanSaver = Saver<Playlist, String>(
    save = { it.json().toString() },
    restore = { decodePlaylist(JSONObject(it)) },
)

@Composable
internal fun ColumnScope.Playlists(
    model: EditorModel,
    close: () -> Unit,
    library: () -> Unit,
    apply: () -> Unit,
) {
    val saved = model.playlist
    var plan by rememberSaveable(saved, stateSaver = PlanSaver) { mutableStateOf(saved) }
    val counts = remember(model.library, model.collections, model.favorites) {
        val available = model.library.mapTo(mutableSetOf()) { it.clip.uri }
        linkedMapOf(ALL to available.size, FAVORITES to model.favorites.count { it in available }).apply {
            model.collections.forEach { (name, items) -> put(name, items.count { it in available }) }
        }
    }
    val selected = if (plan.scheduled) listOf(plan.morning, plan.afternoon, plan.night) else listOf(plan.source)
    val empty = selected.firstOrNull { (counts[it] ?: 0) == 0 }
    val playing = saved.enabled && model.active
    Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
        if (playing) {
            val current = saved.sourceAt(LocalTime.now().hour)
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Playing", fontSize = 13.sp, color = Soft)
                    Text(sourceTitle(current), fontWeight = FontWeight.Bold, color = Leaf, fontSize = 16.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                TextButton({ model.nextInPlaylist(); close() }, enabled = (counts[current] ?: 0) > 1) {
                    Glyph(R.drawable.ic_play, size = 14, tint = LocalContentColor.current)
                    Spacer(Modifier.width(5.dp))
                    Text("Next")
                }
                TextButton({ model.keepCurrentWallpaper(); close() }) { Text("Stop") }
            }
        }
        Row(Modifier.fillMaxWidth().background(Raised, CircleShape).padding(4.dp).selectableGroup()) {
            listOf(false, true).forEach { clock ->
                val selectedMode = plan.scheduled == clock
                Text(if (clock) "Schedule" else "One list",
                    Modifier.weight(1f).then(if (selectedMode) Modifier.enamel(Panel, depth = 2.dp) else Modifier)
                        .clip(CircleShape)
                        .selectable(selectedMode, role = Role.RadioButton) { plan = plan.copy(scheduled = clock) }
                        .padding(vertical = 12.dp),
                    textAlign = TextAlign.Center, color = if (selectedMode) Leaf else Soft, fontSize = 15.sp,
                    fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Background)
            .then(if (LocalMotion.current) Modifier.animateContentSize() else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp)) {
            if (plan.scheduled) {
                Period("Morning", R.drawable.studio_tool_dim, plan.morningHour, 0 until plan.afternoonHour, plan.morning, counts,
                    time = { plan = plan.copy(morningHour = it) }, choose = { plan = plan.copy(morning = it) })
                HorizontalDivider(color = Hairline)
                Period("Afternoon", R.drawable.studio_trees, plan.afternoonHour, plan.morningHour + 1 until plan.nightHour, plan.afternoon, counts,
                    time = { plan = plan.copy(afternoonHour = it) }, choose = { plan = plan.copy(afternoon = it) })
                HorizontalDivider(color = Hairline)
                Period("Night", R.drawable.studio_lamp, plan.nightHour, plan.afternoonHour + 1..23, plan.night, counts,
                    time = { plan = plan.copy(nightHour = it) }, choose = { plan = plan.copy(night = it) })
            } else {
                Sources(plan.source, counts, Modifier.fillMaxWidth()) { plan = plan.copy(source = it) }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(if (plan.scheduled) "Local start times" else "Group items in My library",
                Modifier.weight(1f), fontSize = 13.sp, color = Soft)
            TextButton(library) {
                Glyph(R.drawable.ic_plus, size = 16, tint = Leaf)
                Spacer(Modifier.width(4.dp))
                Text("Collection")
            }
        }
        if (empty != null) {
            Text("${sourceTitle(empty)} is empty. Choose another list or add wallpapers in My library.",
                Modifier.padding(bottom = 10.dp), color = MaterialTheme.colorScheme.error, fontSize = 14.sp)
        } else if (counts[ALL] == 1) {
            Text("Add another photo or video to rotate wallpapers.", Modifier.padding(bottom = 10.dp),
                color = Soft, fontSize = 14.sp)
        }
        HorizontalDivider(color = Hairline)
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Change interval", Modifier.weight(1f), fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Picker("Change interval", plan.intervalMinutes, INTERVALS, ::intervalTitle,
                Modifier.widthIn(max = 158.dp), choose = { plan = plan.copy(intervalMinutes = it) })
        }
        Option("Shuffle", "Avoid playing the same wallpaper twice in a row.", plan.shuffle) {
            plan = plan.copy(shuffle = it)
        }
        Option("Double-tap to skip", "Tap twice on the wallpaper to switch on supported launchers.",
            plan.doubleTap) { plan = plan.copy(doubleTap = it) }
    }
    Spacer(Modifier.height(12.dp))
    val save = plan.copy(enabled = true)
    ActionButton(if (!playing) "Start playlist" else if (save == saved) "Done" else "Save playlist",
        if (playing) R.drawable.ic_check else R.drawable.ic_play, enabled = empty == null) {
        model.savePlaylist(save)
        close()
        if (!model.active) apply()
    }
}

private fun sourceTitle(value: String) = when (value) {
    ALL -> "All wallpapers"
    FAVORITES -> "Favorites"
    else -> value
}

private fun intervalTitle(minutes: Int) = when (minutes) {
    0 -> "Manual"
    1 -> "1 minute"
    60 -> "1 hour"
    1440 -> "1 day"
    in 2..59 -> "$minutes minutes"
    else -> "${minutes / 60} hours"
}

@Composable
private fun Period(
    label: String,
    icon: Int,
    start: Int,
    range: IntRange,
    source: String,
    counts: Map<String, Int>,
    time: (Int) -> Unit,
    choose: (String) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val illustrate = maxWidth >= 304.dp * LocalDensity.current.fontScale
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (illustrate) {
                Image(painterResource(icon), null, Modifier.size(36.dp).restingShadow())
                Spacer(Modifier.width(6.dp))
            }
            Picker("$label starts at", start, range.toList(), { it.toString().padStart(2, '0') + ":00" },
                Modifier.weight(1f), subtitle = { label }, choose = time)
            Sources(source, counts, Modifier.weight(1.4f), choose)
        }
    }
}

@Composable
private fun Sources(
    source: String,
    counts: Map<String, Int>,
    modifier: Modifier = Modifier,
    choose: (String) -> Unit,
) {
    Picker("Choose wallpapers", source, counts.keys.toList(), ::sourceTitle, modifier,
        subtitle = { if (counts[it] == 1) "1 wallpaper" else "${counts[it] ?: 0} wallpapers" }, choose = choose)
}

@Composable
private fun <T> Picker(
    label: String,
    value: T,
    options: List<T>,
    title: (T) -> String,
    modifier: Modifier,
    subtitle: ((T) -> String)? = null,
    choose: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val compact = LocalDensity.current.fontScale > 1.2f
    Box(modifier) {
        Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = label) { expanded = true }
            .padding(horizontal = if (compact) 4.dp else 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f, fill = subtitle != null)) {
                Text(title(value), color = Leaf, fontSize = if (compact) 14.sp else 16.sp,
                    fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle(value), color = Soft, fontSize = 13.sp)
            }
            Box(Modifier.padding(start = 4.dp).rotate(90f)) { Glyph(R.drawable.ic_arrow, size = 16, tint = Leaf) }
        }
        DropdownMenu(expanded, { expanded = false }, containerColor = Panel) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(title(option), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = {
                        if (value == option) Glyph(R.drawable.ic_check, size = 18, tint = Leaf)
                    }, onClick = {
                        expanded = false
                        choose(option)
                    })
            }
        }
    }
}

@Composable
private fun Option(label: String, hint: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = change)
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 14.dp)) {
            Text(label, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(hint, color = Soft, fontSize = 13.sp, lineHeight = 19.sp)
        }
        Switch(value, onCheckedChange = null)
    }
}
