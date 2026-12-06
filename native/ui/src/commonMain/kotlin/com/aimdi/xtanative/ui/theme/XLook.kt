package com.aimdi.xtanative.ui.theme

import com.aimdi.xtanative.store.settings.DesignPalette
import com.aimdi.xtanative.store.settings.DesignPrefs
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.store.settings.ThemeAccent
import com.aimdi.xtanative.store.settings.ThemeBackground
import com.aimdi.xtanative.store.settings.ThemePrefs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** X Look's colours for one background (x_look_theme.dart), as ARGB. */
data class XLookTokens(
    val accent: Long,
    val background: Long,
    val onBackground: Long,
    val secondary: Long,
    val divider: Long,
    val card: Long,
    val border: Long,
    /**
     * The edge of a control that must be seen: an off switch, an outlined
     * field. [border] is a hairline as faint as [divider]; this one reaches
     * 3:1 on the page (WCAG's non-text contrast).
     */
    val outline: Long = secondary,
) {
    companion object {
        private const val BLUE = 0xFF1D9BF0

        val LIGHT = XLookTokens(BLUE, 0xFFFFFFFF, 0xFF0F1419, 0xFF536471, 0xFFEFF3F4, 0xFFFFFFFF, 0xFFEFF3F4, 0xFF768390)
        val DIM = XLookTokens(BLUE, 0xFF15202B, 0xFFF7F9F9, 0xFF8899A4, 0xFF38444D, 0xFF192734, 0xFF38444D, 0xFF8899A4)
        val LIGHTS_OUT = XLookTokens(BLUE, 0xFF000000, 0xFFE7E9EA, 0xFF71767B, 0xFF2F3336, 0xFF000000, 0xFF2F3336, 0xFF71767B)
    }
}

/** Whether the app follows the system's light or dark, or names one. */
enum class XLookMode { SYSTEM, LIGHT, DARK }

/**
 * Every colour the app is drawn with, derived from [tokens] as XTA's
 * `xLookThemeData` derives its ColorScheme: the accent and the error red are
 * corrected until they read on the page and on floating surfaces.
 */
data class XLookScheme(
    val tokens: XLookTokens,
    val isLight: Boolean,
    val primary: Long,
    val onPrimary: Long,
    val error: Long,
    val onError: Long,
    val errorContainer: Long,
    val onErrorContainer: Long,
    val surfaceContainer: Long,
    val surfaceContainerHigh: Long,
    val surfaceContainerHighest: Long,
    val primaryContainer: Long,
    val secondaryContainer: Long,
    /** Menus, dialogs, sheets: the page lifted a little in Lights out. */
    val floating: Long,
    val inset: Long,
    /** The raw accent as a fill, and what reads on it. */
    val accentFill: Long,
    val onAccentFill: Long,
    /** [XLookTokens.outline], kept at 3:1 on the page and on what floats. */
    val outline: Long,
    /**
     * The fill of a search field or another inset control: apart from the
     * page in every theme, where Light's cards are the page's own white and
     * a field on them vanished.
     */
    val field: Long,
    /**
     * The hairline round a card, a quoted post, a chip or a field: X's
     * [XLookTokens.border], darkened where it does not reach [XLook.EDGE] on
     * the page or [XLook.EDGE_WASHED] on a row the pointer or the keyboard
     * lights. Light's own border was 1.1:1 on white and vanished under a
     * hovered post. Dividers keep [XLookTokens.divider].
     */
    val edge: Long,
    /** An on switch's knob on [primary]: white as X draws it, black where white would not stand out. */
    val onSwitch: Long,
    /** A loading placeholder's block at the darkest of its pulse ([boneHighlight] the other end): seen on the page in every theme. */
    val bone: Long,
    val boneHighlight: Long,
    /**
     * Secondary text (handles, times, subtitles: Material's onSurfaceVariant):
     * [XLookTokens.secondary], lightened or darkened until it reads at 4.5:1
     * on the page and on what floats, and as an icon at 3:1 on a chip's or a
     * disc's fill ([surfaceContainerHighest]). Lights out's own grey was
     * 3.9:1 on a menu.
     */
    val secondaryText: Long,
)

