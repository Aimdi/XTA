package com.aimdi.xtanative.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.toArgb
import com.aimdi.xtanative.store.settings.DesignPalette
import com.aimdi.xtanative.store.settings.DesignPrefs
import com.aimdi.xtanative.store.settings.Settings
import com.aimdi.xtanative.store.settings.ThemeAccent
import com.aimdi.xtanative.store.settings.ThemeBackground
import com.aimdi.xtanative.store.settings.ThemePrefs
import com.aimdi.xtanative.ui.feed.ProvenanceColors
import com.aimdi.xtanative.ui.home.Monogram
import com.aimdi.xtanative.ui.plugins.LIVE_GREEN
import com.aimdi.xtanative.ui.post.AuthorLineLayout
import com.aimdi.xtanative.ui.post.BADGE_BLUE
import com.aimdi.xtanative.ui.post.BADGE_GOLD
import com.aimdi.xtanative.ui.post.BADGE_GREY
import com.aimdi.xtanative.ui.post.badgeFill
import com.aimdi.xtanative.ui.post.menuPanel
import com.aimdi.xtanative.ui.subscriptions.GroupLook
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * WCAG 2.x contrast of the colour pairs the screens draw, in every look the
 * app offers: each background (System light and dark, Light, Dim, Lights
 * out), each surface palette, each accent (X's six, the desktop's own and a
 * reader's hex), with and without higher contrast, each built as [XtaTheme]
 * builds it. Body text reads at 4.5:1; large text, icons and a control's
 * edge at 3:1. Disabled text (Material's onSurface at 38%) is exempt, as
 * WCAG exempts an inactive control, and is not checked; so are pictures,
 * the intro's drawings and a network's logo inside its own brand fill.
 */
class ContrastTest {
    private class Look(val name: String, val colors: ColorScheme)

    /** A pair the screens draw: [fg] on [bg], which must reach [least]. */
    private class Pair(val name: String, val least: Double, val fg: (ColorScheme) -> Color, val bg: (ColorScheme) -> Color)

    private val looks: List<Look> = buildList {
        val pages = listOf(ThemeBackground.SYSTEM to false, ThemeBackground.SYSTEM to true, ThemeBackground.LIGHT to false, ThemeBackground.DIM to true, ThemeBackground.LIGHTS_OUT to true)
        // The desktop's accent (GNOME's yellow, blue and slate), and hexes a reader may type: white, black, pure yellow, mid grey.
        val desktopAccents = listOf(0xFFE5A50AL, 0xFF3584E4L, 0xFF6F8396L)
        val customAccents = listOf("#FFFFFF", "#000000", "#FFFF00", "#808080")
        for ((background, systemDark) in pages) for (palette in DesignPalette.entries) for (high in listOf(false, true)) {
            val base = Settings().with(ThemePrefs.background, background).with(DesignPrefs.palette, palette)
            val accents = ThemeAccent.entries.map { "$it" to (base.with(ThemePrefs.accent, it) to null) } +
                desktopAccents.map { "system #%06X".format(it and 0xFFFFFF) to (base.with(ThemePrefs.accent, ThemeAccent.SYSTEM) to it) } +
                customAccents.map { "custom $it" to (base.with(DesignPrefs.customAccent, it) to null) }
            for ((accentName, chosen) in accents) {
                val (settings, systemAccent) = chosen
                val tokens = XLook.tokens(settings, systemDark, systemAccent).let { if (high) XLook.highContrast(it) else it }
                val name = "$background${if (background == ThemeBackground.SYSTEM) (if (systemDark) " dark" else " light") else ""} / $palette / $accentName${if (high) " / high contrast" else ""}"
                add(Look(name, colorSchemeOf(XLook.scheme(tokens))))
            }
        }
    }

    private fun failures(pairs: List<Pair>): List<String> = looks.flatMap { look ->
        pairs.mapNotNull { pair ->
            val ratio = ratio(pair.fg(look.colors), pair.bg(look.colors))
            if (ratio >= pair.least) null else "${look.name}: ${pair.name} %.2f < %.1f".format(ratio, pair.least)
        }
    }

    private fun assertNoFailures(pairs: List<Pair>) {
        val failed = failures(pairs)
        assertTrue(failed.isEmpty(), "${failed.size} pairs short of WCAG:\n" + failed.take(40).joinToString("\n"))
    }

    @Test
    fun everyLookIsBuilt() {
        // 5 pages × 6 palettes × 2 contrasts × 14 accents: no look is left out by a filter above.
        assertEquals(5 * DesignPalette.entries.size * 2 * (ThemeAccent.entries.size + 7), looks.size)
    }

    @Test
    fun bodyTextReadsOnEverySurfaceItIsDrawnOn() {
        val surfaces: List<kotlin.Pair<String, (ColorScheme) -> Color>> = listOf(
            "background" to { it.background },
            "surface" to { it.surface },
            "surfaceContainerLowest" to { it.surfaceContainerLowest },
            "surfaceContainerLow (sheets)" to { it.surfaceContainerLow },
            "surfaceContainer (menus, bars)" to { it.surfaceContainer },
            "surfaceContainerHigh (dialogs, pills, code)" to { it.surfaceContainerHigh },
            "surfaceBright (what floats)" to { it.surfaceBright },
            "menu panel" to { it.menuPanel() },
        )
        val inks: List<kotlin.Pair<String, (ColorScheme) -> Color>> = listOf(
            "onSurface" to { it.onSurface },
            "onSurfaceVariant (handles, times)" to { it.onSurfaceVariant },
            "primary (links, tags, text buttons)" to { it.primary },
            "error" to { it.error },
        )
        assertNoFailures(
            surfaces.flatMap { (surface, bg) -> inks.map { (ink, fg) -> Pair("$ink on $surface", TEXT, fg, bg) } } +
                Pair("onBackground on background", TEXT, { it.onBackground }, { it.background }),
        )
    }

    @Test
    fun textOnAFillReadsOnIt() = assertNoFailures(
        listOf(
            Pair("onPrimary on primary (new posts pill, buttons)", TEXT, { it.onPrimary }, { it.primary }),
            Pair("onError on error", TEXT, { it.onError }, { it.error }),
            Pair("onErrorContainer on errorContainer", TEXT, { it.onErrorContainer }, { it.errorContainer }),
            Pair("onPrimaryContainer on primaryContainer", TEXT, { it.onPrimaryContainer }, { it.primaryContainer }),
            Pair("onSecondaryContainer on secondaryContainer (Grok's question)", TEXT, { it.onSecondaryContainer }, { it.secondaryContainer }),
            Pair("onSurface on secondaryContainer", TEXT, { it.onSurface }, { it.secondaryContainer }),
            Pair("onSurface on surfaceContainerHighest (swipe preview, source letter)", TEXT, { it.onSurface }, { it.surfaceContainerHighest }),
            Pair("onTertiary on tertiary (found text)", TEXT, { it.onTertiary }, { it.tertiary }),
            Pair("onTertiaryContainer on tertiaryContainer (found text)", TEXT, { it.onTertiaryContainer }, { it.tertiaryContainer }),
            Pair("inverseOnSurface on inverseSurface (notices)", TEXT, { it.inverseOnSurface }, { it.inverseSurface }),
            Pair("inversePrimary on inverseSurface (a notice's action)", TEXT, { it.inversePrimary }, { it.inverseSurface }),
            Pair("onSurface at 85% on the menu panel (reply order)", TEXT, { it.onSurface.copy(alpha = 0.85f).compositeOver(it.menuPanel()) }, { it.menuPanel() }),
        ),
    )

    @Test
    fun textTheScreensMoveUntilItReads() = assertNoFailures(
        listOf(
            Pair("the offline bar's text on surfaceVariant", TEXT, { it.onSurfaceVariant.readableOn(it.surfaceVariant) }, { it.surfaceVariant }),
            Pair("a Fediverse handle's dimmed instance on the page", TEXT, { AuthorLineLayout.instanceColor(it.onSurfaceVariant, it.background) }, { it.background }),
            Pair("primary on primaryContainer (design preview)", TEXT, { it.primary.readableOn(it.primaryContainer) }, { it.primaryContainer }),
            Pair("\"Tap to show\" on its tile", TEXT, { it.onSurfaceVariant.readableOn(mediaTile(it)) }, { mediaTile(it) }),
            Pair("the link bar's counts on its tint", TEXT, { it.onSurface }, { linkBar(it) }),
        ),
    )

    @Test
    fun iconsAndEdgesStandOut() = assertNoFailures(
        listOf(
            Pair("outline on background (control edges, empty-state icons)", NON_TEXT, { it.outline }, { it.background }),
            Pair("outline on surface", NON_TEXT, { it.outline }, { it.surface }),
            Pair("outline on surfaceBright (a dialog's field)", NON_TEXT, { it.outline }, { it.surfaceBright }),
            Pair("onSurfaceVariant on surfaceVariant (icon discs)", NON_TEXT, { it.onSurfaceVariant }, { it.surfaceVariant }),
            Pair("onSurfaceVariant on surfaceContainerHighest (folder disc)", NON_TEXT, { it.onSurfaceVariant }, { it.surfaceContainerHighest }),
            Pair("onSurfaceVariant on the link bar's tint", NON_TEXT, { it.onSurfaceVariant }, { linkBar(it) }),
            Pair("a live feed's dot on the page", NON_TEXT, { LIVE_GREEN.readableOn(it.background, NON_TEXT) }, { it.background }),
            Pair("X's blue badge on the page", NON_TEXT, { badge(BADGE_BLUE, it) }, { it.background }),
            Pair("an organisation's gold badge on the page", NON_TEXT, { badge(BADGE_GOLD, it) }, { it.background }),
            Pair("a government's grey badge on the page", NON_TEXT, { badge(BADGE_GREY, it) }, { it.background }),
        ),
    )

    @Test
    fun pluginsChromeAndMarksReadOnEveryPage() {
        val pairs = BRANDS.flatMap { brand ->
            val name = "#%06X".format(brand.toLong() and 0xFFFFFF)
            listOf(
                // pluginAccent: a plugin's tabs, underline and title text.
                Pair("plugin accent $name on the page", TEXT, { Color(ProvenanceColors.readable(ProvenanceColors.brandOn(brand, it.background.isDark()), it.background.toArgb())) }, { it.background }),
                Pair("plugin mark $name on the page", NON_TEXT, { Color(ProvenanceColors.mark(brand, it.background.toArgb())) }, { it.background }),
                Pair("plugin mark $name on its store tile", NON_TEXT, { Color(ProvenanceColors.mark(brand, storeTile(brand, it).toArgb())) }, { storeTile(brand, it) }),
            )
        }
        assertNoFailures(pairs)
    }

    @Test
    fun aMarksLetterReadsOnEveryColourAMarkIsGiven() {
        val fallbackHues = (0 until 360 step 5).map { GroupLook.hsl(it.toDouble(), 0.45, 0.55) }
        val groupColours = GroupLook.COLOR_CHOICES + GroupLook.FACE_COLORS + fallbackHues
        val short = Monogram.palette.mapNotNull { fill ->
            val ratio = Contrast.ratio(Contrast.onMark(fill), fill)
            if (ratio >= NON_TEXT) null else "monogram #%06X %.2f".format(fill and 0xFFFFFF, ratio)
        } + groupColours.mapNotNull { fill ->
            val ink = onGroupColor(fill)
            val ratio = Contrast.ratio(ink, fill)
            if (ratio >= NON_TEXT) null else "group #%06X %.2f".format(fill and 0xFFFFFF, ratio)
        }
        assertTrue(short.isEmpty(), short.joinToString("\n"))
        // X's blue keeps its white letter.
        assertEquals(0xFFFFFFFF, Contrast.onMark(0xFF1D9BF0))
        assertTrue(GroupLook.takesWhite(0xFF1D9BF0))
    }

    @Test
    fun theDefaultLooksKeepTheirOwnColoursWhereTheyAlreadyRead() {
        // Only what fell short moves: Light's and Dim's greys stay X's own; Lights out's lifts from #71767B, 3.9:1 on a menu.
        assertEquals(XLookTokens.LIGHT.secondary, XLook.scheme(XLookTokens.LIGHT).secondaryText)
        assertEquals(XLookTokens.DIM.secondary, XLook.scheme(XLookTokens.DIM).secondaryText)
        assertTrue(Contrast.luminance(XLook.scheme(XLookTokens.LIGHTS_OUT).secondaryText) > Contrast.luminance(XLookTokens.LIGHTS_OUT.secondary))
        assertEquals(BADGE_BLUE, badgeFill(BADGE_BLUE, 0xFFFFFFFF), "X's blue badge already stands out on white")
        assertEquals(BADGE_GOLD, badgeFill(BADGE_GOLD, 0xFF000000), "a dark page keeps X's gold")
    }

    private fun ratio(fg: Color, bg: Color): Double = Contrast.ratio(argb(fg.compositeOver(bg)), argb(bg))

    private fun argb(color: Color): Long = color.toArgb().toLong() and 0xFFFFFFFFL

    private fun Color.isDark(): Boolean = Contrast.luminance(argb(this)) < 0.5

    private fun badge(fill: Long, colors: ColorScheme): Color = Color(badgeFill(fill, argb(colors.background)))

    private fun onGroupColor(fill: Long): Long = if (GroupLook.takesWhite(fill)) 0xFFFFFFFF else Contrast.alphaBlend(Contrast.withAlpha(0xFF000000, 0.87), fill)

    /** ShowMediaTile's fill: the grey at 12% over the surface. */
    private fun mediaTile(colors: ColorScheme): Color = colors.onSurfaceVariant.copy(alpha = 0.12f).compositeOver(colors.surface)

    /** The link bar's fill: the accent at 6% over the surface. */
    private fun linkBar(colors: ColorScheme): Color = colors.primary.copy(alpha = 0.06f).compositeOver(colors.surface)

    /** The plugin store's tile: the brand, as a dark page shows it, at 22% (dark) or 14% (light) over the page. */
    private fun storeTile(brand: Int, colors: ColorScheme): Color {
        val dark = colors.background.isDark()
        return Color(ProvenanceColors.brandOn(brand, dark)).copy(alpha = if (dark) 0.22f else 0.14f).compositeOver(colors.background)
    }

    private companion object {
        const val TEXT = 4.5
        const val NON_TEXT = XLook.NON_TEXT

        /** The brand colours the published plugins declare (each plugin's brandColor), and X's own blue. */
        val BRANDS: List<Int> = listOf(
            0xFFFE2C55, 0xFFFF6600, 0xFF5C6BC0, 0xFF4250AF, 0xFF6364FF, 0xFF0E7C86, 0xFFEE802F, 0xFFFF6719, 0xFF0096FA,
            0xFF00C805, 0xFF101010, 0xFF0085FF, 0xFFE1306C, 0xFF8B5CF6, 0xFFFF4500, 0xFF7E57C2, 0xFF0F766E, 0xFF1D9BF0,
        ).map { it.toInt() }
    }
}
