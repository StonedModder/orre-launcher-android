/*
 * Every setting the desktop launcher hands to the game.
 *
 * This is the Android half of the desktop's `normalizeSettings` (`orre-launcher/src/port.js:165-336`)
 * plus the two side files it writes (`bindings.js`, `prompts.js`). Field names are the desktop's own
 * camelCase keys, so a reader can diff the two models line by line, and every default here is the
 * value `normalizeSettings` produces when its input is `{}` — not a value invented for Android.
 *
 * What is deliberately *not* here: the launcher's own chrome (`darkMode`, `uiScale`, `autoUpdate`,
 * `updateChannel`, `autoBackups`, `shareUsage`, `discordPresence`), which never reaches the game and
 * lives in `core.Settings`; and `graphicsPreset`, which is derived from the six picture keys rather
 * than stored, so it cannot disagree with them (see [GraphicsPreset.reconcile]).
 *
 * Three groups are carried but produce no environment key, and say so where they are declared:
 * the later-generation keys (an expansion chunk, not an env var), the GBA link's own two switches,
 * and `renderer` (Android has one backend). They are modelled because a settings file that silently
 * dropped them would lose a player's choice the next time the desktop launcher read it back.
 */

package dev.stonedmodder.colosseum.core.settings

/** How wide the 3D view is drawn. Menus and movies keep their own shape either way. */
enum class Widescreen(val wire: String) {
    AUTO("auto"),
    WIDE_16_9("16:9"),
    WIDE_16_10("16:10"),
    WIDE_21_9("21:9"),
    WIDE_4_3("4:3");

    companion object {
        fun fromWire(value: String?): Widescreen =
            entries.firstOrNull { it.wire == value } ?: AUTO
    }
}

/** Borderless fullscreen, or exclusive fullscreen at [GameSettings.exclusiveResolution]. */
enum class FullscreenMode(val wire: String) {
    DESKTOP("desktop"),
    EXCLUSIVE("exclusive");

    companion object {
        fun fromWire(value: String?): FullscreenMode =
            entries.firstOrNull { it.wire == value } ?: DESKTOP
    }
}

/** Vertical sync: the renderer's own pacing, or adaptive (tear rather than stutter). */
enum class Vsync(val wire: String) {
    OFF("off"),
    ON("on"),
    ADAPTIVE("adaptive");

    companion object {
        fun fromWire(value: String?): Vsync = entries.firstOrNull { it.wire == value } ?: OFF
    }
}

/** How the picture is fitted to the panel: keep its shape, stretch it, or scale in whole multiples. */
enum class Aspect(val wire: String) {
    KEEP("keep"),
    STRETCH("stretch"),
    INTEGER("integer");

    companion object {
        fun fromWire(value: String?): Aspect = entries.firstOrNull { it.wire == value } ?: KEEP
    }
}

/** The final upscale from the internal resolution to the panel. */
enum class PresentFilter(val wire: String) {
    BILINEAR("bilinear"),
    SHARP("sharp"),
    NEAREST("nearest"),
    FSR("fsr"),
    NIS("nis");

    companion object {
        fun fromWire(value: String?): PresentFilter = entries.firstOrNull { it.wire == value } ?: BILINEAR
    }
}

/** How hard FSR/NIS upscales: native is off, ultra performance is the most aggressive. */
enum class FsrMode(val wire: String) {
    NATIVE("native"),
    QUALITY("quality"),
    BALANCED("balanced"),
    PERFORMANCE("performance"),
    ULTRA_PERFORMANCE("ultraperformance");

    companion object {
        fun fromWire(value: String?): FsrMode = entries.firstOrNull { it.wire == value } ?: QUALITY
    }
}

/** When the HD texture pack is loaded: as each area loads, all of it up front, or as each texture is drawn. */
enum class TextureLoading(val wire: String) {
    STAGE("stage"),
    ALL("all"),
    PLAY("play");

    companion object {
        fun fromWire(value: String?): TextureLoading =
            entries.firstOrNull { it.wire == value } ?: STAGE
    }
}

