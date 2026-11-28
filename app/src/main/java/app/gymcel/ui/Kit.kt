package app.gymcel.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import app.gymcel.R

/** Design tokens of the "Nocturne" palette. */
object C {
    val bgTop = Color(0xFF1C1E2E)
    val bg = Color(0xFF161826)
    val text = Color(0xFFE9E9ED)
    val text2 = Color(0xFFCFD3E5)
    val text3 = Color(0xFFB2B6CA)
    val muted = Color(0xFF9397AB)
    val dim = Color(0xFF75798C)
    val faint = Color(0xFF595D6C)
    val card = Color(0xFF232532)
    val cardHover = Color(0xFF2A2C3A)
    val card2 = Color(0xFF1F2130)
    val line = Color(0xFF3F424D)
    val line2 = Color(0xFF292B31)
    val field = Color(0xFF1A1C29)
    val drawer = Color(0xFF1C1E2B)
    val chip = Color(0xFF1C1E2B)
    val accent = Color(0xFF9184D9)
    val accent2 = Color(0xFFB5ABFC)
    val accent3 = Color(0xFFD2CEFD)
    val accent4 = Color(0xFFE7E5FE)
    val accentDeep = Color(0xFF5D5294)
    val tint = Color(0xFF2B2741)
    val tintPress = Color(0xFF423A6A)
    val track = Color(0xFF796CBF)
    val primaryBg = Color(0xFF1C1D30)
    val scrim = Color(0x9908090F)
    val scrimStrong = Color(0xB308090F)
    /** More than last time / less than last time. */
    val up = Color(0xFFF5A3D3)
    val down = Color(0xFFF07F7F)
    val accentA12 = Color(0x1F9184D9)
    val accentA08 = Color(0x149184D9)
}

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

private val tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

fun ts(
    size: Number,
    color: Color = C.text,
    weight: FontWeight = FontWeight.Normal,
    spacing: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    tnum: Boolean = false,
) = TextStyle(
    fontFamily = Inter,
    fontSize = size.toFloat().sp,
    color = color,
    fontWeight = weight,
    letterSpacing = spacing,
    lineHeight = lineHeight,
    lineHeightStyle = tight,
    fontFeatureSettings = if (tnum) "tnum" else null,
)

val W5 = FontWeight.Medium

/** Small uppercase section label ("TODAY", "EFFORT PER SET", …). */
val Eyebrow = ts(11, C.muted, W5, 0.08.em)

@Composable
fun Ph(@DrawableRes res: Int, size: Dp, color: Color, modifier: Modifier = Modifier) {
    Image(painterResource(res), null, modifier.size(size), colorFilter = ColorFilter.tint(color))
}

/**
 * A pressable surface: background, optional border, pressed colour, no ripple — mirrors the
 * prototype's `style-active` backgrounds.
 */
@Composable
fun Tap(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    bg: Color = Color.Transparent,
    pressed: Color? = null,
    border: BorderStroke? = null,
    label: String? = null,
    enabled: Boolean = true,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val isPressed by src.collectIsPressedAsState()
    Box(
        modifier
            .clip(shape)
            .background(if (isPressed && pressed != null) pressed else bg, shape)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .clickable(src, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/** Tap with a horizontal row of content. */
@Composable
fun TapRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    bg: Color = Color.Transparent,
    pressed: Color? = null,
    border: BorderStroke? = null,
    gap: Dp = 8.dp,
    horizontal: Arrangement.Horizontal = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
    label: String? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable RowScope.() -> Unit,
) {
    Tap(onClick, modifier, shape, bg, pressed, border, label, contentAlignment = contentAlignment) {
        Row(horizontalArrangement = horizontal, verticalAlignment = Alignment.CenterVertically, content = content)
    }
}

val R8 = RoundedCornerShape(8.dp)
val R10 = RoundedCornerShape(10.dp)
val R12 = RoundedCornerShape(12.dp)
val R14 = RoundedCornerShape(14.dp)
val R16 = RoundedCornerShape(16.dp)

fun line(c: Color = C.line) = BorderStroke(1.dp, c)

/** Bottom padding that keeps the design's 34px home-indicator gap but grows with real nav bars. */
@Composable
fun bottomGap(base: Dp = 34.dp): Dp = max(base, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 12.dp)

@Suppress("unused")
fun Modifier.hpad(d: Dp) = padding(horizontal = d)

@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle,
    maxLines: Int = Int.MAX_VALUE,
    ellipsis: Boolean = false,
) {
    androidx.compose.foundation.text.BasicText(
        text, modifier, style, maxLines = maxLines, softWrap = maxLines != 1,
        overflow = if (ellipsis) androidx.compose.ui.text.style.TextOverflow.Ellipsis else androidx.compose.ui.text.style.TextOverflow.Clip,
    )
}

/** Single-line text that shrinks (down to [minSize]) instead of wrapping — for clocks and timers. */
@Composable
fun FitText(text: String, modifier: Modifier = Modifier, style: TextStyle, minSize: Float = 14f) {
    androidx.compose.foundation.text.BasicText(
        text, modifier, style, maxLines = 1, softWrap = false,
        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minSize.sp, style.fontSize, 1.sp),
    )
}

@Composable
fun Text(text: androidx.compose.ui.text.AnnotatedString, modifier: Modifier = Modifier, style: TextStyle, maxLines: Int = Int.MAX_VALUE) {
    androidx.compose.foundation.text.BasicText(text, modifier, style, maxLines = maxLines, softWrap = maxLines != 1)
}