/** The theme the settings ask for (main.dart, x_look_theme.dart). */
object XLook {
    private const val ERROR_RED = 0xFFF4212E
    private const val BLACK = 0xFF000000
    private const val WHITE = 0xFFFFFFFF

    /** WCAG's least contrast for a control's edge or a knob: 3:1. */
    const val NON_TEXT = 3.0

    /** The least contrast of a card's or a field's hairline on the page: X's own light border (#CFD9DE) is about 1.44:1. */
    const val EDGE = 1.4

    /** ... and on a row washed for the pointer or the keyboard, so a quoted post's frame stays under a hovered post. */
    const val EDGE_WASHED = 1.25

    /** The strongest wash a row is lit with but a press, with room to spare ([com.aimdi.xtanative.ui.common.BehindWash.HOVER], a row's [com.aimdi.xtanative.ui.common.RowHighlight.HOVER]). */
    private const val WASH = 0.10

    /** How much of the text colour a search field's fill takes over the page. */
    private const val FIELD = 0.08

    /**
     * The black a panel raised a few dp is washed with: Material's tonal
     * elevation lays the surface tint, which is transparent here, at about
     * 8% (3 dp: a desktop menu, the choice and switcher popovers), so black.
     * With room, for what reads on such a panel ([panelSurface]).
     */
    private const val PANEL_TINT = 0.09

    /**
     * How much of the text colour a loading placeholder's blocks take, at
     * either end of their pulse: the page's own containers were as light as
     * Light's page (and Dim's), so the blocks faded out and loading looked
     * like a blank page.
     */
    private const val BONE = 0.14
    private const val BONE_HIGHLIGHT = 0.08

    /**
     * The colour [accent] stands for: its own, or for [ThemeAccent.SYSTEM] the
     * desktop's accent ([systemAccent], opaque ARGB), and X's blue where the
     * desktop gives none.
     */
    fun accentArgb(accent: ThemeAccent, systemAccent: Long? = null): Long =
        if (accent == ThemeAccent.SYSTEM) systemAccent ?: accent.argb else accent.argb

    /**
     * The colours [accent]'s disc in the picker is painted with: its own one;
     * for [ThemeAccent.SYSTEM] where the desktop gives no accent
     * ([systemAccent] null), each of X's own accents round the disc, so it is
     * not taken for Blue, the colour it then stands for.
     */
    fun accentSwatch(accent: ThemeAccent, systemAccent: Long? = null): List<Long> =
        if (accent == ThemeAccent.SYSTEM && systemAccent == null) ThemeAccent.entries.filter { it != ThemeAccent.SYSTEM }.map { it.argb }
        else listOf(accentArgb(accent, systemAccent))

    /**
     * [accentSwatch] as the app paints that accent on [tokens]' page: each
     * colour made [readable] there, so Light's yellow shows the olive its
     * links, tabs and switches get, not the yellow they cannot use on white.
     */
    fun accentSwatch(accent: ThemeAccent, systemAccent: Long?, tokens: XLookTokens): List<Long> =
        accentSwatch(accent, systemAccent).map { readable(it, tokens) }

    /** [accent] where the app uses it as text and controls on [tokens]' page: darkened or lightened until it reads on the page and on what floats over it. */
    fun readable(accent: Long, tokens: XLookTokens): Long = onEverySurface(accent, tokens)

    /** [ink] moved until it reads at 4.5:1 on the page, on what floats ([floatingSurface]) and on a raised panel ([panelSurface]). */
    private fun onEverySurface(ink: Long, tokens: XLookTokens): Long =
        listOf(tokens.background, floatingSurface(tokens), panelSurface(tokens)).fold(ink) { shade, surface -> Contrast.ensure(shade, surface) }