/** How fast the game's messages print. `NORMAL` is the game's own speed, so it emits no key. */
enum class TextSpeed(val wire: String) {
    NORMAL("normal"),
    FAST("fast"),
    INSTANT("instant");

    companion object {
        fun fromWire(value: String?): TextSpeed = entries.firstOrNull { it.wire == value } ?: NORMAL
    }
}

/** The font the game's text is drawn with: sharp Inter, the disc's own upscaled, or untouched. */
enum class HdText(val wire: String) {
    ON("on"),
    UPSCALED("upscaled"),
    OFF("off");

    companion object {
        fun fromWire(value: String?): HdText = entries.firstOrNull { it.wire == value } ?: ON
    }
}

/** Fast-forward runs while held, or a press turns it on and the next press off. */
enum class FastForwardMode(val wire: String) {
    HOLD("hold"),
    TOGGLE("toggle");

    companion object {
        fun fromWire(value: String?): FastForwardMode =
            entries.firstOrNull { it.wire == value } ?: HOLD
    }
}

/** Which pictures the Quick-moves button prompts use. `AUTO` follows the controller in use. */
enum class ButtonPromptStyle(val wire: String) {
    AUTO("auto"),
    GAMECUBE("gamecube"),
    XBOX("xbox"),
    PLAYSTATION("playstation"),
    STEAM_DECK("steamdeck"),
    NINTENDO("nintendo"),
    KEYBOARD("keyboard");

    companion object {
        fun fromWire(value: String?): ButtonPromptStyle =
            entries.firstOrNull { it.wire == value } ?: AUTO
    }
}

/** With [ButtonPromptStyle.AUTO], what a controller's prompts are drawn as. */
enum class PromptPadStyle(val wire: String) {
    MATCH("match"),
    XBOX("xbox"),
    PLAYSTATION("playstation"),
    STEAM_DECK("steamdeck"),
    NINTENDO("nintendo"),
    GAMECUBE("gamecube");

    companion object {
        fun fromWire(value: String?): PromptPadStyle =
            entries.firstOrNull { it.wire == value } ?: MATCH
    }
}

/** Difficulty levels are raised above the game's own for each trainer, or above the player's strongest. */
enum class DifficultyLevelsFrom(val wire: String) {
    GAME("game"),
    PARTY("party");

    companion object {
        fun fromWire(value: String?): DifficultyLevelsFrom =
            entries.firstOrNull { it.wire == value } ?: GAME
    }
}

/** Split-screen co-op: player 2's hero, the split direction, and what player 1 keeps. */
enum class CoopHero(val wire: String) {
    AUTO("auto"),
    MICHAEL("michael"),
    WES("wes"),
    BRENDAN("brendan"),
    MAY("may"),
    RED("red"),
    LEAF("leaf");

    companion object {
        fun fromWire(value: String?): CoopHero = entries.firstOrNull { it.wire == value } ?: AUTO
    }
}

/** The two halves side by side, or one above the other. */
enum class CoopSplit(val wire: String) {
    SIDE("side"),
    STACKED("stacked");

    companion object {
        fun fromWire(value: String?): CoopSplit = entries.firstOrNull { it.wire == value } ?: SIDE
    }
}

/** Whether the keyboard (a second pad, on Android) keeps player 1 so a lone controller is player 2. */
enum class CoopPads(val wire: String) {
    CONTROLLERS("controllers"),
    KEYBOARD("keyboard");

    companion object {
        fun fromWire(value: String?): CoopPads =
            entries.firstOrNull { it.wire == value } ?: CONTROLLERS
    }
}

/** Each controller its own player, or every controller player 1. */
enum class PadMode(val wire: String) {
    PLAYERS("players"),
    SINGLE("single");

    companion object {
        fun fromWire(value: String?): PadMode = entries.firstOrNull { it.wire == value } ?: PLAYERS
    }
}

