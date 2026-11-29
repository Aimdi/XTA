package com.aimdi.xtanative.store.settings

/** Curated surface palettes layered over Light / Dim / Lights out in Settings › Design. */
enum class DesignPalette(override val stored: String) : PrefChoice {
    DEFAULT("default"),
    SEPIA("sepia"),
    SLATE("slate"),
    FOREST("forest"),
    ROSE("rose"),
    NORD("nord"),
}

/** App-wide typography family in Settings › Design. */
enum class DesignFont(override val stored: String) : PrefChoice {
    SYSTEM("system"),
    SERIF("serif"),
    MONOSPACE("monospace"),
}

/** Corner roundness across cards, chips, fields, and sheets. */
enum class DesignCorners(override val stored: String) : PrefChoice {
    ROUNDED("rounded"),
    PILL("pill"),
    SHARP("sharp"),
}

/** Shape of user avatars across feeds, profiles, and replies. */
enum class DesignAvatarShape(override val stored: String) : PrefChoice {
    CIRCLE("circle"),
    SQUIRCLE("squircle"),
    SQUARE("square"),
}

/** Vertical spacing density of feed posts. */
enum class DesignDensity(override val stored: String) : PrefChoice {
    COMPACT("compact"),
    COMFORTABLE("comfortable"),
    SPACIOUS("spacious"),
}

/** Maximum width of the centered reading column on wide screens (dp, or infinity for full width). */
enum class DesignColumnWidth(override val stored: String, val maxDp: Float) : PrefChoice {
    NARROW("narrow", 600f),
    STANDARD("standard", 720f),
    WIDE("wide", 860f),
    FULL("full", Float.POSITIVE_INFINITY),
}

/** One curated extra accent swatch offered beside X's built-in accents. */
data class CustomAccentPreset(val hex: String, val argb: Long)

/**
 * Extended Design preferences (Settings › Design). Kept outside [XtaPrefs.all] so XTA's
 * cross-client preference manifest stays unchanged, while still persisting in `settings.json`
 * and syncing through backups and WebDAV automatically.
 */
object DesignPrefs : PrefSection() {
    val palette = choice("design.palette", DesignPalette.DEFAULT, DesignPalette.entries, seeded = false)

    /** Optional `#RRGGBB` hex override for the accent color; empty uses [ThemePrefs.accent]. */
    val customAccent = text("design.custom_accent", "", seeded = false)

    val font = choice("design.font", DesignFont.SYSTEM, DesignFont.entries, seeded = false)
    val corners = choice("design.corners", DesignCorners.ROUNDED, DesignCorners.entries, seeded = false)
    val avatarShape = choice("design.avatar_shape", DesignAvatarShape.CIRCLE, DesignAvatarShape.entries, seeded = false)
    val density = choice("design.density", DesignDensity.COMFORTABLE, DesignDensity.entries, seeded = false)
    val columnWidth = choice("design.column_width", DesignColumnWidth.STANDARD, DesignColumnWidth.entries, seeded = false)
    val highContrast = flag("design.high_contrast", false, seeded = false)

    /** Additional curated accents beyond X's six defaults. */
    val extraAccents: List<CustomAccentPreset> = listOf(
        CustomAccentPreset("#FF5A5F", 0xFFFF5A5FL), // Coral
        CustomAccentPreset("#0D9488", 0xFF0D9488L), // Teal
        CustomAccentPreset("#4F46E5", 0xFF4F46E5L), // Indigo
        CustomAccentPreset("#E11D48", 0xFFE11D48L), // Crimson
        CustomAccentPreset("#06B6D4", 0xFF06B6D4L), // Cyan
        CustomAccentPreset("#D97706", 0xFFD97706L), // Amber
    )

    private val HEX_COLOR = Regex("^#?([0-9A-Fa-f]{6})$")

    /** Parses `#RRGGBB` or `RRGGBB` to an opaque ARGB Long (`0xFFRRGGBB`), or null if invalid. */
    fun parseHexColor(raw: String): Long? {
        val hex = HEX_COLOR.matchEntire(raw.trim())?.groupValues?.get(1) ?: return null
        return 0xFF000000L or hex.toLong(16)
    }

    /** Canonical `#RRGGBB` uppercase form of [raw], or null if invalid. */
    fun normalizeHexColor(raw: String): String? {
        val hex = HEX_COLOR.matchEntire(raw.trim())?.groupValues?.get(1) ?: return null
        return "#" + hex.uppercase()
    }

    /** Whether any extended Design setting differs from its stock default. */
    fun hasCustomizations(settings: Settings): Boolean =
        settings[palette] != DesignPalette.DEFAULT ||
            settings[customAccent].isNotBlank() ||
            settings[font] != DesignFont.SYSTEM ||
            settings[corners] != DesignCorners.ROUNDED ||
            settings[avatarShape] != DesignAvatarShape.CIRCLE ||
            settings[density] != DesignDensity.COMFORTABLE ||
            settings[columnWidth] != DesignColumnWidth.STANDARD ||
            settings[highContrast]

    /** Resets all extended Design settings (and Theme background/accent) to stock defaults. */
    fun resetAll(settings: Settings): Settings = settings
        .with(ThemePrefs.background, ThemeBackground.SYSTEM)
        .with(ThemePrefs.accent, ThemeAccent.BLUE)
        .without(palette)
        .without(customAccent)
        .without(font)
        .without(corners)
        .without(avatarShape)
        .without(density)
        .without(columnWidth)
        .without(highContrast)
}