    /**
     * The accents a picker offers: all of them where the system has an accent
     * of its own ([system]: the desktop, whose settings portal gives one, and
     * Android 12 and later, from the wallpaper); elsewhere System only while
     * it is the [selected] one (a backup from such a device), as it would be
     * X's blue.
     */
    fun offeredAccents(system: Boolean, selected: ThemeAccent): List<ThemeAccent> =
        ThemeAccent.entries.filter { system || it != ThemeAccent.SYSTEM || it == selected }

    /** Tokens for a concrete background, tinted with [accent]; System and Lights out resolve here to Lights out. */
    fun tokensFor(background: ThemeBackground, accent: ThemeAccent, systemAccent: Long? = null): XLookTokens {
        val base = when (background) {
            ThemeBackground.LIGHT -> XLookTokens.LIGHT
            ThemeBackground.DIM -> XLookTokens.DIM
            ThemeBackground.SYSTEM, ThemeBackground.LIGHTS_OUT -> XLookTokens.LIGHTS_OUT
        }
        return base.copy(accent = accentArgb(accent, systemAccent))
    }

    /** The dark half: System darkens to Lights out, the cheapest on an OLED panel; Dim is a deliberate choice. */
    fun darkTokensFor(background: ThemeBackground, accent: ThemeAccent, systemAccent: Long? = null): XLookTokens =
        tokensFor(if (background == ThemeBackground.DIM) ThemeBackground.DIM else ThemeBackground.LIGHTS_OUT, accent, systemAccent)

    /** Only System defers to the device; every other background names a brightness. */
    fun modeFor(background: ThemeBackground): XLookMode = when (background) {
        ThemeBackground.SYSTEM -> XLookMode.SYSTEM
        ThemeBackground.LIGHT -> XLookMode.LIGHT
        ThemeBackground.DIM, ThemeBackground.LIGHTS_OUT -> XLookMode.DARK
    }

    /** The tokens in force for [settings] while the system is dark or not, with the desktop's accent where it gives one. */
    fun tokens(settings: Settings, systemDark: Boolean, systemAccent: Long? = null): XLookTokens {
        val background = settings[ThemePrefs.background]
        val accent = settings[ThemePrefs.accent]
        val dark = when (modeFor(background)) {
            XLookMode.SYSTEM -> systemDark
            XLookMode.LIGHT -> false
            XLookMode.DARK -> true
        }
        val base = if (dark) darkTokensFor(background, accent, systemAccent) else tokensFor(ThemeBackground.LIGHT, accent, systemAccent)
        val palette = settings[DesignPrefs.palette]
        val styled = applyPalette(base, palette, isLight = !dark, isLightsOut = isLightsOut(base))
        val customAccent = DesignPrefs.parseHexColor(settings[DesignPrefs.customAccent])
        return if (customAccent != null) styled.copy(accent = customAccent) else styled
    }