/**
 * Which display the game draws on.
 *
 * The desktop's numbering is the *user's* ("Monitor 2" is `monitor2` and reaches the game as display
 * index 1); the Android host resolves the choice to a `Display` id itself, so the wire form is kept
 * exactly as the desktop stores it.
 */
sealed interface DisplayTarget {

    /** The desktop form: `launcher`, `primary`, `monitor2` … `monitor16`. */
    val wire: String

    data object Launcher : DisplayTarget {
        override val wire: String get() = "launcher"
    }

    data object Primary : DisplayTarget {
        override val wire: String get() = "primary"
    }

    data class Monitor(val index: Int) : DisplayTarget {
        override val wire: String get() = "monitor$index"
    }

    companion object {
        const val MIN_MONITOR = 2
        const val MAX_MONITOR = 16

        /** The desktop's own reading of the stored string; anything unrecognised is the launcher's display. */
        fun fromWire(value: String?): DisplayTarget {
            if (value == DisplayTarget.Primary.wire) return DisplayTarget.Primary
            if (value == DisplayTarget.Launcher.wire) return DisplayTarget.Launcher
            val index = value?.removePrefix("monitor")?.toIntOrNull()
            return if (value?.startsWith("monitor") == true && index != null &&
                index in MIN_MONITOR..MAX_MONITOR
            ) {
                DisplayTarget.Monitor(index)
            } else {
                DisplayTarget.Launcher
            }
        }
    }
}

/**
 * The settings, with the desktop's defaults.
 *
 * Every default below is what `normalizeSettings({})` returns, with one exception that is written
 * down rather than hidden: `renderer` is `gles3`, because the shipped Android core has one backend
 * (`docs/ANDROID-GLES3-LIMITS.md`). On the desktop the same field defaults to the platform's first
 * renderer, which on Linux is `vulkan` — a value this device cannot honour.
 */
