package com.aimdi.xtanative.ui.common

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import com.aimdi.xtanative.ui.post.PostIcons
import com.aimdi.xtanative.ui.subscriptions.GroupIcons

/**
 * The app's icons that point along the line of reading (on into a row, back,
 * out to a browser, a thread going on, lines of text beside a search), drawn mirrored in a right-to-left
 * language as Material's AutoMirrored icons are. They are copies of icons in
 * the plugin contract ([GroupIcons], [PostIcons]), whose own drawings stay
 * as the plugins know them.
 */
internal object MirroredIcons {
    val ChevronRight: ImageVector by lazy { GroupIcons.ChevronRight.autoMirrored() }
    val ManageSearch: ImageVector by lazy { GroupIcons.ManageSearch.autoMirrored() }
    val Undo: ImageVector by lazy { GroupIcons.Undo.autoMirrored() }
    val OpenInNew: ImageVector by lazy { PostIcons.OpenInNew.autoMirrored() }
    val Sort: ImageVector by lazy { GroupIcons.Sort.autoMirrored() }
    val SubdirectoryArrow: ImageVector by lazy { PostIcons.SubdirectoryArrow.autoMirrored() }
    val TrendingUp: ImageVector by lazy { PostIcons.TrendingUp.autoMirrored() }
}

/** This drawing as one that mirrors in a right-to-left layout ([ImageVector.autoMirror]); itself when it already does. */
internal fun ImageVector.autoMirrored(): ImageVector =
    if (autoMirror) {
        this
    } else {
        ImageVector.Builder(name, defaultWidth, defaultHeight, viewportWidth, viewportHeight, tintColor, tintBlendMode, autoMirror = true)
            .copied(root)
            .build()
    }

private fun ImageVector.Builder.copied(node: VectorNode): ImageVector.Builder = when (node) {
    is VectorGroup ->
        node.fold(addGroup(node.name, node.rotation, node.pivotX, node.pivotY, node.scaleX, node.scaleY, node.translationX, node.translationY, node.clipPathData)) { builder, child ->
            builder.copied(child)
        }.clearGroup()
    is VectorPath -> addPath(
        node.pathData, node.pathFillType, node.name, node.fill, node.fillAlpha, node.stroke, node.strokeAlpha, node.strokeLineWidth,
        node.strokeLineCap, node.strokeLineJoin, node.strokeLineMiter, node.trimPathStart, node.trimPathEnd, node.trimPathOffset,
    )
}
