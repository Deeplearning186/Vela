package app.vela.wallpaper.ui

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect

internal val LocalMotion = compositionLocalOf { true }

@Composable
internal fun EditorMotion(enabled: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    fun allowed() = ValueAnimator.areAnimatorsEnabled() && power?.isPowerSaveMode != true
    var animate by remember(context) { mutableStateOf(allowed()) }
    LifecycleResumeEffect(context) {
        animate = allowed()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) { animate = allowed() }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        onPauseOrDispose {
            context.unregisterReceiver(receiver)
            animate = false
        }
    }
    CompositionLocalProvider(LocalMotion provides (enabled && animate), content = content)
}

// Read the interpolated scale on the graphics layer, keeping layout and hit targets steady.
@Composable
internal fun Modifier.pressFeedback(source: MutableInteractionSource, depth: Float = .94f): Modifier {
    if (!LocalMotion.current) return this
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) depth else 1f,
        animationSpec = spring(dampingRatio = .68f, stiffness = 720f), label = "Press")
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scaleX
    }
}

@Composable
internal fun tint(target: Color): Color {
    if (!LocalMotion.current) return target
    return animateColorAsState(target, tween(170), label = "Selection color").value
}

@Composable
internal fun <T> Swap(value: T, content: @Composable (T) -> Unit) {
    if (!LocalMotion.current) {
        content(value)
        return
    }
    AnimatedContent(value, contentAlignment = Alignment.Center, transitionSpec = {
        (fadeIn(tween(130, 45)) + scaleIn(tween(200, 25), .78f)) togetherWith
            (fadeOut(tween(90)) + scaleOut(tween(110), .84f))
    }, label = "Control change") { content(it) }
}

@Composable
internal fun Reveal(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val motion = LocalMotion.current
    AnimatedVisibility(
        visible = visible, modifier = modifier,
        enter = if (motion) fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 12 } else EnterTransition.None,
        exit = if (motion) fadeOut(tween(145)) else ExitTransition.None,
    ) { content() }
}