data class GameSettings(
    // ---- Display (Settings → Display, port.js:501-517) ----
    val widescreen: Widescreen = Widescreen.AUTO,
    val hudEdges: Boolean = true,
    val frameRate: Int = 60,
    val fullscreen: Boolean = false,
    val fullscreenMode: FullscreenMode = FullscreenMode.DESKTOP,
    val exclusiveResolution: String = "desktop",
    val display: DisplayTarget = DisplayTarget.Launcher,
    val vsync: Vsync = Vsync.OFF,
    val aspect: Aspect = Aspect.KEEP,
    val brightness: Int = 100,
    val overlay: Boolean = false,

    // ---- Graphics (Settings → Graphics, port.js:501-529) ----
    val resolution: Int = 4,
    val msaa: Int = 0,
    val fxaa: Boolean = false,
    val anisotropic: Int = 16,
    val sharpen: Int = 0,
    val presentFilter: PresentFilter = PresentFilter.BILINEAR,
    val fsrMode: FsrMode = FsrMode.QUALITY,
    val textures: Boolean = true,
    val hdModels: Boolean = true,
    val textureLoading: TextureLoading = TextureLoading.STAGE,
    val shaderWarmup: Boolean = true,
    val renderer: String = RENDERER_GLES3,

    // ---- Gameplay (Settings → Gameplay, port.js:531-583) ----
    val skipMovies: Boolean = false,
    val textSpeed: TextSpeed = TextSpeed.NORMAL,
    val hdText: HdText = HdText.ON,
    val fastForward: FastForwardMode = FastForwardMode.HOLD,
    val fastForwardSpeed: Int = 4,
    val fastForwardSounds: Boolean = false,
    val muteAlarm: Boolean = false,
    val skipBattleAnimations: Boolean = false,
    val battleSpeed: Double = 1.5,
    val quickMoves: Boolean = true,
    val quickStatus: Boolean = true,
    val saveAnywhere: Boolean = true,
    val companionFps: Boolean = false,
    val buttonPrompts: ButtonPromptStyle = ButtonPromptStyle.AUTO,
    val promptPad: PromptPadStyle = PromptPadStyle.MATCH,
    val shinyShadow: Boolean = true,
    val shinyStarters: Boolean = true,
    val shinyOdds: Int = 8192,
    val prizeMoney: Double = 1.0,
    val pokeCoupons: Double = 1.0,
    val difficultyLevels: Int = 0,
    val difficultyLevelsFrom: DifficultyLevelsFrom = DifficultyLevelsFrom.GAME,
    val difficultyEvolve: Boolean = false,
    val difficultyTeam: Int = 0,
    val difficultyShadows: Int = 0,
    val chooseStarters: Boolean = true,
    val tmNames: Boolean = true,
    val infiniteTms: Boolean = false,
    val premierBalls: Boolean = true,
    val expAll: Boolean = false,
    val expAllShare: Double = 0.5,
    val skipMovePrompt: Boolean = false,
    val healAfterBattle: Boolean = false,
    val cstickMove: Boolean = false,
    val partnerPass: Boolean = true,
    val moveRelearner: Boolean = true,
    val skipMtBattleQuestion: Boolean = false,
    val coop: Boolean = true,
    val coopHero: CoopHero = CoopHero.AUTO,
    val coopSplit: CoopSplit = CoopSplit.SIDE,
    val coopPads: CoopPads = CoopPads.CONTROLLERS,
    val battleLighting: Boolean = true,
    val shadowAura: Boolean = false,
    val pokeSpotPool: Boolean = true,
    val chooseHero: Boolean = true,
    val language: String = "en",

    // ---- Controls (Settings → Controls, port.js:512-515, bindings.js) ----
    val backgroundInput: Boolean = false,
    val padMode: PadMode = PadMode.PLAYERS,
    val keyBindings: Map<String, List<String>> = emptyMap(),
    val padBindings: Map<String, List<String>> = emptyMap(),
    val stickDeadzone: Int = 10,
    val triggerClick: Int = 85,
    val rumbleStrength: Int = 100,

    // ---- Sound (Settings → Sound, port.js:584-587) ----
    val volumeMaster: Int = 100,
    val volumeMusic: Int = 100,
    val volumeEffects: Int = 100,
    val cryVolumeOwn: Boolean = false,
    val volumeCries: Int = 100,

    // ---- Game Boy Advance link (port.js:309-314). Only `gbaTradeAnytime` has an env key. ----
    val gbaAutoPower: Boolean = true,
    val gbaTradeAnytime: Boolean = true,
    val gbaVolume: Int = 100,

    // ---- Randomizer (randomizer.js:72-112). Every field is a bit in COLO_RANDOMIZER. ----
    val randomizer: Boolean = false,
    val randomizerSeed: String = "",
    val randomizerStarters: Boolean = true,
    val randomizerShadow: Boolean = true,
    val randomizerTrainers: Boolean = false,
    val randomizerGifts: Boolean = false,
    val randomizerSimilar: Boolean = true,
    val randomizerNoLegendaries: Boolean = false,
    val randomizerPacks: Boolean = true,
    val randomizerNoRepeats: Boolean = false,
    val randomizerBaseForms: Boolean = false,
    val randomizerGen1: Boolean = true,
    val randomizerGen2: Boolean = true,
    val randomizerGen3: Boolean = true,
    val randomizerGen4: Boolean = true,
    val randomizerGen5: Boolean = true,
    val randomizerGen6: Boolean = true,

    // ---- Later generations (generations.js). No env key: this is the expansion chunk. ----
    val battleRules: Int = 3,
    val generationPokemon: List<Int> = listOf(1, 2, 3),
    val fairyType: Boolean = false,
    val mechanicChanges: Map<String, Boolean> = emptyMap(),
    val learnsets: String = "auto",
    val pbrReplaceAll: Boolean = false
) {

    /** The six picture keys still match a preset, or `CUSTOM`. */
    val graphicsPreset: GraphicsPreset get() = GraphicsPreset.reconcile(this)

    /** These settings with [preset]'s values applied, or unchanged for [GraphicsPreset.CUSTOM]. */
    fun withPreset(preset: GraphicsPreset): GameSettings = preset.applyTo(this)

    companion object {
        /**
         * The renderer's name for the one backend the Android core has. The desktop's value for this
         * field is `vulkan`/`opengl`/`metal`; none of those is built for armv7.
         */
        const val RENDERER_GLES3 = "gles3"

        /** 1×–6×, as the desktop's list. 4× is the desktop default and the sharpest the panel shows. */
        val RESOLUTIONS = 1..6
        val FRAME_RATES = listOf(30, 60, 120)
        val MSAA_LEVELS = listOf(0, 2, 4, 8)
        val ANISOTROPIC_LEVELS = listOf(0, 2, 4, 8, 16)
        val FAST_FORWARD_SPEEDS = listOf(2, 3, 4, 6, 8)

        /** 1 in each; the games' own 8192 first (`port.js:129`). */
        val SHINY_ODDS = listOf(8192, 4096, 1365, 512, 128, 32)

        /** Prize money and Poké Coupons (`port.js:131`). */
        val REWARD_MULTIPLIERS = listOf(1.0, 1.5, 2.0, 3.0, 5.0)

        val DIFFICULTY_LEVELS = listOf(0, 10, 20, 30, 50)
        val DIFFICULTY_TEAMS = listOf(0, 3, 4, 5, 6)
        val DIFFICULTY_SHADOWS = listOf(0, 12, 24, 48)

        /** The level at which a stone/trade/friendship evolution evolves with Evolve on (`port.js:140`). */
        const val DIFFICULTY_EVOLVE_LEVEL = 35
    }
}

