package app.vela.wallpaper.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vela.wallpaper.R

val Background = Color(0xFFF7F8ED)
val Panel = Color(0xFFFCFCF4)
val Raised = Color(0xFFE2ECD9)
val Accent = Color(0xFF2C6446)
val Ink = Color(0xFF1C402F)
val Soft = Color(0xFF536B58)
val Cream = Color(0xFFFFFCED)
val Glass = Color(0xA6193026)
val Hairline = Color(0x302C5438)
val Sunlight = Color(0xFFFFDB83)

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

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
val DisplayFace = FontFamily(
    Font(
        R.font.fraunces, weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(
            FontVariation.weight(675), FontVariation.Setting("opsz", 48f), FontVariation.Setting("SOFT", 60f),
        ),
    ),
)

private val MeadowColors = lightColorScheme(
    primary = Accent, onPrimary = Cream, primaryContainer = Raised, onPrimaryContainer = Ink,
    secondary = Soft, onSecondary = Cream, secondaryContainer = Raised, onSecondaryContainer = Ink,
    tertiary = Color(0xFF925022), onTertiary = Cream,
    background = Background, onBackground = Ink, surface = Panel, onSurface = Ink,
    surfaceVariant = Raised, onSurfaceVariant = Soft, surfaceTint = Accent,
    surfaceContainerLowest = Panel, surfaceContainerLow = Background,
    surfaceContainer = Background, surfaceContainerHigh = Color(0xFFEAF0DE), surfaceContainerHighest = Raised,
    outline = Color(0xFF70856A), outlineVariant = Color(0xFFBDCEB3),
    inverseSurface = Ink, inverseOnSurface = Cream, inversePrimary = Sunlight,
)

@Composable
fun VelaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MeadowColors,
        typography = Typography(
            bodyLarge = TextStyle(fontFamily = Typeface, fontSize = 16.sp, lineHeight = 23.sp),
            bodyMedium = TextStyle(fontFamily = Typeface, fontSize = 14.sp, lineHeight = 20.sp),
            labelLarge = TextStyle(fontFamily = Typeface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
            headlineSmall = TextStyle(fontFamily = DisplayFace, fontWeight = FontWeight.Bold, fontSize = 24.sp),
        ),
    ) {
        ProvideTextStyle(TextStyle(fontFamily = Typeface, fontWeight = FontWeight.Medium, color = Ink)) {
            content()
        }
    }
}

@Composable
fun Glyph(@DrawableRes icon: Int, description: String? = null, size: Int = 22, tint: Color = Ink) {
    Icon(painterResource(icon), description, Modifier.size(size.dp), tint = tint)
}

@Composable
fun RoundButton(
    @DrawableRes icon: Int,
    description: String,
    fill: Color = Color.Transparent,
    size: Int = 40,
    iconSize: Int = 22,
    tint: Color = Ink,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    IconButton(onClick, Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp).pressFeedback(source, .84f),
        interactionSource = source) {
        Box(Modifier.size(size.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
            Swap(icon) { Glyph(it, description, iconSize, tint) }
        }
    }
}

@Composable
fun ActionButton(
    label: String,
    @DrawableRes icon: Int?,
    primary: Boolean = true,
    enabled: Boolean = true,
    height: Int = 56,
    onClick: () -> Unit,
) {
    val tint = when {
        !enabled -> Soft
        primary -> Cream
        else -> Ink
    }
    val fill = if (enabled && primary)
        Modifier.background(Brush.horizontalGradient(listOf(Accent, Color(0xFF1F533B))))
    else Modifier.background(Raised)
    val source = remember { MutableInteractionSource() }
    val press = Modifier.pressFeedback(source, .97f)
    BoxWithConstraints(
        Modifier.fillMaxWidth().heightIn(min = height.dp).then(press).clip(CircleShape)
            .then(fill).clickable(source, ripple(), enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        // Keep decorative leaves clear of long labels, including with large accessibility fonts.
        if (enabled && primary && icon == R.drawable.ic_wallpaper) {
            val labelWidth = 50.dp + 9.dp * label.length * LocalDensity.current.fontScale
            val room = ((maxWidth - labelWidth) / 2).coerceAtMost(76.dp)
            if (room >= 36.dp) {
                val fern = painterResource(R.drawable.fern)
                Image(fern, null, Modifier.align(Alignment.CenterStart).size(room, height.dp))
                Image(fern, null, Modifier.align(Alignment.CenterEnd).size(room, height.dp).scale(-1f, 1f))
            }
        }
        Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Glyph(icon, size = 22, tint = tint)
                Spacer(Modifier.width(10.dp))
            }
            Text(label, color = tint, fontFamily = Typeface, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.35).sp, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun Modifier.selectionFrame(selected: Boolean, radius: Int = 18): Modifier {
    val outer = RoundedCornerShape(radius.dp)
    return clip(outer)
        .border(2.dp, tint(if (selected) Accent else Color.Transparent), outer)
        .padding(4.dp)
        .clip(RoundedCornerShape((radius - 4).dp))
        .background(Raised)
}
