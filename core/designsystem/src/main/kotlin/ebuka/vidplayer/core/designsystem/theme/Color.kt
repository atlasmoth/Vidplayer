package ebuka.vidplayer.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

val ObsidianCanvas = Color(0xFF070B10)
val ObsidianPanel = Color(0xFF0D141C)
val ObsidianElevated = Color(0xFF131D28)
val ObsidianHigh = Color(0xFF1A2735)
val ObsidianHighest = Color(0xFF233243)
val ObsidianHairline = Color(0xFF1E2A36)

val AmberPrimary = Color(0xFFF0A34B)
val AmberOnPrimary = Color(0xFF281600)
val AmberContainer = Color(0xFF42290D)
val AmberOnContainer = Color(0xFFFFDDB8)

val TealSecondary = Color(0xFF7AD0C6)
val TealOnSecondary = Color(0xFF00201D)
val TealContainer = Color(0xFF133935)
val TealOnContainer = Color(0xFFBDF2EB)

val CoralTertiary = Color(0xFFF49D96)
val CoralOnTertiary = Color(0xFF3E0A08)
val CoralContainer = Color(0xFF5A1D19)
val CoralOnContainer = Color(0xFFFFDAD6)

val InkPrimary = Color(0xFFE8EEF4)
val InkSecondary = Color(0xFF98A6B5)
val InkOutline = Color(0xFF334354)

val VidplayerDarkColorScheme = darkColorScheme(
    primary = AmberPrimary,
    onPrimary = AmberOnPrimary,
    primaryContainer = AmberContainer,
    onPrimaryContainer = AmberOnContainer,
    secondary = TealSecondary,
    onSecondary = TealOnSecondary,
    secondaryContainer = TealContainer,
    onSecondaryContainer = TealOnContainer,
    tertiary = CoralTertiary,
    onTertiary = CoralOnTertiary,
    tertiaryContainer = CoralContainer,
    onTertiaryContainer = CoralOnContainer,
    background = ObsidianCanvas,
    onBackground = InkPrimary,
    surface = ObsidianCanvas,
    onSurface = InkPrimary,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLowest = Color(0xFF05080C),
    surfaceContainerLow = ObsidianPanel,
    surfaceContainer = ObsidianElevated,
    surfaceContainerHigh = ObsidianHigh,
    surfaceContainerHighest = ObsidianHighest,
    outline = InkOutline,
    outlineVariant = ObsidianHairline,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF531317),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
)
