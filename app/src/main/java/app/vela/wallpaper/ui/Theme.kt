package app.vela.wallpaper.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.wallpaper.R

val Background = Color(0xFF101014)
val Panel = Color(0xFF1D1D24)
val Raised = Color(0xFF292932)
val Accent = Color(0xFFCABAFF)
val Ink = Color(0xFF241A42)
val White = Color(0xFFF7F6FB)
val Soft = Color(0xFFB0AEBD)
val Glass = Color(0x66201B30)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun manrope(weight: FontWeight) = Font(
    R.font.manrope,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val Typeface = FontFamily(
    manrope(FontWeight.Normal), manrope(FontWeight.Medium), manrope(FontWeight.SemiBold),
    manrope(FontWeight.Bold), manrope(FontWeight.ExtraBold),
)

@Composable
fun VelaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Accent, onPrimary = Ink, background = Background, surface = Panel,
            onBackground = White, onSurface = White, onSurfaceVariant = Soft,
            surfaceContainerHighest = Raised, secondary = Accent, onSecondary = Ink,
        ),
    ) {
        ProvideTextStyle(TextStyle(fontFamily = Typeface, fontWeight = FontWeight.Medium, color = White)) {
            content()
        }
    }
}

@Composable
fun Glyph(@DrawableRes icon: Int, description: String? = null, size: Int = 22, tint: Color = White) {
    Icon(painterResource(icon), description, Modifier.size(size.dp), tint = tint)
}

@Composable
fun RoundButton(
    @DrawableRes icon: Int,
    description: String,
    fill: Color = Color.Transparent,
    size: Int = 40,
    iconSize: Int = 22,
    onClick: () -> Unit,
) {
    IconButton(onClick, Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
        Box(Modifier.size(size.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
            Glyph(icon, description, iconSize)
        }
    }
}

@Composable
fun ActionButton(
    label: String,
    @DrawableRes icon: Int,
    primary: Boolean = true,
    enabled: Boolean = true,
    height: Int = 56,
    onClick: () -> Unit,
) {
    val tint = if (primary) Ink else White
    Button(
        onClick, Modifier.fillMaxWidth().height(height.dp), enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (primary) Accent else Color(0xFF24242C),
            contentColor = tint,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        Glyph(icon, size = 22, tint = LocalContentColor.current)
        Spacer(Modifier.width(10.dp))
        Text(label, color = LocalContentColor.current, fontFamily = Typeface, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            letterSpacing = (-0.25).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
