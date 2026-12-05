package com.aimdi.xtanative.ui.feed

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aimdi.xtanative.ui.common.IconTip
import com.aimdi.xtanative.ui.common.LocalReducedMotion
import com.aimdi.xtanative.ui.generated.resources.Res
import com.aimdi.xtanative.ui.generated.resources.posts_feed_next
import com.aimdi.xtanative.ui.generated.resources.posts_feed_previous
import com.aimdi.xtanative.ui.post.PostActions
import org.jetbrains.compose.resources.stringResource

/**
 * [actions] with a tap on one of [trail]'s posts opening it on the trail
 * ([LocalFeedTrailOpener]), so the opened post walks on through the feed;
 * a quote, what a post answers and everything else open as before, as do
 * the feed's posts where no opener is provided.
 */
@Composable
internal fun rememberTrailedActions(actions: PostActions, trail: FeedTrail): PostActions {
    val opener = LocalFeedTrailOpener.current ?: return actions
    return remember(actions, trail, opener) {
        actions.openingPosts { id -> if (trail.holds(id)) opener(id, trail) else actions.openPost(id) }
    }
}

/** These actions with posts opened by [openPost]; every other way they lead is kept. */
private fun PostActions.openingPosts(openPost: (String) -> Unit) = PostActions(
    openPost = openPost,
    openProfile = openProfile,
    openMedia = openMedia,
    search = search,
    keep = keep,
    openQuotes = openQuotes,
    openReposters = openReposters,
    openArticle = openArticle,
    openFollows = openFollows,
    openLink = openLink,
    openInBrowser = openInBrowser,
    openImage = openImage,
    openUser = openUser,
)

/**
 * Where post [id] stands in [trail]'s feed as the feed grows; null once the
 * feed no longer shows it. Near the feed's end it asks for the next page,
 * so the last post still has one after it.
 */
@Composable
internal fun rememberFeedPlace(trail: FeedTrail, id: String): FeedPlace? {
    val first = remember(trail) { trail.ids() }
    val ids by remember(trail) { trail.ids }.collectAsStateWithLifecycle(first)
    val near = FeedTrail.nearEnd(ids, id)
    LaunchedEffect(trail, near) { if (near) trail.loadMore() }
    return FeedTrail.placeOf(ids, id)
}

/**
 * An opened post's previous and next in the feed it came from, as two small
 * buttons one over the other at the screen's end: a button with no post to
 * go to fades out (or simply goes, while motion is reduced) and leaves its
 * place, so the other stays put under the thumb.
 */
@Composable
internal fun FeedStepButtons(place: FeedPlace, onStep: (String) -> Unit, modifier: Modifier = Modifier) {
    val reduced = LocalReducedMotion.current
    Column(modifier.navigationBarsPadding().padding(STEP_EDGE), verticalArrangement = Arrangement.spacedBy(STEP_GAP)) {
        StepButton(place.previous, Icons.Filled.KeyboardArrowUp, stringResource(Res.string.posts_feed_previous), reduced, onStep)
        StepButton(place.next, Icons.Filled.KeyboardArrowDown, stringResource(Res.string.posts_feed_next), reduced, onStep)
    }
}

@Composable
private fun StepButton(to: String?, icon: ImageVector, label: String, reduced: Boolean, onStep: (String) -> Unit) {
    Box(Modifier.size(STEP_SLOT), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            to != null,
            enter = if (reduced) EnterTransition.None else fadeIn() + scaleIn(initialScale = 0.6f),
            exit = if (reduced) ExitTransition.None else fadeOut() + scaleOut(targetScale = 0.6f),
        ) {
            IconTip(label) {
                SmallFloatingActionButton(onClick = { to?.let(onStep) }) { Icon(icon, contentDescription = label) }
            }
        }
    }
}

/** A step button's place: the small button and the touch target round it. */
private val STEP_SLOT = 48.dp

/** Between the two step buttons. */
private val STEP_GAP = 8.dp

/** Round the step buttons, to the screen's edges. */
private val STEP_EDGE = 16.dp

/** How tall [FeedStepButtons] stand over the system's bars: the room the post's list keeps under its last reply. */
internal val FEED_STEPS_HEIGHT = STEP_EDGE + STEP_SLOT + STEP_GAP + STEP_SLOT + STEP_EDGE
