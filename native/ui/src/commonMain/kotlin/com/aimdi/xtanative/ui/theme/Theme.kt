package com.aimdi.xtanative.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aimdi.xtanative.store.settings.DesignAvatarShape
import com.aimdi.xtanative.store.settings.DesignColumnWidth
import com.aimdi.xtanative.store.settings.DesignCorners
import com.aimdi.xtanative.store.settings.DesignDensity
import com.aimdi.xtanative.store.settings.DesignFont

val XBlue = Color(0xFF1D9BF0)

/** The X Look colours the screens are drawn with now, for what a ColorScheme has no name for. */
val LocalXLook = staticCompositionLocalOf { XLook.scheme(XLookTokens.LIGHTS_OUT) }

/** Active visual design choices from Settings › Design, applied live across the app. */
data class DesignStyle(
    val font: DesignFont = DesignFont.SYSTEM,
    val corners: DesignCorners = DesignCorners.ROUNDED,
    val avatarShape: DesignAvatarShape = DesignAvatarShape.CIRCLE,
    val density: DesignDensity = DesignDensity.COMFORTABLE,
    val columnWidth: DesignColumnWidth = DesignColumnWidth.STANDARD,
) {
    val avatarClipShape: Shape
        get() = when (avatarShape) {
            DesignAvatarShape.CIRCLE -> CircleShape
            DesignAvatarShape.SQUIRCLE -> RoundedCornerShape(percent = 28)
            DesignAvatarShape.SQUARE -> RoundedCornerShape(6.dp)
        }

    val postTopPadding: Dp
        get() = when (density) {
            DesignDensity.COMPACT -> 6.dp
            DesignDensity.COMFORTABLE -> 12.dp
            DesignDensity.SPACIOUS -> 16.dp
        }

    val postBottomPadding: Dp
        get() = when (density) {
            DesignDensity.COMPACT -> 8.dp
            DesignDensity.COMFORTABLE -> 12.dp
            DesignDensity.SPACIOUS -> 18.dp
        }

    val cardCorner: Dp
        get() = when (corners) {
            DesignCorners.ROUNDED -> 12.dp
            DesignCorners.PILL -> 18.dp
            DesignCorners.SHARP -> 4.dp
        }
}

val LocalDesignStyle = staticCompositionLocalOf { DesignStyle() }

/**
 * XTA's type scale, which [XtaTheme] gives Material. Every style takes its
 * direction from its text, as a web page's dir="auto" does: an English post
 * in the Arabic app reads left to right with its full stop at its end, an
 * Arabic one in the English app right to left, where a paragraph would
 * otherwise run the app's way whatever its words.
 */
internal val XtaTypography = Typography(
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 16.sp),
).directedByContent()

private fun Typography.directedByContent(): Typography {
    fun TextStyle.byContent() = copy(textDirection = TextDirection.Content)
    return Typography(
        displayLarge = displayLarge.byContent(), displayMedium = displayMedium.byContent(), displaySmall = displaySmall.byContent(),
        headlineLarge = headlineLarge.byContent(), headlineMedium = headlineMedium.byContent(), headlineSmall = headlineSmall.byContent(),
        titleLarge = titleLarge.byContent(), titleMedium = titleMedium.byContent(), titleSmall = titleSmall.byContent(),
        bodyLarge = bodyLarge.byContent(), bodyMedium = bodyMedium.byContent(), bodySmall = bodySmall.byContent(),
        labelLarge = labelLarge.byContent(), labelMedium = labelMedium.byContent(), labelSmall = labelSmall.byContent(),
    )
}

/** XTA's corners: a sheet's and a dialog's top is rounded as the app's own sheets are, not as wide as Material's. */
internal val XtaShapes = Shapes(extraLarge = RoundedCornerShape(20.dp))

internal fun shapesOf(corners: DesignCorners): Shapes = when (corners) {
    DesignCorners.ROUNDED -> XtaShapes
    DesignCorners.PILL -> Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(14.dp),
        medium = RoundedCornerShape(18.dp),
        large = RoundedCornerShape(22.dp),
        extraLarge = RoundedCornerShape(26.dp),
    )
    DesignCorners.SHARP -> Shapes(
        extraSmall = RoundedCornerShape(2.dp),
        small = RoundedCornerShape(4.dp),
        medium = RoundedCornerShape(6.dp),
        large = RoundedCornerShape(8.dp),
        extraLarge = RoundedCornerShape(10.dp),
    )
}