/**
 * The five graphics presets, and `Custom` when the six picture keys match none of them.
 *
 * Copied from `orre-launcher/src/presets.js:12-30`. `STEAM_DECK` is kept under its desktop name
 * because the file is shared with the desktop; a "Handheld" preset for this device is a UI addition
 * (`04-feature-parity.md` P0-3) that sets the same six keys, so it needs nothing here.
 */
enum class GraphicsPreset(
    val id: String,
    val label: String,
    val resolution: Int? = null,
    val msaa: Int? = null,
    val fxaa: Boolean? = null,
    val anisotropic: Int? = null,
    val sharpen: Int? = null,
    val presentFilter: PresentFilter? = null,
    val widescreen: Widescreen? = null,
    val fullscreen: Boolean? = null
) {
    LOW("low", "Low", 1, 0, false, 0, 0, PresentFilter.BILINEAR),
    MEDIUM("medium", "Medium", 2, 0, true, 4, 0, PresentFilter.BILINEAR),
    HIGH("high", "High", 3, 4, true, 8, 0, PresentFilter.BILINEAR),
    ULTRA("ultra", "Ultra", 4, 8, true, 16, 0, PresentFilter.BILINEAR),
    STEAM_DECK(
        "steamdeck", "Steam Deck", 2, 0, true, 4, 0, PresentFilter.BILINEAR,
        widescreen = Widescreen.WIDE_16_10, fullscreen = true
    ),
    CUSTOM("custom", "Custom");

    /** True when [settings] still holds exactly what this preset sets. */
    fun matches(settings: GameSettings): Boolean = when (this) {
        CUSTOM -> false
        LOW, MEDIUM, HIGH, ULTRA, STEAM_DECK ->
            settings.resolution == resolution && settings.msaa == msaa && settings.fxaa == fxaa &&
                settings.anisotropic == anisotropic && settings.sharpen == sharpen &&
                settings.presentFilter == presentFilter &&
                (widescreen == null || settings.widescreen == widescreen) &&
                (fullscreen == null || settings.fullscreen == fullscreen)
    }

    /** These settings with this preset's values, or unchanged for [CUSTOM]. */
    fun applyTo(settings: GameSettings): GameSettings = when (this) {
        CUSTOM -> settings
        LOW, MEDIUM, HIGH, ULTRA, STEAM_DECK -> settings.copy(
            resolution = resolution ?: settings.resolution,
            msaa = msaa ?: settings.msaa,
            fxaa = fxaa ?: settings.fxaa,
            anisotropic = anisotropic ?: settings.anisotropic,
            sharpen = sharpen ?: settings.sharpen,
            presentFilter = presentFilter ?: settings.presentFilter,
            widescreen = widescreen ?: settings.widescreen,
            fullscreen = fullscreen ?: settings.fullscreen
        )
    }

    companion object {
        /** The preset these settings still match, else [CUSTOM] (`presets.js:40-43`). */
        fun reconcile(settings: GameSettings): GraphicsPreset =
            entries.firstOrNull { it != CUSTOM && it.matches(settings) } ?: CUSTOM

        fun fromId(id: String?): GraphicsPreset = entries.firstOrNull { it.id == id } ?: CUSTOM
    }
}

