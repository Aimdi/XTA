package com.aimdi.xtanative.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aimdi.xtanative.ui.common.CollapsingBar
import com.aimdi.xtanative.ui.common.Hairline
import com.aimdi.xtanative.ui.common.HoverTip
import com.aimdi.xtanative.ui.common.TipText
import com.aimdi.xtanative.ui.common.onSecondaryClick
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.home_switch_account
import com.aimdi.xtanative.ui.generated.resources.home_switcher_title
import com.aimdi.xtanative.ui.generated.resources.home_unread
import com.aimdi.xtanative.ui.generated.resources.home_unread_count
import com.aimdi.xtanative.ui.generated.resources.posts_scroll_to_top
import com.aimdi.xtanative.ui.plugins.PluginActions
import com.aimdi.xtanative.ui.plugins.PluginClientBar
import com.aimdi.xtanative.ui.plugins.PluginHomeTab
import com.aimdi.xtanative.ui.plugins.ShellFeedRow
import com.aimdi.xtanative.ui.plugins.color
import com.aimdi.xtanative.ui.plugins.pluginAccent
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The shell's first row: the plugin's switcher mark, its name and subtitle, its search. */
private val TITLE_ROW = 52.dp

/** What the network's bar does: open the plugin sheet (its switcher mark) and go back to the top (its title). */
internal class NetworkBarCalls(val onAvatar: () -> Unit, val onTitle: () -> Unit)