    /** Applies an optional surface [palette] while preserving Lights out's pure black OLED background and the active accent. */
    fun applyPalette(base: XLookTokens, palette: DesignPalette, isLight: Boolean, isLightsOut: Boolean): XLookTokens {
        if (palette == DesignPalette.DEFAULT) return base
        val mapped = when (palette) {
            DesignPalette.DEFAULT -> base
            DesignPalette.SEPIA -> when {
                isLight -> XLookTokens(base.accent, 0xFFFAF6EE, 0xFF2A241E, 0xFF6B5E50, 0xFFE8E0D0, 0xFFFAF6EE, 0xFFDFD5C2, 0xFF7E7060)
                isLightsOut -> XLookTokens(base.accent, 0xFF000000, 0xFFF1EAE0, 0xFF998D80, 0xFF2F2923, 0xFF000000, 0xFF2F2923, 0xFF998D80)
                else -> XLookTokens(base.accent, 0xFF1F1A15, 0xFFF3ECE2, 0xFFA99B8C, 0xFF3A3128, 0xFF26201A, 0xFF3A3128, 0xFFA99B8C)
            }
            DesignPalette.SLATE -> when {
                isLight -> XLookTokens(base.accent, 0xFFF4F7FA, 0xFF0F172A, 0xFF475569, 0xFFE2E8F0, 0xFFFFFFFF, 0xFFCBD5E1, 0xFF64748B)
                isLightsOut -> XLookTokens(base.accent, 0xFF000000, 0xFFE2E8F0, 0xFF8A99AD, 0xFF232B38, 0xFF000000, 0xFF232B38, 0xFF8A99AD)
                else -> XLookTokens(base.accent, 0xFF0F172A, 0xFFF1F5F9, 0xFF94A3B8, 0xFF1E293B, 0xFF1E293B, 0xFF334155, 0xFF94A3B8)
            }
            DesignPalette.FOREST -> when {
                isLight -> XLookTokens(base.accent, 0xFFF3F7F4, 0xFF122118, 0xFF466152, 0xFFDDE8E0, 0xFFFFFFFF, 0xFFC9DCD0, 0xFF567363)
                isLightsOut -> XLookTokens(base.accent, 0xFF000000, 0xFFE4EFE7, 0xFF829B8C, 0xFF1E2D24, 0xFF000000, 0xFF1E2D24, 0xFF829B8C)
                else -> XLookTokens(base.accent, 0xFF0E1A14, 0xFFE6F2EA, 0xFF88A896, 0xFF20362B, 0xFF15251D, 0xFF243D30, 0xFF88A896)
            }
            DesignPalette.ROSE -> when {
                isLight -> XLookTokens(base.accent, 0xFFFDF6F8, 0xFF26131A, 0xFF704C59, 0xFFF0DFE5, 0xFFFFFFFF, 0xFFE4CCD4, 0xFF845D6B)
                isLightsOut -> XLookTokens(base.accent, 0xFF000000, 0xFFF2E7EC, 0xFF9F8490, 0xFF302028, 0xFF000000, 0xFF302028, 0xFF9F8490)
                else -> XLookTokens(base.accent, 0xFF1B1117, 0xFFF6EBF0, 0xFFB291A0, 0xFF38232E, 0xFF24171F, 0xFF3C2632, 0xFFB291A0)
            }
            DesignPalette.NORD -> when {
                isLight -> XLookTokens(base.accent, 0xFFECEFF4, 0xFF2E3440, 0xFF4C566A, 0xFFD8DEE9, 0xFFF8F9FB, 0xFFCBD2DF, 0xFF5E6B80)
                isLightsOut -> XLookTokens(base.accent, 0xFF000000, 0xFFE5E9F0, 0xFF8E99AB, 0xFF2B303B, 0xFF000000, 0xFF2B303B, 0xFF8E99AB)
                else -> XLookTokens(base.accent, 0xFF2E3440, 0xFFECEFF4, 0xFF9AA5B8, 0xFF434C5E, 0xFF3B4252, 0xFF4C566A, 0xFF9AA5B8)
            }
        }
        return mapped
    }

    /** Preview pair (light background, dark dim background) for a surface palette tile. */
    fun palettePreview(palette: DesignPalette): Pair<Long, Long> {
        val light = applyPalette(XLookTokens.LIGHT, palette, isLight = true, isLightsOut = false)
        val dark = applyPalette(XLookTokens.DIM, palette, isLight = false, isLightsOut = false)
        return light.background to dark.background
    }

    /**
     * [tokens] for a desktop that asks for higher contrast (its settings
     * portal's contrast): secondary text (handles, times, subtitles) at 7:1 on
     * the page, WCAG's enhanced contrast; dividers at 3:1, so every row's
     * edge is seen; a control's edge at 4.5:1. The page, the text, the accent
     * and [XLookTokens.border] stay the reader's: the border is also the fill
     * of chips and icons' discs, which would turn grey.
     */
    fun highContrast(tokens: XLookTokens): XLookTokens = tokens.copy(
        secondary = Contrast.ensure(tokens.secondary, tokens.background, ENHANCED),
        divider = Contrast.ensure(tokens.divider, tokens.background, NON_TEXT),
        outline = Contrast.ensure(tokens.outline, tokens.background, 4.5),
    )