internal fun typographyOf(font: DesignFont): Typography {
    val family = when (font) {
        DesignFont.SYSTEM -> return XtaTypography
        DesignFont.SERIF -> FontFamily.Serif
        DesignFont.MONOSPACE -> FontFamily.Monospace
    }
    fun TextStyle.withFamily() = copy(fontFamily = family)
    return Typography(
        displayLarge = XtaTypography.displayLarge.withFamily(),
        displayMedium = XtaTypography.displayMedium.withFamily(),
        displaySmall = XtaTypography.displaySmall.withFamily(),
        headlineLarge = XtaTypography.headlineLarge.withFamily(),
        headlineMedium = XtaTypography.headlineMedium.withFamily(),
        headlineSmall = XtaTypography.headlineSmall.withFamily(),
        titleLarge = XtaTypography.titleLarge.withFamily(),
        titleMedium = XtaTypography.titleMedium.withFamily(),
        titleSmall = XtaTypography.titleSmall.withFamily(),
        bodyLarge = XtaTypography.bodyLarge.withFamily(),
        bodyMedium = XtaTypography.bodyMedium.withFamily(),
        bodySmall = XtaTypography.bodySmall.withFamily(),
        labelLarge = XtaTypography.labelLarge.withFamily(),
        labelMedium = XtaTypography.labelMedium.withFamily(),
        labelSmall = XtaTypography.labelSmall.withFamily(),
    )
}

/** [scheme] as Material 3 names its colours; nothing is washed with a tonal tint, as in X Look. */
fun colorSchemeOf(scheme: XLookScheme): ColorScheme {
    val t = scheme.tokens
    val base = if (scheme.isLight) lightColorScheme() else darkColorScheme()
    return base.copy(
        primary = Color(scheme.primary),
        onPrimary = Color(scheme.onPrimary),
        primaryContainer = Color(scheme.primaryContainer),
        onPrimaryContainer = Color(t.onBackground),
        secondary = Color(scheme.primary),
        onSecondary = Color(scheme.onPrimary),
        secondaryContainer = Color(scheme.secondaryContainer),
        onSecondaryContainer = Color(t.onBackground),
        tertiary = Color(scheme.primary),
        onTertiary = Color(scheme.onPrimary),
        background = Color(t.background),
        onBackground = Color(t.onBackground),
        surface = Color(t.card),
        onSurface = Color(t.onBackground),
        surfaceVariant = Color(scheme.surfaceContainerHighest),
        onSurfaceVariant = Color(scheme.secondaryText),
        surfaceTint = Color.Transparent,
        surfaceBright = Color(scheme.floating),
        surfaceDim = Color(t.background),
        surfaceContainerLowest = Color(t.background),
        // What a sheet is drawn on: the page's own colour, in every theme.
        surfaceContainerLow = Color(t.background),
        surfaceContainer = Color(scheme.surfaceContainer),
        surfaceContainerHigh = Color(scheme.surfaceContainerHigh),
        surfaceContainerHighest = Color(scheme.surfaceContainerHighest),
        outline = Color(scheme.outline),
        outlineVariant = Color(t.divider),
        error = Color(scheme.error),
        onError = Color(scheme.onError),
        errorContainer = Color(scheme.errorContainer),
        // Behind a sheet or the drawer: the page darkens, in every theme, as behind a dialog (Compose's own black scrim).
        // X's grey-blue wash lightened Lights out's black page, which the reader keeps black on purpose.
        scrim = Color.Black,
        onErrorContainer = Color(scheme.onErrorContainer),
    )
}

/**
 * This colour laid over the opaque [background], then the nearest lighter or
 * darker shade of it that reads there at [minRatio] ([Contrast.ensure]): 4.5:1
 * for text, 3:1 for an icon or large text. For text on a fill the scheme does
 * not pair it with, or dimmed with an alpha: the hue stays, only its lightness moves.
 */
fun Color.readableOn(background: Color, minRatio: Double = 4.5): Color =
    Color(Contrast.ensure(argbOf(compositeOver(background)), argbOf(background), minRatio))

/** The letter or symbol on a mark's opaque [fill] ([Contrast.onMark]): white while it reads there at 3:1, else black. */
fun onMarkColor(fill: Color): Color = Color(Contrast.onMark(argbOf(fill)))

private fun argbOf(color: Color): Long = color.toArgb().toLong() and 0xFFFFFFFFL

/**
 * A switch in the X Look: the on knob white on the accent as X draws it
 * ([XLookScheme.onSwitch]), not Material's onPrimary, which was black on Dim's
 * blue; the off knob and edge in the outline that reads on the page.
 */
@Composable
fun xSwitchColors(): SwitchColors {
    val look = LocalXLook.current
    return SwitchDefaults.colors(
        checkedThumbColor = Color(look.onSwitch),
        uncheckedThumbColor = Color(look.outline),
        uncheckedBorderColor = Color(look.outline),
    )
}

/** The hairline round a card, a quoted post, a chip or a field ([XLookScheme.edge]): seen on the page and on a lit row. */
@Composable
fun edgeColor(): Color = Color(LocalXLook.current.edge)

/** A search field's fill ([XLookScheme.field]): apart from the page in every theme. */
@Composable
fun fieldColor(): Color = Color(LocalXLook.current.field)