/**
 * A network's timeline's header on Home (the unified plugin shell, option
 * A): two rows that hide together as the posts scroll up and come back on
 * any scroll down. The first, 52 dp: the plugin's mark in a flat outlined
 * frame (with a dot or count while it has unread posts), which opens the
 * plugin sheet; its name centred over its subtitle ([ShellSubtitle]), which
 * goes back to the top; then its search ([actions], the plugin's and the
 * app's). The second, 44 dp: the plugin's feeds ([ShellFeeds]) with its
 * filter, or, where it hands none, its sections when they are not on the
 * bottom bar ([sectionsBelow]); a hairline under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NetworkTopBar(
    id: String,
    ui: HomeUi,
    networks: HomeNetworks,
    client: PluginClientBar,
    unread: Boolean,
    calls: NetworkBarCalls,
    bar: TopAppBarScrollBehavior,
    sectionsBelow: Boolean = false,
    actions: @Composable RowScope.() -> Unit,
) {
    val content = client.content
    val accent = pluginAccent(content?.accent?.value)
    val handed = client.feeds
    val tabs = content?.tabs?.value.orEmpty()
    val rows = ShellRows.of(handed?.feeds, tabs, onBar = sectionsBelow)
    Column(Modifier.background(MaterialTheme.colorScheme.background).windowInsetsPadding(TopAppBarDefaults.windowInsets)) {
        CollapsingBar(bar) {
            Column {
                TitleRow(id, ui, networks, client, unread, calls) {
                    PluginActions(client)
                    actions()
                }
                rows.sections?.let { ShellFeedRow(it, null, accent) }
                rows.feeds?.let { ShellFeedRow(it, handed?.filter, accent) } ?: Hairline()
            }
        }
    }
}

/** The first row: avatar, centred name and subtitle, the actions. */
@Composable
private fun TitleRow(id: String, ui: HomeUi, networks: HomeNetworks, client: PluginClientBar, unread: Boolean, calls: NetworkBarCalls, actions: @Composable RowScope.() -> Unit) {
    val name = networkName(id, ui)
    val subtitle = client.subtitle
    Box(Modifier.fillMaxWidth().heightIn(min = TITLE_ROW)) {
        Avatar(id, name, networks, AvatarMark(unread, client.unread), calls.onAvatar, client.switchAccount, Modifier.align(Alignment.CenterStart).padding(start = 6.dp))
        Column(
            Modifier
                .align(Alignment.Center)
                .widthIn(max = 220.dp)
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = stringResource(Res.string.posts_scroll_to_top), onClick = calls.onTitle)
                .padding(horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            TipText(name, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    subtitle.status.color()?.let { Box(Modifier.size(6.dp).background(it, CircleShape)) }
                    TipText(subtitle.text, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(Modifier.align(Alignment.CenterEnd).padding(end = 2.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** What the avatar carries: the plugin's own unread count where it says one ([count]), else a dot while Home has [unread] posts for it. */
internal class AvatarMark(val unread: Boolean, val count: Int?) {
    /** The badge's text: the count, 99+ past that; null for a dot or nothing. */
    val badge: String? get() = count?.takeIf { it > 0 }?.let { if (it > MAX_BADGE) "$MAX_BADGE+" else "$it" }

    /** Whether a dot stands in for a count the plugin does not give. */
    val dot: Boolean get() = count == null && unread

    companion object {
        const val MAX_BADGE = 99
    }
}

/**
 * The plugin's top-left switcher button: its brand mark inside the app's flat
 * outlined frame ([SwitcherMarkFrame]), with its unread count or dot
 * ([AvatarMark]) at its corner; a tap opens the plugin sheet
 * ([PluginSwitcherSheet]), a long press (or right click) the plugin's account
 * switcher where it has one ([onAccounts]).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Avatar(id: String, name: String, networks: HomeNetworks, mark: AvatarMark, onClick: () -> Unit, onAccounts: (() -> Unit)?, modifier: Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val count = mark.count?.takeIf { it > 0 }?.let { pluralStringResource(Res.plurals.home_unread_count, it, it) }
    val label = listOfNotNull(name, count ?: stringResource(Res.string.home_unread).takeIf { mark.dot }, stringResource(Res.string.home_switcher_title)).joinToString(", ")
    val switchLabel = stringResource(Res.string.home_switch_account)
    val opener = switcherButton("network:$id", onClick)
    val interactions = remember { MutableInteractionSource() }
    Box(modifier) {
        HoverTip(label) {
            Box(
                Modifier
                    .size(SwitcherFrameLook.BADGE_BOX_SIZE.dp)
                    .then(opener.modifier)
                    // A right-click switches the account, as a long press does.
                    .then(onAccounts?.let { Modifier.onSecondaryClick(it).opensMenuByKey(it) } ?: Modifier)
                    .combinedClickable(
                        interactionSource = interactions,
                        indication = null,
                        onClick = opener.onClick,
                        onLongClick = onAccounts,
                        onLongClickLabel = switchLabel.takeIf { onAccounts != null },
                    )
                    .clearAndSetSemantics {
                        role = Role.Button
                        contentDescription = label
                        if (onAccounts != null) customActions = listOf(CustomAccessibilityAction(switchLabel) { onAccounts(); true })
                    },
                contentAlignment = Alignment.Center,
            ) {
                SwitcherBadgedMark(interactions = interactions, badge = mark.badge, dot = mark.dot, dotColor = accent) {
                    networks.Mark(id, SwitcherFrameLook.MARK_SIZE.dp)
                }
            }
        }
    }
}

private fun networkName(id: String, ui: HomeUi): String = ui.networks.firstOrNull { it.id == id }?.title ?: id

/**
 * The rows under a network's title: its sections, where they are not on
 * the bottom bar and the plugin hands feeds as well (so neither hides the
 * other), then its feeds, or its sections in their place when it hands
 * none. One section alone is no row.
 */
internal class ShellRows(val sections: List<PluginHomeTab>?, val feeds: List<PluginHomeTab>?) {
    companion object {
        fun of(handed: List<PluginHomeTab>?, sections: List<PluginHomeTab>, onBar: Boolean): ShellRows {
            val own = sections.takeIf { it.size > 1 && !onBar }
            return if (handed != null) ShellRows(own, handed) else ShellRows(null, own)
        }
    }
}
