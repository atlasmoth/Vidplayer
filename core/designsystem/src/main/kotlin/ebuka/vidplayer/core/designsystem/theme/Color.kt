package ebuka.vidplayer.core.designsystem.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

// Warm Obsidian Cinema neutral tonal ladder (zero muddy tint, pure tonal depth)
val CinemaVoid = Color(0xFF09090B)
val CinemaCanvas = Color(0xFF0E0E12)
val CinemaSurfaceLow = Color(0xFF16161B)
val CinemaSurface = Color(0xFF1D1D24)
val CinemaSurfaceHigh = Color(0xFF272730)
val CinemaSurfaceHighest = Color(0xFF33333E)
val CinemaDivider = Color(0xFF2B2B36)
val CinemaOutline = Color(0xFF474654)

// Luminous Peach-Amber Cinema Primary
val CinemaPrimary = Color(0xFFFFB784)
val CinemaOnPrimary = Color(0xFF4A2000)
val CinemaPrimaryContainer = Color(0xFF6B3208)
val CinemaOnPrimaryContainer = Color(0xFFFFDCC4)

// Harmonized Warm Champagne Secondary (replaces clashing dark teal)
val CinemaSecondary = Color(0xFFE3C2B0)
val CinemaOnSecondary = Color(0xFF412B20)
val CinemaSecondaryContainer = Color(0xFF2B2422)
val CinemaOnSecondaryContainer = Color(0xFFF7DFD2)

// Ethereal Periwinkle-Violet Tertiary (reserved for Smart Visual Search & AI accents)
val CinemaTertiary = Color(0xFFCBBFFF)
val CinemaOnTertiary = Color(0xFF2F2366)
val CinemaTertiaryContainer = Color(0xFF43387D)
val CinemaOnTertiaryContainer = Color(0xFFE9E2FF)

val CinemaInkPrimary = Color(0xFFF5F4F8)
val CinemaInkSecondary = Color(0xFFA9A8B5)

val VidplayerDarkColorScheme = darkColorScheme(
    primary = CinemaPrimary,
    onPrimary = CinemaOnPrimary,
    primaryContainer = CinemaPrimaryContainer,
    onPrimaryContainer = CinemaOnPrimaryContainer,
    secondary = CinemaSecondary,
    onSecondary = CinemaOnSecondary,
    secondaryContainer = CinemaSecondaryContainer,
    onSecondaryContainer = CinemaOnSecondaryContainer,
    tertiary = CinemaTertiary,
    onTertiary = CinemaOnTertiary,
    tertiaryContainer = CinemaTertiaryContainer,
    onTertiaryContainer = CinemaOnTertiaryContainer,
    background = CinemaCanvas,
    onBackground = CinemaInkPrimary,
    surface = CinemaCanvas,
    onSurface = CinemaInkPrimary,
    surfaceVariant = CinemaSurface,
    onSurfaceVariant = CinemaInkSecondary,
    surfaceContainerLowest = CinemaVoid,
    surfaceContainerLow = CinemaSurfaceLow,
    surfaceContainer = CinemaSurface,
    surfaceContainerHigh = CinemaSurfaceHigh,
    surfaceContainerHighest = CinemaSurfaceHighest,
    outline = CinemaOutline,
    outlineVariant = CinemaDivider,
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF561519),
    onErrorContainer = Color(0xFFFFDAD6),
    scrim = Color(0xFF000000),
)