/**
 * Controller and keyboard bindings, in the port's own file format.
 *
 * `host/pad.cpp` reads one `CONTROL = KEY … PAD_…` line per control from the file named by
 * `COLO_BINDINGS`. Only the controls a player changed are kept, so the game's own layout survives
 * for everything else (`bindings.js:86-121`, copied here rather than re-derived).
 */
object ControllerBindings {

    /** Every control the game reads (`bindings.js:10-23`), in its order. */
    val CONTROLS = listOf(
        "STICK_UP", "STICK_DOWN", "STICK_LEFT", "STICK_RIGHT", "HALF_TILT",
        "A", "B", "X", "Y", "Z", "L", "R", "START",
        "CSTICK_UP", "CSTICK_DOWN", "CSTICK_LEFT", "CSTICK_RIGHT",
        "DPAD_UP", "DPAD_DOWN", "DPAD_LEFT", "DPAD_RIGHT",
        "FAST_FORWARD", "GBA"
    )

    /** The controller buttons the game knows (`kPadButtons` in `pad.cpp`). */
    val PAD_BUTTONS = listOf(
        "PAD_A", "PAD_B", "PAD_X", "PAD_Y", "PAD_LB", "PAD_RB", "PAD_LT", "PAD_RT",
        "PAD_BACK", "PAD_START", "PAD_LSTICK", "PAD_RSTICK",
        "PAD_DPUP", "PAD_DPDOWN", "PAD_DPLEFT", "PAD_DPRIGHT", "PAD_GUIDE"
    )

    /** `kMaxKeys` / `kMaxPad` in `pad.cpp`. */
    const val MAX_KEYS = 8
    const val MAX_PADS = 4

    /** The key names the game's `kKeys` table has (`bindings.js:33-45`). */
    val KEYS: Set<String> = buildSet {
        addAll(
            listOf(
                "ENTER", "ESCAPE", "BACKSPACE", "TAB", "SPACE", "MINUS", "EQUALS", "LBRACKET",
                "RBRACKET", "SEMICOLON", "APOSTROPHE", "COMMA", "PERIOD", "SLASH",
                "UP", "DOWN", "LEFT", "RIGHT",
                "KP_DIVIDE", "KP_MULTIPLY", "KP_MINUS", "KP_PLUS", "KP_ENTER",
                "LCTRL", "LSHIFT", "LALT", "RCTRL", "RSHIFT", "RALT"
            )
        )
        ('A'..'Z').forEach { add(it.toString()) }
        ('0'..'9').forEach {
            add(it.toString())
            add("KP_$it")
        }
        (1..12).forEach { add("F$it") }
    }

    /** The game's built-in keys (`bindings.txt` in the port), used to decide what counts as a change. */
    val DEFAULT_KEYS: Map<String, List<String>> = mapOf(
        "A" to listOf("SPACE", "X"),
        "B" to listOf("LSHIFT", "C"),
        "X" to listOf("V"),
        "Y" to listOf("F"),
        "Z" to listOf("Z"),
        "L" to listOf("Q"),
        "R" to listOf("E"),
        "START" to listOf("ENTER"),
        "DPAD_UP" to listOf("1"),
        "DPAD_DOWN" to listOf("2"),
        "DPAD_LEFT" to listOf("3"),
        "DPAD_RIGHT" to listOf("4"),
        "STICK_UP" to listOf("W", "UP"),
        "STICK_DOWN" to listOf("S", "DOWN"),
        "STICK_LEFT" to listOf("A", "LEFT"),
        "STICK_RIGHT" to listOf("D", "RIGHT"),
        "CSTICK_UP" to listOf("I"),
        "CSTICK_DOWN" to listOf("K"),
        "CSTICK_LEFT" to listOf("J"),
        "CSTICK_RIGHT" to listOf("L"),
        "HALF_TILT" to listOf("LCTRL"),
        "FAST_FORWARD" to listOf("TAB"),
        "GBA" to listOf("G")
    )

