package ebuka.vidplayer.core.designsystem.adaptive

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass

enum class FormFactor {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

data class AdaptiveMetrics(
    val formFactor: FormFactor,
    val gridMinCardWidth: Dp,
    val horizontalPadding: Dp,
    val gridSpacing: Dp,
    val dockQueueSidebar: Boolean,
    val queueSidebarWidth: Dp,
    val isTabletopMode: Boolean = false,
)

@Composable
fun rememberAdaptiveMetrics(): AdaptiveMetrics {
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val windowSizeClass = adaptiveInfo.windowSizeClass
    val isTabletop = adaptiveInfo.windowPosture.isTabletop

    val formFactor = when {
        windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) ->
            FormFactor.EXPANDED
        windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) ->
            FormFactor.MEDIUM
        else -> FormFactor.COMPACT
    }

    return when (formFactor) {
        FormFactor.COMPACT -> AdaptiveMetrics(
            formFactor = FormFactor.COMPACT,
            gridMinCardWidth = 160.dp,
            horizontalPadding = 16.dp,
            gridSpacing = 12.dp,
            dockQueueSidebar = false,
            queueSidebarWidth = 320.dp,
            isTabletopMode = isTabletop,
        )
        FormFactor.MEDIUM -> AdaptiveMetrics(
            formFactor = FormFactor.MEDIUM,
            gridMinCardWidth = 210.dp,
            horizontalPadding = 20.dp,
            gridSpacing = 16.dp,
            dockQueueSidebar = true,
            queueSidebarWidth = 340.dp,
            isTabletopMode = isTabletop,
        )
        FormFactor.EXPANDED -> AdaptiveMetrics(
            formFactor = FormFactor.EXPANDED,
            gridMinCardWidth = 240.dp,
            horizontalPadding = 28.dp,
            gridSpacing = 18.dp,
            dockQueueSidebar = true,
            queueSidebarWidth = 390.dp,
            isTabletopMode = isTabletop,
        )
    }
}
