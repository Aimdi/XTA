package com.aimdi.xtanative.ui.theme

import androidx.compose.runtime.Composable

/**
 * What the platform draws itself in the X Look of [androidx.compose.material3.MaterialTheme]
 * above: on the desktop, the right-click menu of text (Copy, Select all) and
 * of a highlight, which are otherwise light on every background. Nothing
 * more on Android, whose text menus follow the system.
 */
@Composable
internal expect fun ProvidePlatformLook(content: @Composable () -> Unit)

/** Whether the system prefers dark, for the "System" background: Android's night mode, the desktop's settings portal. */
@Composable
internal expect fun systemPrefersDark(): Boolean

/**
 * Whether the system's own settings turn animations off: the desktop's, as
 * its settings portal says; on Android false, where "Remove animations"
 * already stops Compose's animations.
 */
@Composable
internal expect fun systemReducesMotion(): Boolean

/**
 * The system's accent colour as opaque ARGB, for the "System" accent: the
 * desktop's, as its settings portal says and followed as it changes, and
 * on Android 12 and later the wallpaper's (Material You); null where
 * nothing says.
 */
@Composable
internal expect fun systemAccent(): Long?

/**
 * Whether the system asks for higher contrast ([XLook.highContrast]): the
 * desktop's, as its settings portal says and followed as it changes; false
 * on Android, whose high-contrast text the system draws itself.
 */
@Composable
internal expect fun systemHighContrast(): Boolean

/**
 * Whether a focus shown now came from the keyboard, so a ring may mark it:
 * on the desktop only after a key moved it ([KeyboardFocusLook]), as a click
 * focuses too; always on Android, where a touch never focuses a row.
 */
@Composable
internal expect fun keyboardFocusShown(): Boolean
