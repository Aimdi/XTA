package com.aimdi.xtanative

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import com.aimdi.xtanative.ui.links.LauncherShortcut

/**
 * What a long press on the app's icon offers ([LauncherShortcut.UNDER_ICON]).
 * Published from the app rather than declared in the manifest: Android
 * starts a declared shortcut by clearing the app's task, which would take
 * the reader's open screens, their places and a playing video with it. One
 * published here reaches the activity that is already there (onNewIntent).
 */
internal object IconShortcuts {
    /** Tells the launcher the shortcuts, in the language of [context]; a launcher that refuses is left be. */
    fun publish(context: Context) {
        val manager = context.getSystemService(ShortcutManager::class.java) ?: return
        runCatching { manager.dynamicShortcuts = LauncherShortcut.UNDER_ICON.mapIndexedNotNull { rank, shortcut -> info(context, shortcut, rank) } }
    }

    private fun info(context: Context, shortcut: LauncherShortcut, rank: Int): ShortcutInfo? {
        val (label, icon) = when (shortcut) {
            LauncherShortcut.SEARCH -> R.string.shortcut_search to R.drawable.ic_shortcut_search
            LauncherShortcut.SAVED -> R.string.shortcut_saved to R.drawable.ic_shortcut_saved
            LauncherShortcut.SUBSCRIPTIONS -> R.string.shortcut_subscriptions to R.drawable.ic_shortcut_subscriptions
            LauncherShortcut.DOWNLOADS -> return null
        }
        return ShortcutInfo.Builder(context, shortcut.name.lowercase())
            .setShortLabel(context.getString(label))
            .setIcon(Icon.createWithResource(context, icon))
            .setIntent(Intent(shortcut.action, null, context, MainActivity::class.java))
            .setRank(rank)
            .build()
    }
}
