package com.aimdi.xtanative.ui.home

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aimdi.xtanative.store.settings.DesignCorners
import com.aimdi.xtanative.ui.common.RowIndication
import com.aimdi.xtanative.ui.theme.LocalDesignStyle
import com.aimdi.xtanative.ui.theme.edgeColor

/**
 * Metrics for the flat outlined timeline/network switcher frame: transparent
 * fill over the page's background, a 1 dp [edgeColor] hairline, and corners
 * matching Settings › Design's [DesignCorners] — the same visual language as
 * the app's flat filter chips. Pure, so the geometry is tested.
 */
internal object SwitcherFrameLook {
    /** Visible outlined button frame in top bars and the compact popover head, in dp. */
    const val BUTTON_SIZE = 36f

    /** Brand/timeline mark inside [BUTTON_SIZE], in dp. */
    const val MARK_SIZE = 20f

    /** Anchor box holding [BUTTON_SIZE] and its corner unread badge or dot, in dp. */
    const val BADGE_BOX_SIZE = 44f

    /** Switcher sheet header frame and the mark inside it, in dp. */
    const val SHEET_HEAD_SIZE = 56f
    const val SHEET_HEAD_MARK = 30f

    /** Corner radius for [BUTTON_SIZE], matching `shapesOf(corners).small` (chips). */
    fun cornerRadius(corners: DesignCorners): Float = when (corners) {
        DesignCorners.SHARP -> 4f
        DesignCorners.ROUNDED -> 8f
        DesignCorners.PILL -> 14f
    }

    /** Corner radius for [SHEET_HEAD_SIZE], matching `DesignStyle.cardCorner`. */
    fun sheetHeadCornerRadius(corners: DesignCorners): Float = when (corners) {
        DesignCorners.SHARP -> 4f
        DesignCorners.ROUNDED -> 12f
        DesignCorners.PILL -> 18f
    }
}

/**
 * A flat outlined frame around a timeline's or network's mark: transparent
 * fill, 1 dp [edgeColor] hairline border, and [cornerRadius] matching Settings ›
 * Design. When [interactions] is given, hover/press/focus lighting (and
 * Android's ripple) clips cleanly to the frame, with the desktop keyboard
 * focus ring drawn right on the frame's border ([RowIndication.framed]).
 */
@Composable
internal fun SwitcherMarkFrame(
    size: Dp = SwitcherFrameLook.BUTTON_SIZE.dp,
    cornerRadius: Float = SwitcherFrameLook.cornerRadius(LocalDesignStyle.current.corners),
    interactions: InteractionSource? = null,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(cornerRadius.dp)
    val lit = if (interactions != null) {
        val indication = LocalIndication.current
        remember(indication, cornerRadius) { (indication as? RowIndication)?.framed(cornerRadius) ?: indication }
    } else {
        null
    }
    Box(
        modifier
            .size(size)
            .clip(shape)
            .then(if (interactions != null) Modifier.indication(interactions, lit) else Modifier)
            .border(1.dp, edgeColor(), shape),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/**
 * The framed top-bar switcher mark with an optional unread count badge or
 * corner dot anchored cleanly over the frame's top-end corner inside a 44 dp
 * box (so badges are never clipped by the frame's corners).
 */
@Composable
internal fun SwitcherBadgedMark(
    interactions: InteractionSource,
    badge: String? = null,
    dot: Boolean = false,
    dotColor: Color = MaterialTheme.colorScheme.error,
    badgeColor: Color = MaterialTheme.colorScheme.primary,
    badgeContentColor: Color = MaterialTheme.colorScheme.onPrimary,
    mark: @Composable BoxScope.() -> Unit,
) {
    Box(Modifier.size(SwitcherFrameLook.BADGE_BOX_SIZE.dp), contentAlignment = Alignment.Center) {
        SwitcherMarkFrame(interactions = interactions, content = mark)
        when {
            badge != null -> Text(
                badge,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold,
                color = badgeContentColor,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                    .background(badgeColor, CircleShape)
                    .defaultMinSize(minWidth = 16.dp)
                    .padding(horizontal = 4.dp),
            )
            dot -> Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .size(10.dp)
                    .background(MaterialTheme.colorScheme.background, CircleShape)
                    .padding(2.dp)
                    .background(dotColor, CircleShape),
            )
        }
    }
}
