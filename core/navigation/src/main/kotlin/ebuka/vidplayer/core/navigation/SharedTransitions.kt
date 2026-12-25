package ebuka.vidplayer.core.navigation

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.navigation3.ui.LocalNavAnimatedContentScope

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/**
 * Distinct origin prefixes so the same video can simultaneously appear in the
 * library grid, the recently-watched sidebar, and the floating mini-player
 * without shared-element key collisions.
 */
object VidplayerTransitionOrigins {
    const val GRID = "grid"
    const val LIST = "list"
    const val SIDEBAR = "sidebar"
    const val CONTINUE = "continue"
    const val MINIPLAYER = "miniplayer"
}

object VidplayerTransitionKeys {
    fun videoStage(videoId: String, origin: String): String =
        "vidplayer:video-stage:$origin:$videoId"
}

@OptIn(ExperimentalSharedTransitionApi::class)
val VidplayerBoundsTransform = BoundsTransform { _, _ ->
    spring(
        dampingRatio = 0.86f,
        stiffness = 420f,
    )
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.vidplayerSharedBounds(
    key: String?,
    clipShape: Shape? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
): Modifier {
    if (key.isNullOrBlank()) return this
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val visibilityScope = animatedVisibilityScope ?: LocalNavAnimatedContentScope.current

    return with(sharedScope) {
        val state = rememberSharedContentState(key = key)
        if (clipShape != null) {
            this@vidplayerSharedBounds.sharedBounds(
                sharedContentState = state,
                animatedVisibilityScope = visibilityScope,
                boundsTransform = VidplayerBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
                clipInOverlayDuringTransition = OverlayClip(clipShape),
            )
        } else {
            this@vidplayerSharedBounds.sharedBounds(
                sharedContentState = state,
                animatedVisibilityScope = visibilityScope,
                boundsTransform = VidplayerBoundsTransform,
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(),
            )
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun isVidplayerSharedTransitionActive(): Boolean =
    LocalSharedTransitionScope.current?.isTransitionActive == true