    /** WCAG's enhanced contrast for text (AAA): 7:1. */
    const val ENHANCED = 7.0

    fun isLightsOut(tokens: XLookTokens): Boolean = tokens.background == BLACK && tokens.card == BLACK

    /** The quiet fill of an inset control: six percent above the page where cards are the page. */
    fun insetSurface(tokens: XLookTokens): Long =
        if (tokens.card == tokens.background) Contrast.alphaBlend(Contrast.withAlpha(tokens.onBackground, 0.06), tokens.card) else tokens.card

    /** What floats above the page: ten percent lifted where cards are the page. */
    /**
     * A card raised by Material's tonal elevation ([PANEL_TINT]): a desktop
     * menu's panel and the popovers on Light's palettes, where it is the
     * card darkened; Slate's accent was 4.0:1 there.
     */
    fun panelSurface(tokens: XLookTokens): Long = Contrast.alphaBlend(Contrast.withAlpha(BLACK, PANEL_TINT), tokens.card)

    fun floatingSurface(tokens: XLookTokens): Long =
        if (tokens.card == tokens.background) Contrast.alphaBlend(Contrast.withAlpha(tokens.onBackground, 0.10), tokens.card) else tokens.card

    fun scheme(tokens: XLookTokens): XLookScheme {
        val floating = floatingSurface(tokens)
        val inset = insetSurface(tokens)
        val lightsOut = isLightsOut(tokens)
        val readableAccent = readable(tokens.accent, tokens)
        val error = onEverySurface(ERROR_RED, tokens)
        val errorContainer = Contrast.alphaBlend(Contrast.withAlpha(error, 0.14), tokens.background)
        val field = Contrast.alphaBlend(Contrast.withAlpha(tokens.onBackground, FIELD), tokens.background)
        val washed = Contrast.alphaBlend(Contrast.withAlpha(tokens.onBackground, WASH), tokens.background)
        val chip = if (lightsOut) floating else tokens.border
        return XLookScheme(
            tokens = tokens,
            isLight = Contrast.luminance(tokens.background) > 0.5,
            primary = readableAccent,
            onPrimary = Contrast.foreground(readableAccent),
            error = error,
            onError = Contrast.foreground(error),
            errorContainer = errorContainer,
            onErrorContainer = Contrast.ensure(error, errorContainer),
            surfaceContainer = if (lightsOut) inset else tokens.card,
            // A raised control's fill: the field's where cards are the page (Light, Lights out), so it reads on it.
            surfaceContainerHigh = if (tokens.card == tokens.background) field else tokens.card,
            surfaceContainerHighest = chip,
            primaryContainer = Contrast.alphaBlend(Contrast.withAlpha(tokens.accent, 0.14), tokens.card),
            secondaryContainer = Contrast.alphaBlend(Contrast.withAlpha(tokens.onBackground, 0.08), tokens.background),
            floating = floating,
            inset = inset,
            accentFill = tokens.accent,
            onAccentFill = Contrast.foreground(tokens.accent),
            outline = Contrast.ensure(Contrast.ensure(tokens.outline, tokens.background, NON_TEXT), floating, NON_TEXT),
            field = field,
            edge = Contrast.ensure(Contrast.ensure(tokens.border, tokens.background, EDGE), washed, EDGE_WASHED),
            onSwitch = if (Contrast.ratio(WHITE, readableAccent) >= NON_TEXT) WHITE else BLACK,
            bone = Contrast.alphaBlend(Contrast.withAlpha(tokens.onBackground, BONE), tokens.background),
            boneHighlight = Contrast.alphaBlend(Contrast.withAlpha(tokens.onBackground, BONE_HIGHLIGHT), tokens.background),
            secondaryText = Contrast.ensure(onEverySurface(tokens.secondary, tokens), chip, NON_TEXT),
        )
    }

