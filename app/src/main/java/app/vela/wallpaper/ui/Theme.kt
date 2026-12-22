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

val Background @Composable get() = MaterialTheme.colorScheme.background
val Panel @Composable get() = MaterialTheme.colorScheme.surface
val Raised @Composable get() = MaterialTheme.colorScheme.primaryContainer
val Ink @Composable get() = MaterialTheme.colorScheme.onBackground
val Soft @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
val Leaf @Composable get() = MaterialTheme.colorScheme.primary
val Hairline @Composable get() = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f)
val Accent = Color(0xFF2C6446)
val Pine = Color(0xFF1C402F)
val Cream = Color(0xFFFFFCED)
val Glass = Color(0xA6193026)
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
    primary = Accent, onPrimary = Cream, primaryContainer = Color(0xFFE2ECD9), onPrimaryContainer = Pine,
    secondary = Color(0xFF536B58), onSecondary = Cream, secondaryContainer = Color(0xFFE2ECD9), onSecondaryContainer = Pine,
    tertiary = Color(0xFF925022), onTertiary = Cream,
    background = Color(0xFFF7F8ED), onBackground = Pine, surface = Color(0xFFFCFCF4), onSurface = Pine,
    surfaceVariant = Color(0xFFE2ECD9), onSurfaceVariant = Color(0xFF536B58), surfaceTint = Accent,
    surfaceContainerLowest = Color(0xFFFCFCF4), surfaceContainerLow = Color(0xFFF7F8ED),
    surfaceContainer = Color(0xFFF7F8ED), surfaceContainerHigh = Color(0xFFEAF0DE), surfaceContainerHighest = Color(0xFFE2ECD9),
    outline = Color(0xFF70856A), outlineVariant = Color(0xFFBDCEB3),
    inverseSurface = Pine, inverseOnSurface = Cream, inversePrimary = Sunlight,
)

private val NightColors = darkColorScheme(
    primary = Color(0xFFA7DAA0), onPrimary = Pine, primaryContainer = Color(0xFF294235), onPrimaryContainer = Cream,
    secondary = Color(0xFFB6D3AB), onSecondary = Pine, secondaryContainer = Color(0xFF395341), onSecondaryContainer = Cream,
    tertiary = Sunlight, onTertiary = Pine, background = Color(0xFF101E19), onBackground = Color(0xFFF1F5E5),
    surface = Color(0xFF172A22), onSurface = Color(0xFFF1F5E5), surfaceVariant = Color(0xFF2B4438),
    onSurfaceVariant = Color(0xFFB9CEBC), surfaceTint = Color(0xFF9BCCA2),
    surfaceContainerLowest = Color(0xFF101E19), surfaceContainerLow = Color(0xFF182D23),
    surfaceContainer = Color(0xFF1F352B), surfaceContainerHigh = Color(0xFF273E33),
    surfaceContainerHighest = Color(0xFF344E40), outline = Color(0xFF98B29B), outlineVariant = Color(0xFF4A6856),
    inverseSurface = Cream, inverseOnSurface = Pine, inversePrimary = Accent,
)

@Composable
fun VelaTheme(dark: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) NightColors else MeadowColors,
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
        .border(2.dp, tint(if (selected) Leaf else Color.Transparent), outer)
        .padding(4.dp)
        .clip(RoundedCornerShape((radius - 4).dp))
        .background(Raised)
}
