package io.github.aequicor.heartbeat.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import io.github.aequicor.heartbeat.designsystem.foundation.HbAppearance
import io.github.aequicor.heartbeat.designsystem.foundation.HbContrastPreference
import io.github.aequicor.heartbeat.designsystem.foundation.HbDensity
import io.github.aequicor.heartbeat.designsystem.foundation.HbGeometries
import io.github.aequicor.heartbeat.designsystem.foundation.HbMotionPreference
import ru.aequicor.uikit.theme.Aurora
import ru.aequicor.uikit.theme.AuroraPalette
import ru.aequicor.uikit.theme.AuroraPreferences
import ru.aequicor.uikit.theme.LocalAuroraPalette
import ru.aequicor.uikit.theme.ThemeMode
import ru.aequicor.uikit.tokens.AuroraColors
import ru.aequicor.uikit.tokens.AuroraTypography
import ru.aequicor.uikit.workspace.AuroraWorkspaceTheme

@Suppress("CompositionLocalAllowlist")
private val LocalPlatformTextStyle = staticCompositionLocalOf<PlatformTextStyle?> { null }

/** Provides the platform text settings for themes in the host window. */
@Composable
fun HbProvidePlatformTextStyle(style: PlatformTextStyle?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPlatformTextStyle provides style, content = content)
}

/**
 * Values of the active theme, read as regular properties.
 *
 * Components use this accessor instead of reading a composition local directly, so the theme
 * contract stays a small public surface: the locals themselves are private to the theme module.
 * The accessor is read-only and does not create a new theme; [HbTheme] is the only provider.
 */
object HbTheme {

    /** Semantic colors of the active appearance, contrast and palette. */
    val colors: HbColors
        @Composable
        @ReadOnlyComposable
        get() = HbThemeDefaults.LocalColors.current

    /** Resolved motion preference; reduced motion drops movement but keeps the state change. */
    val motion: HbMotionPreference
        @Composable
        @ReadOnlyComposable
        get() = HbThemeDefaults.LocalMotion.current

    /**
     * Resolved user text scale. A component that draws a fixed geometry around scalable text, such
     * as an avatar or a badge, multiplies that geometry by this value so the text never outgrows its
     * container.
     */
    val textScale: Float
        @Composable
        @ReadOnlyComposable
        get() = HbThemeDefaults.LocalTextScale.current
}

/**
 * Wraps the content into the application theme: provides the colors behind [HbTheme.colors], the
 * type styles behind [HbTypography], the geometry behind [HbShapes] and [HbSizes], and the motion
 * preference behind [HbTheme.motion].
 *
 * [appearance] selects the semantic palette; [HbAppearance.System] follows the host where it reports
 * the preference. [contrast] applies the high-contrast mapping of the palette when it is [High];
 * [HbContrastPreference.System] resolves to [systemContrast], which the host reports from its
 * forced-contrast setting. [textScale] is the user text preference and scales every type role, so
 * containers grow instead of clipping. [density] is the stable host default or the explicit user
 * preference: it selects the geometry and, on a touch host, the touch type scale. [motion] carries
 * the reduced-motion setting; [HbMotionPreference.System] resolves to [systemMotion], which the host
 * reports from its accessibility setting.
 *
 * [systemMotion] and [systemContrast] are the explicit contract for the host to pass resolved system
 * preferences. They must be concrete values; the [System] marker is never used as a resolved value.
 * [fontFamily] resolves ordinary text; [codeFontFamily] resolves code and command text independently.
 */
@Composable
fun HbTheme(
    appearance: HbAppearance = HbAppearance.System,
    motion: HbMotionPreference = HbMotionPreference.System,
    textScale: Float = 1f,
    density: HbDensity = HbDensity.Dense,
    contrast: HbContrastPreference = HbContrastPreference.System,
    systemMotion: HbMotionPreference = HbMotionPreference.Full,
    systemContrast: HbContrastPreference = HbContrastPreference.Standard,
    fontFamily: FontFamily? = null,
    codeFontFamily: FontFamily = FontFamily.Monospace,
    content: @Composable () -> Unit,
) {
    val isDark = when (appearance) {
        HbAppearance.System -> isSystemInDarkTheme()
        HbAppearance.Light -> false
        HbAppearance.Dark -> true
    }
    val resolvedMotion = motion.resolve(systemMotion)
    val resolvedTextScale = textScale.coerceIn(MinTextScale, MaxTextScale)
    val preferences = AuroraPreferences(
        textScale = resolvedTextScale,
        highContrast = contrast.resolve(systemContrast) == HbContrastPreference.High,
        reduceMotion = resolvedMotion == HbMotionPreference.Reduced,
        touchLayout = density == HbDensity.Touch,
        contentFont = fontFamily,
        codeFont = codeFontFamily,
        platformTextStyle = LocalPlatformTextStyle.current,
    )
    AuroraWorkspaceTheme(if (isDark) ThemeMode.AuroraDark else ThemeMode.AuroraLight, preferences) {
        val colors = Aurora.colors
        val type = Aurora.typography
        CompositionLocalProvider(
            HbThemeDefaults.LocalColors provides remember(colors) { colors.asApplicationColors() },
            HbThemeDefaults.LocalMotion provides resolvedMotion,
            HbThemeDefaults.LocalTypography provides remember(type) { type.asApplicationStyles() },
            HbThemeDefaults.LocalGeometry provides HbGeometries.forDensity(density),
            HbThemeDefaults.LocalTextScale provides resolvedTextScale,
            content = content,
        )
    }
}

/** Change palette inside a feature, keeping the window's appearance, density and accessibility choices. */
@Composable
fun HbPalette(palette: AuroraPalette, content: @Composable () -> Unit) {
    val mode = if (Aurora.colors.isDark) ThemeMode.AuroraDark else ThemeMode.AuroraLight
    CompositionLocalProvider(LocalAuroraPalette provides palette) {
        AuroraWorkspaceTheme(mode) {
            val colors = Aurora.colors
            CompositionLocalProvider(
                HbThemeDefaults.LocalColors provides remember(colors) { colors.asApplicationColors() },
                content = content,
            )
        }
    }
}

/** Keep host-facing roles for existing feature contracts. Aurora owns their visual values. */
internal fun AuroraColors.asApplicationColors() = HbColors(
    surface = HbSurfaceColors(background, surface, surfaceInset, surfaceContainer, fieldFill),
    text = HbTextColors(textPrimary, textSecondary, textTertiary, textTertiary.copy(alpha = 0.64f)),
    border = HbBorderColors(border, borderStrong),
    accent = HbAccentColors(primary, primary, primaryContainer),
    action = HbActionColors(primary, onPrimary, primary.copy(alpha = 0.90f), primary.copy(alpha = 0.78f)),
    selection = HbSelectionColors(navigationSelected, onPrimaryContainer, primary),
    status = HbStatusPalette(
        success = HbStatusColors(success, success.copy(alpha = 0.12f)),
        warning = HbStatusColors(warning, warning.copy(alpha = 0.12f)),
        error = HbStatusColors(danger, danger.copy(alpha = 0.12f)),
        information = HbStatusColors(info, info.copy(alpha = 0.12f)),
    ),
    focus = primary,
)

internal fun AuroraTypography.asApplicationStyles() = HbTypeStyles(
    pageTitle = display,
    sectionTitle = titleLarge,
    paneTitle = titleMedium,
    readingBody = body,
    detail = detail,
    uiLabel = label,
    caption = bodySmall,
    code = code,
    metadata = caption,
)

private const val MinTextScale = 0.5f

private const val MaxTextScale = 3f
