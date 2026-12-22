package app.vela.wallpaper.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.wallpaper.R
import app.vela.wallpaper.data.PlaybackSettings
import app.vela.wallpaper.data.SceneEffect
import app.vela.wallpaper.data.SceneSettings
import app.vela.wallpaper.data.speedText
import kotlin.math.roundToInt

@Composable
internal fun EffectsPanel(
    settings: PlaybackSettings,
    change: (PlaybackSettings) -> Unit,
    finish: (Boolean) -> Unit,
    small: Boolean,
) {
    var touch by rememberSaveable { mutableStateOf(false) }
    val scene = settings.scene
    fun update(next: SceneSettings) = change(settings.copy(scene = next))
    Column(Modifier.fillMaxWidth().heightIn(min = panelHeight(small))
        .padding(vertical = if (small) 6.dp else 12.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            FilterChip(!touch, { touch = false }, { Text("Effects") }, shape = CircleShape)
            FilterChip(touch, { touch = true }, { Text("Touch & clock") }, shape = CircleShape)
            TextButton({ update(SceneSettings()) }, enabled = scene != SceneSettings()) { Text("Reset") }
        }
        if (touch) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SwitchTile("Tilt depth", scene.parallax) { update(scene.copy(parallax = it)) }
                SwitchTile("Clock", scene.clock) { update(scene.copy(clock = it)) }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SwitchTile("Ripples", scene.ripple) { update(scene.copy(ripple = it)) }
                SwitchTile("Particles", scene.interactive) { update(scene.copy(interactive = it)) }
            }
            Text("Tilt or tap the preview to try it.", fontSize = 13.sp, color = Soft)
        } else {
            Row(Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (effect in SceneEffect.entries) {
                    val selected = scene.effect == effect
                    FilterChip(selected, { update(scene.copy(effect = effect)) }, { Text(effect.title) },
                        shape = CircleShape, colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent, selectedLabelColor = Cream))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                val enabled = scene.effect != SceneEffect.NONE
                Column(Modifier.weight(1f)) {
                    Text("Intensity  ${scene.intensity}%", fontSize = 13.sp, color = Soft, fontWeight = FontWeight.Bold)
                    Slider(scene.intensity.toFloat(), { update(scene.copy(intensity = it.roundToInt())) },
                        Modifier.semantics { contentDescription = "Effect intensity" },
                        enabled = enabled, valueRange = 0f..100f)
                }
                Column(Modifier.weight(1f)) {
                    Text("Speed  ${speedText(scene.speed)}", fontSize = 13.sp, color = Soft, fontWeight = FontWeight.Bold)
                    Slider(scene.speed, { update(scene.copy(speed = (it * 4).roundToInt() / 4f)) },
                        Modifier.semantics { contentDescription = "Effect speed" },
                        enabled = enabled, valueRange = .25f..2f, steps = 6)
                }
            }
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f)) {
                ActionButton("Cancel", null, primary = false, height = 52) { finish(false) }
            }
            Box(Modifier.weight(1.2f)) {
                ActionButton("Done", R.drawable.ic_check, height = 52) { finish(true) }
            }
        }
    }
}

@Composable
private fun RowScope.SwitchTile(label: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp))
        .background(if (on) Raised else Panel)
        .toggleable(on, role = Role.Switch, onValueChange = change).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Checkbox(on, null)
    }
}