    /** The swatch a background shows in the picker: System is drawn half Light, half Lights out. */
    fun swatch(background: ThemeBackground): Long? = when (background) {
        ThemeBackground.SYSTEM -> null
        ThemeBackground.LIGHT -> WHITE
        ThemeBackground.DIM -> XLookTokens.DIM.background
        ThemeBackground.LIGHTS_OUT -> BLACK
    }
}

/** WCAG contrast on ARGB colours, as XTA's contrast.dart computes it. */
object Contrast {
    fun alpha(argb: Long): Int = ((argb shr 24) and 0xFF).toInt()

    fun red(argb: Long): Int = ((argb shr 16) and 0xFF).toInt()

    fun green(argb: Long): Int = ((argb shr 8) and 0xFF).toInt()

    fun blue(argb: Long): Int = (argb and 0xFF).toInt()

    fun argb(a: Int, r: Int, g: Int, b: Int): Long =
        (a.coerceIn(0, 255).toLong() shl 24) or (r.coerceIn(0, 255).toLong() shl 16) or (g.coerceIn(0, 255).toLong() shl 8) or b.coerceIn(0, 255).toLong()

    /** WCAG 2.1 relative luminance. */
    fun luminance(argb: Long): Double {
        fun channel(value: Int): Double {
            val v = value / 255.0
            return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(red(argb)) + 0.7152 * channel(green(argb)) + 0.0722 * channel(blue(argb))
    }

    fun ratio(a: Long, b: Long): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** [foreground], or the nearest lighter or darker shade of it that reaches [minRatio] on [background]. */
    fun ensure(foreground: Long, background: Long, minRatio: Double = 4.5): Long {
        if (ratio(foreground, background) >= minRatio) return foreground
        val target = if (luminance(background) > 0.18) 0xFF000000 else 0xFFFFFFFF
        for (step in 1..20) {
            val candidate = lerp(foreground, target, step / 20.0)
            if (ratio(candidate, background) >= minRatio) return candidate
        }
        return target
    }

    /**
     * White on [fill] while it stands out there at [minRatio], else black:
     * the letter or symbol of a mark (a fallback avatar, a group's disc),
     * bold and large or a graphic, so 3:1. X's white stays on its blue; a
     * yellow or a green takes black, where white was 1.4:1.
     */
    fun onMark(fill: Long, minRatio: Double = XLook.NON_TEXT): Long = if (ratio(0xFFFFFFFF, fill) >= minRatio) 0xFFFFFFFF else 0xFF000000

    /** Black or white, whichever reads better on [background]. */
    fun foreground(background: Long): Long =
        if (ratio(0xFF000000, background) >= ratio(0xFFFFFFFF, background)) 0xFF000000 else 0xFFFFFFFF

    fun lerp(a: Long, b: Long, t: Double): Long {
        fun mix(x: Int, y: Int) = (x + (y - x) * t).roundToInt()
        return argb(mix(alpha(a), alpha(b)), mix(red(a), red(b)), mix(green(a), green(b)), mix(blue(a), blue(b)))
    }

    fun withAlpha(argb: Long, alpha: Double): Long = (argb and 0xFFFFFF) or ((alpha * 255).roundToInt().coerceIn(0, 255).toLong() shl 24)

    /** [foreground] laid over [background], as Flutter's Color.alphaBlend lays it. */
    fun alphaBlend(foreground: Long, background: Long): Long {
        val a = alpha(foreground)
        if (a == 0) return background
        val inverse = 255 - a
        val back = alpha(background)
        if (back == 255) {
            return argb(
                255,
                (a * red(foreground) + inverse * red(background)) / 255,
                (a * green(foreground) + inverse * green(background)) / 255,
                (a * blue(foreground) + inverse * blue(background)) / 255,
            )
        }
        val backAlpha = back * inverse / 255
        val out = a + backAlpha
        return argb(
            out,
            (red(foreground) * a + red(background) * backAlpha) / out,
            (green(foreground) * a + green(background) * backAlpha) / out,
            (blue(foreground) * a + blue(background) * backAlpha) / out,
        )
    }
}
