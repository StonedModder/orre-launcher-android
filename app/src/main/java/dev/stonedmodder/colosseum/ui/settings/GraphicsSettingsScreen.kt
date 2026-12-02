/*
 * Settings → Graphics: the preset, the quality knobs, and the HD assets.
 *
 * Wording from `orre-launcher/src/index.html:601-629` and `presets.js`. The renderer row is the one
 * place this page deliberately disagrees with the desktop: there is one backend on this device
 * (`docs/ANDROID-GLES3-LIMITS.md`), so it offers one choice and says why, instead of offering Vulkan
 * and OpenGL switches that would write a value the core cannot honour.
 *
 * Presets are not stored: `GameSettings.graphicsPreset` is derived from the six picture keys, so the
 * row reads "Custom" the moment a key stops matching — there is no second copy to disagree with.
 */

package dev.stonedmodder.colosseum.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.stonedmodder.colosseum.core.settings.FsrMode
import dev.stonedmodder.colosseum.core.settings.GameSettings
import dev.stonedmodder.colosseum.core.settings.GraphicsPreset
import dev.stonedmodder.colosseum.core.settings.PresentFilter

/** The presets a player can pick: every one but `Custom`, which is what they get by editing. */
val SELECTABLE_PRESETS: List<GraphicsPreset> =
    GraphicsPreset.entries.filter { it != GraphicsPreset.CUSTOM }

/** The desktop's one-line description of each preset (`presets.js:14-24`). */
fun presetDetail(preset: GraphicsPreset): String = when (preset) {
    GraphicsPreset.LOW -> "For older or integrated graphics."
    GraphicsPreset.MEDIUM -> "Sharper, with light smoothing."
    GraphicsPreset.HIGH -> "Very sharp, with anti-aliasing."
    GraphicsPreset.ULTRA -> "Everything at its best, for a strong graphics card."
    GraphicsPreset.STEAM_DECK -> "Made for the Deck's 16:10 screen and battery: full screen at 2×."
    GraphicsPreset.CUSTOM -> "Your own choices below."
}

/** 1× is the GameCube's own picture; 4× is the desktop default and the sharpest this panel shows. */
val SHARPNESS_STEPS: List<Int> = listOf(1, 2, 3, 4)