    /** The game's built-in controller layout; controls absent here have no button by default. */
    val DEFAULT_PADS: Map<String, List<String>> = mapOf(
        "A" to listOf("PAD_A"),
        "B" to listOf("PAD_B"),
        "X" to listOf("PAD_X"),
        "Y" to listOf("PAD_Y"),
        "Z" to listOf("PAD_RB"),
        "L" to listOf("PAD_LT"),
        "R" to listOf("PAD_RT"),
        "START" to listOf("PAD_START"),
        "DPAD_UP" to listOf("PAD_DPUP"),
        "DPAD_DOWN" to listOf("PAD_DPDOWN"),
        "DPAD_LEFT" to listOf("PAD_DPLEFT"),
        "DPAD_RIGHT" to listOf("PAD_DPRIGHT"),
        "FAST_FORWARD" to listOf("PAD_LB+PAD_RB"),
        "GBA" to listOf("PAD_BACK")
    )

    /** True for `PAD_A`, or for two different buttons held together as `PAD_LB+PAD_RB`. */
    fun validPad(item: String): Boolean {
        val parts = item.split("+")
        return parts.size <= 2 && parts.all { it in PAD_BUTTONS } && parts.toSet().size == parts.size
    }

    /** Only the controls whose keys differ from the defaults, each a list of known keys (`bindings.js:86-95`). */
    fun normalizeKeys(input: Map<String, List<String>>): Map<String, List<String>> {
        val result = LinkedHashMap<String, List<String>>()
        for (control in CONTROLS) {
            val keys = input[control]?.filter { it in KEYS }?.distinct()?.take(MAX_KEYS)
                ?: continue
            if (keys.joinToString(" ") != (DEFAULT_KEYS[control] ?: emptyList()).joinToString(" ")) {
                result[control] = keys
            }
        }
        return result
    }

    /** Only the controls whose controller buttons differ from the defaults (`bindings.js:100-109`). */
    fun normalizePads(input: Map<String, List<String>>): Map<String, List<String>> {
        val result = LinkedHashMap<String, List<String>>()
        for (control in CONTROLS) {
            val pads = input[control]?.filter { validPad(it) }?.distinct()?.take(MAX_PADS)
                ?: continue
            if (pads.isEmpty()) continue
            if (pads.joinToString(" ") != (DEFAULT_PADS[control] ?: emptyList()).joinToString(" ")) {
                result[control] = pads
            }
        }
        return result
    }

    /** True when there is nothing to tell the game, so `COLO_BINDINGS` is not sent at all. */
    fun isEmpty(keyBindings: Map<String, List<String>>, padBindings: Map<String, List<String>>): Boolean =
        keyBindings.isEmpty() && padBindings.isEmpty()

    /** The file `COLO_BINDINGS` names: every control's keys, and the buttons of the controls changed. */
    fun fileText(
        keyBindings: Map<String, List<String>>,
        padBindings: Map<String, List<String>> = emptyMap()
    ): String = buildString {
        appendLine("# Written by Colosseum for Android from Settings → Controls.")
        appendLine("# Changes here are replaced on the next launch.")
        for (control in CONTROLS) {
            val keys = keyBindings[control] ?: DEFAULT_KEYS[control] ?: emptyList()
            val pads = padBindings[control] ?: emptyList()
            append(control).append(" =")
            for (item in keys + pads) append(' ').append(item)
            append('\n')
        }
    }
}
