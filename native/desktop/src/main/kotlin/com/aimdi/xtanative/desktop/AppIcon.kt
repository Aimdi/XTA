package com.aimdi.xtanative.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp

/**
 * The launcher icon (app/src/main/res/drawable/ic_launcher_foreground.xml):
 * XTA's white orbital mark on black, cut to the part a launcher shows. The
 * menu's icon is the same drawing (packaging/linux/com.aimdi.xtanative.svg).
 */
private val icon: ImageVector by lazy {
    val ellipse = nodes("M-0.48,36 A36.48,13.74 0 1,0 72.48,36 A36.48,13.74 0 1,0 -0.48,36 Z")
    ImageVector.Builder(name = "XtaNative", defaultWidth = 72.dp, defaultHeight = 72.dp, viewportWidth = 72f, viewportHeight = 72f)
        .addPath(pathData = nodes("M16,0 H56 A16,16 0 0 1 72,16 V56 A16,16 0 0 1 56,72 H16 A16,16 0 0 1 0,56 V16 A16,16 0 0 1 16,0 Z"), fill = SolidColor(Color.Black))
        .group(rotate = 45f, pivotX = 36f, pivotY = 36f) {
            addPath(pathData = ellipse, stroke = SolidColor(Color.White), strokeLineWidth = 5.34f)
        }
        .group(rotate = -45f, pivotX = 36f, pivotY = 36f) {
            addPath(pathData = ellipse, stroke = SolidColor(Color.White), strokeLineWidth = 5.34f)
        }
        .build()
}

private fun nodes(path: String) = PathParser().parsePathString(path).toNodes()

/** The window's icon, for the task bar and the window switcher. */
@Composable
internal fun appIcon(): Painter = rememberVectorPainter(icon)