fun graphicsSections(settings: GameSettings, edit: SettingsEdit): List<SettingsSection> {
    val preset = settings.graphicsPreset
    val upscaling = settings.presentFilter == PresentFilter.FSR || settings.presentFilter == PresentFilter.NIS
    return listOf(
        SettingsSection(
            title = "Preset",
            rows = listOf(
                choiceRow(
                    key = "graphicsPreset",
                    label = "Graphics preset",
                    options = SELECTABLE_PRESETS,
                    current = preset,
                    detail = presetDetail(preset),
                    labelOf = { it.label },
                    edit = edit
                ) { s, value -> s.withPreset(value) }
            ),
            note = "Sets everything under Quality. Change any of them and the preset becomes Custom."
        ),
        SettingsSection(
            title = "Quality",
            rows = listOf(
                choiceRow(
                    key = "renderer",
                    label = "Renderer",
                    options = listOf(GameSettings.RENDERER_GLES3),
                    current = settings.renderer,
                    detail = "Vulkan and OpenGL are not built for this device, so OpenGL ES 3 is the only backend.",
                    labelOf = ::rendererLabel,
                    edit = edit
                ) { s, value -> s.copy(renderer = value) },
                choiceRow(
                    key = "resolution",
                    label = "Picture sharpness",
                    options = SHARPNESS_STEPS,
                    current = settings.resolution,
                    detail = "The internal render scale. Sharper picture, but it costs speed and memory; 5× and 6× are for 4K panels.",
                    labelOf = ::sharpnessLabel,
                    edit = edit
                ) { s, value -> s.copy(resolution = value) },
                choiceRow(
                    key = "msaa",
                    label = "Anti-aliasing",
                    options = GameSettings.MSAA_LEVELS,
                    current = settings.msaa,
                    detail = "Multisampling: smooths the edges of everything drawn.",
                    labelOf = ::msaaLabel,
                    edit = edit
                ) { s, value -> s.copy(msaa = value) },
                toggleRow(
                    key = "fxaa",
                    label = "FXAA",
                    checked = settings.fxaa,
                    detail = "Also smooths edges MSAA misses, like leaves and fences.",
                    edit = edit
                ) { s, on -> s.copy(fxaa = on) },
                choiceRow(
                    key = "anisotropic",
                    label = "Filtering",
                    options = GameSettings.ANISOTROPIC_LEVELS,
                    current = settings.anisotropic,
                    detail = "Anisotropic filtering keeps textures sharp at a slant, such as the ground ahead of you.",
                    labelOf = ::anisotropicLabel,
                    edit = edit
                ) { s, value -> s.copy(anisotropic = value) },
                sliderRow(
                    key = "sharpen",
                    label = "Sharpening",
                    value = settings.sharpen,
                    range = 0..100,
                    step = 5,
                    detail = "A sharpen pass over the finished picture.",
                    edit = edit,
                    format = ::sharpenLabel
                ) { s, value -> s.copy(sharpen = value) },
                choiceRow(
                    key = "presentFilter",
                    label = "Upscaling",
                    options = PresentFilter.entries,
                    current = settings.presentFilter,
                    detail = "How the picture fits the panel. FSR 1 and NIS render below the panel's resolution and upscale with clean edges.",
                    labelOf = ::presentFilterLabel,
                    edit = edit
                ) { s, value -> s.copy(presentFilter = value) },
                choiceRow(
                    key = "fsrMode",
                    label = "Upscaling quality",
                    options = FsrMode.entries,
                    current = settings.fsrMode,
                    detail = if (upscaling) {
                        "Quality renders at 67%, Balanced 59%, Performance 50%, Ultra Performance 33%."
                    } else {
                        "Only used by FSR 1 and NIS; pick one under Upscaling."
                    },
                    labelOf = ::fsrModeLabel,
                    edit = edit,
                    enabled = upscaling
                ) { s, value -> s.copy(fsrMode = value) }
            )
        ),
        SettingsSection(
            title = "HD visuals",
            rows = listOf(
                toggleRow(
                    key = "textures",
                    label = "HD textures",
                    checked = settings.textures,
                    detail = "Every texture on the game's disc, upscaled 4×, when the pack is installed.",
                    edit = edit
                ) { s, on -> s.copy(textures = on) },
                toggleRow(
                    key = "hdModels",
                    label = "HD models",
                    checked = settings.hdModels,
                    detail = "People in the field use their detailed models.",
                    edit = edit
                ) { s, on -> s.copy(hdModels = on) }
            ),
            note = "4× on a 1080p panel is the biggest quality lever and the biggest frame-time cost; 2× is the usual handheld compromise."
        )
    )
}

private fun rendererLabel(renderer: String): String =
    if (renderer == GameSettings.RENDERER_GLES3) "OpenGL ES 3" else "$renderer (not built here)"

private fun sharpnessLabel(steps: Int): String = if (steps == 1) "Native (1×)" else "${steps}×"

private fun msaaLabel(level: Int): String = if (level == 0) "Off" else "${level}× MSAA"

private fun anisotropicLabel(level: Int): String = if (level == 0) "Off" else "${level}×"

private fun sharpenLabel(value: Int): String = if (value == 0) "Off" else value.toString()

private fun presentFilterLabel(filter: PresentFilter): String = when (filter) {
    PresentFilter.BILINEAR -> "Bilinear"
    PresentFilter.SHARP -> "Sharp"
    PresentFilter.NEAREST -> "Nearest"
    PresentFilter.FSR -> "FSR 1"
    PresentFilter.NIS -> "NIS"
}

private fun fsrModeLabel(mode: FsrMode): String = when (mode) {
    FsrMode.NATIVE -> "Native"
    FsrMode.QUALITY -> "Quality"
    FsrMode.BALANCED -> "Balanced"
    FsrMode.PERFORMANCE -> "Performance"
    FsrMode.ULTRA_PERFORMANCE -> "Ultra Performance"
}

@Composable
fun GraphicsSettingsScreen(
    settings: GameSettings,
    edit: SettingsEdit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    status: String? = null,
    pageLabel: String? = null,
    onPageDelta: ((Int) -> Unit)? = null
) {
    SettingsPage(
        eyebrow = "Settings",
        title = "Graphics",
        description = "The preset sets everything under Quality. Change any of them and the preset becomes Custom.",
        sections = graphicsSections(settings, edit),
        onBack = onBack,
        modifier = modifier,
        status = status,
        pageLabel = pageLabel,
        onPageDelta = onPageDelta
    )
}
