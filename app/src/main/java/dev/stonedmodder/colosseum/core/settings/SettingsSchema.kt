/*
 * The settings file: what it says, and the environment it turns into.
 *
 * Android does not propagate a parent's environment into the SDL process — measured, twice: an
 * exported `COLO_COMPANION` never arrived (`core/data/AppContainer.kt:62-72`), and `SdlGameActivity`
 * passes no arguments at all (`SdlGameActivity.kt:31`). So the desktop's `buildEnvironment`
 * (`orre-launcher/src/port.js:492-596`), which returns a map of 29 always-sent variables plus up to
 * thirty more, becomes a **file** both sides agree on: `files/game-settings.json`, read by the core
 * once, before it boots, and applied with `setenv` one key at a time.
 *
 * The file has two halves and they are not redundant:
 *
 *  - `env` is the contract with the core. It is exactly the map `buildEnvironment` would have
 *    returned, so the C side is a loop and nothing else — no clamping, no defaults, no knowledge of
 *    what a "preset" is. A key that is absent is *unset*, which is the game's own default; that is
 *    how the desktop expresses "the player changed nothing", and it is preserved here.
 *  - `settings` is the same choice as a typed model, so the launcher can read back what it wrote and
 *    can keep the fields that have no environment key (`graphicsPreset`, `generationPokemon`, the
 *    GBA link's own switches). It is also what a future desktop launcher could import.
 *
 * `env` is only ever produced by [SettingsSchema.toEnvironment], from `settings`, so the two cannot
 * drift while this app is the writer. A hand edit of one half does not update the other; the next
 * save rewrites both.
 */

package dev.stonedmodder.colosseum.core.settings

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.security.SecureRandom
import java.util.Locale
import kotlin.math.round

/**
 * `JsonObjectBuilder.put` only accepts a [JsonElement], so every primitive written while building
 * the settings document needs wrapping. One overload keeps the call sites readable and keeps the
 * primitive's type intact (a Boolean must stay a JSON boolean, not the string "true").
 */
private fun JsonObjectBuilder.put(key: String, value: Any?) {
    put(key, when (value) {
        null -> JsonNull
        is JsonElement -> value
        is Boolean -> JsonPrimitive(value)
        is Number -> JsonPrimitive(value)
        else -> JsonPrimitive(value.toString())
    })
}

/**
 * Where the settings point the core, on this device.
 *
 * The desktop's `buildEnvironment` takes a port root and a user-data folder and builds paths from
 * them; on Android every path is inside the app's private storage, and the only ones that matter are
 * the texture folders, the language pack, the bindings file and the file the game writes its own
 * changes to. Passing them in (rather than reading `filesDir` inside the schema) is what keeps this
 * file testable on the JVM with a temporary directory and no `Context`.
 *
 * @property texturePacks the HD texture folders the core searches, in priority order. The desktop
 *   passes the *parent* of the pack folder (`mods/textures`), not the pack itself, because the core
 *   walks the folder; on Android that is `files/textures`.
 * @property customTextures a Dolphin-format custom texture folder, searched before the HD pack.
 * @property languagePacksDir the folder holding one directory per language code.
 * @property bindingsFile the file `COLO_BINDINGS` names; written by [SettingsChannel].
 * @property promptsDir the folder holding the button-prompt PNG strips (`SMS_BUTTON_PROMPT_DIR`).
 * @property gameChangesFile the file `COLO_SETTINGS_SAVE` names: the game writes its own Settings
 *   changes there and the launcher reads them back.
 * @property randomizerLog where the game writes a randomized run's spoiler log.
 */
data class SettingsPaths(
    val filesDir: File,
    val texturePacks: List<File> = emptyList(),
    val customTextures: File? = null,
    val languagePacksDir: File? = null,
    val bindingsFile: File? = null,
    val promptsDir: File? = null,
    val gameChangesFile: File? = null,
    val randomizerLog: File? = null
) {
    companion object {
        /** Every path this app uses, all under `filesDir` (which is what SDL calls the internal storage path). */
        fun forApp(filesDir: File): SettingsPaths = SettingsPaths(
            filesDir = filesDir,
            texturePacks = listOf(File(filesDir, "textures")),
            customTextures = null,
            languagePacksDir = File(filesDir, "language"),
            bindingsFile = File(filesDir, "game-bindings.txt"),
            promptsDir = File(filesDir, "prompts"),
            gameChangesFile = File(filesDir, "game-settings-save.json"),
            randomizerLog = File(filesDir, "randomizer-spoiler.txt")
        )
    }
}

/**
 * What the native core can do, for the settings that only make sense where a feature exists.
 *
 * The desktop derives these from the game it is launching (`onlineFeatures(root)`, `games.supports`);
 * on Android there is one game and one core, so they are constants — but they are passed rather than
 * assumed, because `COLO_RANDOMIZER`'s bit layout is a claim about the core, and a bit the core does
 * not know would change a run instead of being ignored.
 *
 * @property laterGenerations the core understands Generation 4+ species (the expansion chunk is built).
 * @property gen6Randomizer the core can randomize into Generations 5 and 6.
 * @property packPokemon Pokémon packs exist, so the randomizer may draw from them.
 * @property noRepeats the core knows the no-repeats option (stamp byte 7).
 * @property baseForms the core knows the first-forms-only option.
 * @property spread the core spreads similar-strength choices.
 */
data class RandomizerCapabilities(
    val laterGenerations: Boolean = false,
    val gen6Randomizer: Boolean = false,
    val packPokemon: Boolean = false,
    val noRepeats: Boolean = false,
    val baseForms: Boolean = false,
    val spread: Boolean = false
)

/**
 * The schema: sanitising, encoding, decoding, and the environment the core reads.
 *
 * Nothing here touches Android, so every claim in `docs/android-port/09-settings-contract.md` is
 * asserted by a JVM test rather than by a device run.
 */
object SettingsSchema {

    /** The file format's version. Bumped only when a key changes meaning, never when one is added. */
    const val VERSION = 1
    private const val DEFAULT_BATTLE_SPEED = 1.5

    /** The name of the file inside `filesDir`, as both sides spell it. */
    const val FILE_NAME = "game-settings.json"

    private val JSON = Json { prettyPrint = true }

    private val EXCLUSIVE_RESOLUTION = Regex("^\\d{3,5}x\\d{3,5}$")
    private val SEED = Regex("^[0-9A-F]{1,8}$")

    // ------------------------------------------------------------------ sanitising

    /**
     * Every value inside the set the desktop accepts, and every default where it is not.
     *
     * The desktop clamps in `normalizeSettings` and `bindings.normalize`; this is the same work done
     * once, on the way in and on the way out, so a hand-edited or downgraded file can never put a
     * value into the environment that the core has never seen. A field that cannot be read keeps its
     * default and loses nothing else — the same rule `SettingsStore` follows for launcher settings.
     *
     * @param seedSource where a seed comes from when the randomizer is on and none was chosen. The
     *   desktop generates one in `randomizer.normalize`; injected here so a test can be deterministic.
     */
    fun sanitize(
        input: GameSettings,
        seedSource: () -> String = { newRandomizerSeed() }
    ): GameSettings {
        val generations = input.generationPokemon.filter { it in 1..6 }.distinct().sorted()
        var sanitized = input.copy(
            frameRate = input.frameRate.takeIf { it in GameSettings.FRAME_RATES } ?: 60,
            fullscreenMode = input.fullscreenMode,
            exclusiveResolution = input.exclusiveResolution
                .takeIf { EXCLUSIVE_RESOLUTION.matches(it) } ?: "desktop",
            vsync = input.vsync,
            aspect = input.aspect,
            brightness = input.brightness.coerceIn(50, 200),
            resolution = input.resolution.takeIf { it in GameSettings.RESOLUTIONS } ?: 4,
            msaa = input.msaa.takeIf { it in GameSettings.MSAA_LEVELS } ?: 0,
            anisotropic = input.anisotropic.takeIf { it in GameSettings.ANISOTROPIC_LEVELS } ?: 16,
            sharpen = input.sharpen.coerceIn(0, 100),
            fastForwardSpeed = input.fastForwardSpeed.takeIf { it in GameSettings.FAST_FORWARD_SPEEDS } ?: 4,
            battleSpeed = round(input.battleSpeed.coerceIn(1.0, 5.0) * 10) / 10,
            shinyOdds = input.shinyOdds.takeIf { it in GameSettings.SHINY_ODDS } ?: 8192,
            prizeMoney = input.prizeMoney.takeIf { it in GameSettings.REWARD_MULTIPLIERS } ?: 1.0,
            pokeCoupons = input.pokeCoupons.takeIf { it in GameSettings.REWARD_MULTIPLIERS } ?: 1.0,
            difficultyLevels = input.difficultyLevels.takeIf { it in GameSettings.DIFFICULTY_LEVELS } ?: 0,
            difficultyTeam = input.difficultyTeam.takeIf { it in GameSettings.DIFFICULTY_TEAMS } ?: 0,
            difficultyShadows = input.difficultyShadows.takeIf { it in GameSettings.DIFFICULTY_SHADOWS } ?: 0,
            expAllShare = round(input.expAllShare.coerceIn(0.05, 1.0) * 20) / 20,
            stickDeadzone = input.stickDeadzone.coerceIn(0, 50),
            triggerClick = input.triggerClick.coerceIn(10, 100),
            rumbleStrength = input.rumbleStrength.coerceIn(0, 100),
            keyBindings = ControllerBindings.normalizeKeys(input.keyBindings),
            padBindings = ControllerBindings.normalizePads(input.padBindings),
            volumeMaster = input.volumeMaster.coerceIn(0, 100),
            volumeMusic = input.volumeMusic.coerceIn(0, 100),
            volumeEffects = input.volumeEffects.coerceIn(0, 100),
            volumeCries = input.volumeCries.coerceIn(0, 100),
            gbaVolume = input.gbaVolume.coerceIn(0, 100),
            randomizerSeed = input.randomizerSeed.trim().uppercase(Locale.ROOT)
                .takeIf { SEED.matches(it) }?.padStart(8, '0') ?: "",
            generationPokemon = generations
        )
        // A run needs at least one generation; the desktop turns them all back on rather than
        // silently randomizing nothing (randomizer.js:88-89).
        if (!(sanitized.randomizerGen1 || sanitized.randomizerGen2 || sanitized.randomizerGen3 ||
                sanitized.randomizerGen4 || sanitized.randomizerGen5 || sanitized.randomizerGen6)
        ) {
            sanitized = sanitized.copy(
                randomizerGen1 = true, randomizerGen2 = true, randomizerGen3 = true,
                randomizerGen4 = true, randomizerGen5 = true, randomizerGen6 = true
            )
        }
        if (sanitized.randomizer && sanitized.randomizerSeed.isEmpty()) {
            sanitized = sanitized.copy(randomizerSeed = seedSource())
        }
        return sanitized
    }

    /** Eight upper-case hex characters, the form the game's stamp holds (`randomizer.js:62-64`). */
    fun newRandomizerSeed(): String {
        val bytes = ByteArray(4)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { String.format(Locale.ROOT, "%02X", it.toInt() and 0xFF) }
    }

    // ------------------------------------------------------------------ environment

    /**
     * The map the core applies with `setenv`, in the desktop's own order.
     *
     * Read `port.js:492-596` beside this function: the always-sent block is the desktop's keys in the
     * desktop's order — including the four the desktop sets unconditionally outside the object
     * literal (`COLO_SHADOW_AURA`, `COLO_COOP`, `SMS_BUTTON_PROMPTS`, `SMS_BUTTON_PROMPT_PAD`) — and
     * each `if` below is the corresponding `if` there. The three deliberate differences are named in
     * the contract document and repeated here:
     *
     *  - `COLO_DISC` is not in the file. The core already computes it (`colo_android_disc()`), and
     *    the file must not be able to point the core at a disc the launcher has not verified.
     *  - `SDL_ENABLE_SCREEN_KEYBOARD` is sent, as the desktop sends it, because SDL's window can
     *    raise the system keyboard over the game.
     *  - `SMS_GX_BACKEND` is `gles3`: there is one backend on this device.
     */
    fun toEnvironment(
        settings: GameSettings,
        paths: SettingsPaths,
        capabilities: RandomizerCapabilities = RandomizerCapabilities()
    ): LinkedHashMap<String, String> {
        val env = LinkedHashMap<String, String>()

        env["SDL_ENABLE_SCREEN_KEYBOARD"] = "0"
        env["SMS_GX_BACKEND"] = settings.renderer
        env["SMS_GX_SCALE"] = settings.resolution.toString()
        env["COLO_FPS"] = settings.frameRate.toString()
        env["COLO_WIDESCREEN"] = settings.widescreen.wire
        env["COLO_WIDESCREEN_HUD"] = if (settings.hudEdges) "edges" else "center"
        env["SMS_FULLSCREEN"] = when {
            !settings.fullscreen -> "0"
            settings.fullscreenMode == FullscreenMode.EXCLUSIVE -> "exclusive"
            else -> "1"
        }
        env["SMS_FULLSCREEN_TYPE"] =
            if (settings.fullscreenMode == FullscreenMode.EXCLUSIVE) "exclusive" else "desktop"
        env["SMS_VSYNC"] = when (settings.vsync) {
            Vsync.ADAPTIVE -> "adaptive"
            Vsync.ON -> "1"
            Vsync.OFF -> "0"
        }
        env["SMS_OVERLAY"] = if (settings.overlay) "1" else "0"
        env["COLO_BACKGROUND_INPUT"] = if (settings.backgroundInput) "1" else "0"
        env["COLO_PADS"] = settings.padMode.wire
        env["COLO_STICK_DEADZONE"] = settings.stickDeadzone.toString()
        env["COLO_TRIGGER_CLICK"] = settings.triggerClick.toString()
        env["COLO_RUMBLE"] = if (settings.rumbleStrength == 0) "0" else "1"
        env["COLO_RUMBLE_STRENGTH"] = settings.rumbleStrength.toString()
        env["SMS_MSAA"] = settings.msaa.toString()
        env["SMS_FXAA"] = if (settings.fxaa) "1" else "0"
        env["SMS_ANISO"] = settings.anisotropic.toString()
        env["SMS_SHARPEN"] = settings.sharpen.toString()
        env["SMS_GAMMA"] = String.format(Locale.ROOT, "%.2f", settings.brightness / 100.0)
        env["SMS_ASPECT"] = settings.aspect.wire
        env["SMS_PRESENT_FILTER"] = settings.presentFilter.wire
        env["SMS_FSR_MODE"] = settings.fsrMode.wire
        // The game splits the list at ';'. An empty list is the string "0", which the core reads as
        // "no packs" — that is what turns the HD-texture switch from a placebo into a switch.
        env["SMS_TEXTURE_PACKS"] = texturePackFolders(settings, paths).joinToString(";").ifEmpty { "0" }
        env["SMS_TEXTURE_PACK_PRELOAD"] = when (settings.textureLoading) {
            TextureLoading.ALL -> "all"
            TextureLoading.PLAY -> "0"
            TextureLoading.STAGE -> "1"
        }
        env["SMS_TEXTURE_PACK_MB"] = "3000"
        env["SMS_GX_SHADER_WARMUP"] = if (settings.shaderWarmup) "1" else "0"

        // --- the conditional half: an absent key is the game's own default ---
        if (settings.skipMovies) env["COLO_SKIP_MOVIES"] = "1"
        if (settings.textSpeed != TextSpeed.NORMAL) env["COLO_TEXT_SPEED"] = settings.textSpeed.wire
        if (settings.fastForward == FastForwardMode.TOGGLE) env["COLO_FAST_FORWARD"] = "toggle"
        if (settings.fastForwardSpeed != 4) {
            env["COLO_FAST_FORWARD_SPEED"] = settings.fastForwardSpeed.toString()
        }
        if (settings.fastForwardSounds) env["COLO_FAST_FORWARD_SOUND"] = "1"
        if (settings.muteAlarm) env["COLO_MUTE_ALARM"] = "1"
        randomizerEnvironment(settings, capabilities)?.let { env["COLO_RANDOMIZER"] = it }
        if (!settings.hdModels) env["COLO_HD_MODELS"] = "0"
        if (!settings.shinyShadow) env["COLO_SHINY_SHADOW"] = "0"
        if (!settings.shinyStarters) env["COLO_SHINY_STARTERS"] = "0"
        if (settings.shinyOdds != 8192) env["COLO_SHINY_ODDS"] = settings.shinyOdds.toString()
        if (settings.prizeMoney != 1.0) env["COLO_PRIZE_MONEY"] = decimal(settings.prizeMoney)
        if (settings.pokeCoupons != 1.0) env["COLO_POKE_COUPONS"] = decimal(settings.pokeCoupons)
        // LEVELS:EVOLVE:TEAM:SHADOWS:PARTY — absent when every one of them is off.
        if (settings.difficultyLevels != 0 || settings.difficultyEvolve ||
            settings.difficultyTeam != 0 || settings.difficultyShadows != 0
        ) {
            env["COLO_DIFFICULTY"] = listOf(
                settings.difficultyLevels,
                if (settings.difficultyEvolve) GameSettings.DIFFICULTY_EVOLVE_LEVEL else 0,
                settings.difficultyTeam,
                settings.difficultyShadows,
                if (settings.difficultyLevelsFrom == DifficultyLevelsFrom.PARTY) 1 else 0
            ).joinToString(":")
        }
        if (!settings.chooseStarters) env["COLO_CHOOSE_STARTERS"] = "0"
        if (!settings.tmNames) env["COLO_TM_NAMES"] = "0"
        if (settings.infiniteTms) env["COLO_INFINITE_TMS"] = "1"
        if (settings.premierBalls) env["COLO_PREMIER_BALLS"] = "1"
        if (settings.expAll) {
            env["COLO_EXP_ALL"] = String.format(Locale.ROOT, "%.2f", settings.expAllShare)
        }
        if (settings.skipMovePrompt) env["COLO_SKIP_MOVE_PROMPT"] = "1"
        if (settings.healAfterBattle) env["COLO_HEAL_AFTER_BATTLE"] = "1"
        if (settings.cstickMove) env["COLO_CSTICK_MOVE"] = "1"
        if (!settings.partnerPass) env["COLO_PARTNER_PASS"] = "0"
        if (settings.skipMtBattleQuestion) env["COLO_SKIP_MT_BATTLE_QUESTION"] = "1"
        if (!settings.gbaTradeAnytime) env["COLO_GBA_TRADE_ANYTIME"] = "0"
        if (!settings.battleLighting) env["COLO_BATTLE_LIGHT"] = "0"
        // Said either way: unset is off in the game, but was on in the Beta builds before it changed.
        env["COLO_SHADOW_AURA"] = if (settings.shadowAura) "1" else "0"
        if (!settings.pokeSpotPool) env["COLO_POKESPOT_POOL"] = "0"
        if (!settings.chooseHero) env["COLO_CHOOSE_HERO"] = "0"
        env["COLO_COOP"] = if (settings.coop) "1" else "0"
        if (settings.coopHero != CoopHero.AUTO) env["COLO_COOP_HERO"] = settings.coopHero.wire
        if (settings.coopSplit == CoopSplit.STACKED) env["COLO_COOP_SPLIT"] = "stacked"
        if (settings.coopPads == CoopPads.KEYBOARD) env["COLO_COOP_PADS"] = "keyboard"
        if (settings.skipBattleAnimations) {
            env["COLO_BATTLE_SPEED"] = "skip"
        } else if (settings.battleSpeed != DEFAULT_BATTLE_SPEED) {
            // 1.5 is the launcher's default, so writing it would put a default setting in the file;
            // only a value the player actually changed belongs there.
            env["COLO_BATTLE_SPEED"] = decimal(settings.battleSpeed)
        }
        if (settings.quickMoves) env["COLO_QUICK_MOVES"] = "1"
        if (settings.quickStatus) env["COLO_FAST_STATUS"] = "1"
        if (!settings.saveAnywhere) env["COLO_SAVE_ANYWHERE"] = "0"
        if (settings.companionFps) env["COLO_COMPANION_FPS"] = "1"
        env["SMS_BUTTON_PROMPTS"] = settings.buttonPrompts.wire
        env["SMS_BUTTON_PROMPT_PAD"] = settings.promptPad.wire
        if (settings.hdText != HdText.ON) {
            env["COLO_HD_TEXT"] = if (settings.hdText == HdText.OFF) "0" else "upscaled"
        }
        if (settings.volumeMaster != 100) env["COLO_VOLUME"] = settings.volumeMaster.toString()
        if (settings.volumeMusic != 100) env["COLO_MUSIC_VOLUME"] = settings.volumeMusic.toString()
        if (settings.volumeEffects != 100) env["COLO_SFX_VOLUME"] = settings.volumeEffects.toString()
        if (settings.cryVolumeOwn) env["COLO_CRY_VOLUME"] = settings.volumeCries.toString()
        if (EXCLUSIVE_RESOLUTION.matches(settings.exclusiveResolution)) {
            env["SMS_FULLSCREEN_MODE"] = settings.exclusiveResolution
        }
        when (val display = settings.display) {
            is DisplayTarget.Primary -> env["SMS_DISPLAY"] = "0"
            is DisplayTarget.Monitor -> env["SMS_DISPLAY"] = (display.index - 1).toString()
            is DisplayTarget.Launcher -> Unit
        }

        // --- keys the desktop sets at spawn rather than in buildEnvironment (main.js:2168-2200) ---
        val languageFolder = paths.languagePacksDir?.let { File(it, settings.language) }
        if (settings.language != "en" && languageFolder != null && languageFolder.isDirectory) {
            env["COLO_LANGUAGE"] = languageFolder.absolutePath
        }
        if (!ControllerBindings.isEmpty(settings.keyBindings, settings.padBindings)) {
            paths.bindingsFile?.let { env["COLO_BINDINGS"] = it.absolutePath }
        }
        if (paths.promptsDir?.isDirectory == true) {
            env["SMS_BUTTON_PROMPT_DIR"] = paths.promptsDir.absolutePath
        }
        paths.gameChangesFile?.let { env["COLO_SETTINGS_SAVE"] = it.absolutePath }
        if (env.containsKey("COLO_RANDOMIZER")) {
            paths.randomizerLog?.let { env["COLO_RANDOMIZER_LOG"] = it.absolutePath }
        }
        return env
    }

    /**
     * `COLO_RANDOMIZER` for these settings — `SEED:OPTIONS:GENERATIONS` — or null for a normal game.
     *
     * Copied from `randomizer.js:116-136`, including the two conditions that are easy to get wrong:
     * the run needs at least one of starters/Shadow/trainers/gifts (`options & 15`), and options the
     * core does not know are cleared rather than sent, because a bit it ignores is harmless but a bit
     * it half-knows changes the run.
     */
    fun randomizerEnvironment(
        settings: GameSettings,
        capabilities: RandomizerCapabilities = RandomizerCapabilities()
    ): String? {
        var options = 0
        if (settings.randomizerStarters) options = options or 1
        if (settings.randomizerShadow) options = options or 2
        if (settings.randomizerTrainers) options = options or 4
        if (settings.randomizerGifts) options = options or 8
        if (settings.randomizerSimilar) options = options or 16
        if (settings.randomizerNoLegendaries) options = options or 32
        if (settings.randomizerPacks && capabilities.packPokemon) options = options or 64
        if (settings.randomizerNoRepeats && capabilities.noRepeats) options = options or 128
        if (settings.randomizerBaseForms && capabilities.baseForms) options = options or 256
        if (capabilities.spread && (options and 16) != 0) options = options or 512
        if (!settings.randomizer || settings.randomizerSeed.isEmpty() || (options and 15) == 0) {
            return null
        }
        var mask = 7
        if (capabilities.laterGenerations && 4 in settings.generationPokemon) mask = mask or 8
        if (capabilities.gen6Randomizer && 6 in settings.generationPokemon) mask = mask or 16 or 32
        var generations = 0
        if (settings.randomizerGen1) generations = generations or 1
        if (settings.randomizerGen2) generations = generations or 2
        if (settings.randomizerGen3) generations = generations or 4
        if (settings.randomizerGen4) generations = generations or 8
        if (settings.randomizerGen5) generations = generations or 16
        if (settings.randomizerGen6) generations = generations or 32
        generations = generations and mask
        if (generations == 0) generations = 7
        return "${settings.randomizerSeed}:$options:$generations"
    }

    /** The texture folders the core searches, first match wins (`port.js:444-451`). */
    private fun texturePackFolders(settings: GameSettings, paths: SettingsPaths): List<String> {
        val folders = ArrayList<String>(3)
        paths.customTextures?.let { if (it.isDirectory) folders += it.absolutePath }
        if (settings.textures) folders += paths.texturePacks.map { it.absolutePath }
        return folders
    }

    /** `1`, `1.5`, `3` — the way JavaScript's `String(number)` writes these, not `1.0`. */
    private fun decimal(value: Double): String {
        val tenths = round(value * 10) / 10
        return if (tenths == kotlin.math.floor(tenths)) {
            tenths.toLong().toString()
        } else {
            String.format(Locale.ROOT, "%.1f", tenths)
        }
    }

    // ------------------------------------------------------------------ encoding

    /**
     * The whole file: `version`, `env`, `settings`.
     *
     * `env` first, because that is the half a reader on the native side opens, and `settings` second
     * because it is the half a human reads. Both are deterministic (insertion order, `Locale.ROOT`
     * number formatting), so a test can compare bytes.
     */
    fun encode(
        settings: GameSettings,
        paths: SettingsPaths,
        capabilities: RandomizerCapabilities = RandomizerCapabilities()
    ): String = JSON.encodeToString(
        JsonObject.serializer(),
        buildJsonObject {
            put("version", VERSION)
            put(
                "env",
                buildJsonObject {
                    for ((key, value) in toEnvironment(settings, paths, capabilities)) put(key, value)
                }
            )
            put("settings", encodeSettings(settings))
        }
    )

    /** The `settings` half on its own, as the desktop's own key names. */
    fun encodeSettings(settings: GameSettings): JsonObject = buildJsonObject {
        // display
        put("widescreen", settings.widescreen.wire)
        put("hudEdges", settings.hudEdges)
        put("frameRate", settings.frameRate)
        put("fullscreen", settings.fullscreen)
        put("fullscreenMode", settings.fullscreenMode.wire)
        put("exclusiveResolution", settings.exclusiveResolution)
        put("display", settings.display.wire)
        put("vsync", settings.vsync.wire)
        put("aspect", settings.aspect.wire)
        put("brightness", settings.brightness)
        put("overlay", settings.overlay)
        // graphics
        put("resolution", settings.resolution)
        put("msaa", settings.msaa)
        put("fxaa", settings.fxaa)
        put("anisotropic", settings.anisotropic)
        put("sharpen", settings.sharpen)
        put("presentFilter", settings.presentFilter.wire)
        put("fsrMode", settings.fsrMode.wire)
        put("textures", settings.textures)
        put("hdModels", settings.hdModels)
        put("textureLoading", settings.textureLoading.wire)
        put("shaderWarmup", settings.shaderWarmup)
        put("renderer", settings.renderer)
        put("graphicsPreset", settings.graphicsPreset.id)
        // gameplay
        put("skipMovies", settings.skipMovies)
        put("textSpeed", settings.textSpeed.wire)
        put("hdText", settings.hdText.wire)
        put("fastForward", settings.fastForward.wire)
        put("fastForwardSpeed", settings.fastForwardSpeed)
        put("fastForwardSounds", settings.fastForwardSounds)
        put("muteAlarm", settings.muteAlarm)
        put("skipBattleAnimations", settings.skipBattleAnimations)
        put("battleSpeed", settings.battleSpeed)
        put("quickMoves", settings.quickMoves)
        put("quickStatus", settings.quickStatus)
        put("saveAnywhere", settings.saveAnywhere)
        put("companionFps", settings.companionFps)
        put("buttonPrompts", settings.buttonPrompts.wire)
        put("promptPad", settings.promptPad.wire)
        put("shinyShadow", settings.shinyShadow)
        put("shinyStarters", settings.shinyStarters)
        put("shinyOdds", settings.shinyOdds)
        put("prizeMoney", settings.prizeMoney)
        put("pokeCoupons", settings.pokeCoupons)
        put("difficultyLevels", settings.difficultyLevels)
        put("difficultyLevelsFrom", settings.difficultyLevelsFrom.wire)
        put("difficultyEvolve", settings.difficultyEvolve)
        put("difficultyTeam", settings.difficultyTeam)
        put("difficultyShadows", settings.difficultyShadows)
        put("chooseStarters", settings.chooseStarters)
        put("tmNames", settings.tmNames)
        put("infiniteTms", settings.infiniteTms)
        put("premierBalls", settings.premierBalls)
        put("expAll", settings.expAll)
        put("expAllShare", settings.expAllShare)
        put("skipMovePrompt", settings.skipMovePrompt)
        put("healAfterBattle", settings.healAfterBattle)
        put("cstickMove", settings.cstickMove)
        put("partnerPass", settings.partnerPass)
        put("moveRelearner", settings.moveRelearner)
        put("skipMtBattleQuestion", settings.skipMtBattleQuestion)
        put("coop", settings.coop)
        put("coopHero", settings.coopHero.wire)
        put("coopSplit", settings.coopSplit.wire)
        put("coopPads", settings.coopPads.wire)
        put("battleLighting", settings.battleLighting)
        put("shadowAura", settings.shadowAura)
        put("pokeSpotPool", settings.pokeSpotPool)
        put("chooseHero", settings.chooseHero)
        put("language", settings.language)
        // controls
        put("backgroundInput", settings.backgroundInput)
        put("padMode", settings.padMode.wire)
        put("keyBindings", bindingsObject(settings.keyBindings))
        put("padBindings", bindingsObject(settings.padBindings))
        put("stickDeadzone", settings.stickDeadzone)
        put("triggerClick", settings.triggerClick)
        put("rumbleStrength", settings.rumbleStrength)
        // sound
        put("volumeMaster", settings.volumeMaster)
        put("volumeMusic", settings.volumeMusic)
        put("volumeEffects", settings.volumeEffects)
        put("cryVolumeOwn", settings.cryVolumeOwn)
        put("volumeCries", settings.volumeCries)
        // gba
        put("gbaAutoPower", settings.gbaAutoPower)
        put("gbaTradeAnytime", settings.gbaTradeAnytime)
        put("gbaVolume", settings.gbaVolume)
        // randomizer
        put("randomizer", settings.randomizer)
        put("randomizerSeed", settings.randomizerSeed)
        put("randomizerStarters", settings.randomizerStarters)
        put("randomizerShadow", settings.randomizerShadow)
        put("randomizerTrainers", settings.randomizerTrainers)
        put("randomizerGifts", settings.randomizerGifts)
        put("randomizerSimilar", settings.randomizerSimilar)
        put("randomizerNoLegendaries", settings.randomizerNoLegendaries)
        put("randomizerPacks", settings.randomizerPacks)
        put("randomizerNoRepeats", settings.randomizerNoRepeats)
        put("randomizerBaseForms", settings.randomizerBaseForms)
        put("randomizerGen1", settings.randomizerGen1)
        put("randomizerGen2", settings.randomizerGen2)
        put("randomizerGen3", settings.randomizerGen3)
        put("randomizerGen4", settings.randomizerGen4)
        put("randomizerGen5", settings.randomizerGen5)
        put("randomizerGen6", settings.randomizerGen6)
        // later generations
        put("battleRules", settings.battleRules)
        put("generationPokemon", JsonArray(settings.generationPokemon.map { JsonPrimitive(it) }))
        put("fairyType", settings.fairyType)
        put(
            "mechanicChanges",
            buildJsonObject { for ((id, on) in settings.mechanicChanges) put(id, on) }
        )
        put("learnsets", settings.learnsets)
        put("pbrReplaceAll", settings.pbrReplaceAll)
    }

    private fun bindingsObject(bindings: Map<String, List<String>>): JsonObject = buildJsonObject {
        for ((control, items) in bindings) {
            put(control, JsonArray(items.map { JsonPrimitive(it) }))
        }
    }

    // ------------------------------------------------------------------ decoding

    /**
     * The settings in [text], or the defaults when it cannot be read at all.
     *
     * Three tolerances, each with a reason:
     *  - a missing or corrupt file is the defaults, never an exception: the game must still start.
     *  - an unknown key is ignored. That is what lets a newer launcher write a field this build has
     *    never heard of without breaking this build — and, as with `SettingsStore`, the next write
     *    drops it. Forward compatibility here means "does not break", not "round-trips".
     *  - a document with no `settings` half is read as if the whole object were the settings, so a
     *    hand-written `{"frameRate": 120}` does what it looks like.
     *
     * The result is [sanitize]d, so no field can leave here with a value the desktop would reject.
     */
    fun decode(text: String): GameSettings {
        val root = try {
            Json.parseToJsonElement(text) as? JsonObject
        } catch (_: Exception) {
            null
        } ?: return GameSettings()
        val node = root["settings"] as? JsonObject ?: root
        val settings = readSettings(node)
        return sanitize(settings)
    }

    /** Reads the fields it knows, defaulting each one it does not. */
    fun readSettings(node: JsonObject): GameSettings {
        val defaults = GameSettings()
        return GameSettings(
            widescreen = Widescreen.fromWire(node.text("widescreen", defaults.widescreen.wire)),
            hudEdges = node.bool("hudEdges", defaults.hudEdges),
            frameRate = node.int("frameRate", defaults.frameRate),
            fullscreen = node.bool("fullscreen", defaults.fullscreen),
            fullscreenMode = FullscreenMode.fromWire(
                node.text("fullscreenMode", defaults.fullscreenMode.wire)
            ),
            exclusiveResolution = node.text("exclusiveResolution", defaults.exclusiveResolution),
            display = DisplayTarget.fromWire(node.text("display", defaults.display.wire)),
            vsync = Vsync.fromWire(node.text("vsync", defaults.vsync.wire)),
            aspect = Aspect.fromWire(node.text("aspect", defaults.aspect.wire)),
            brightness = node.int("brightness", defaults.brightness),
            overlay = node.bool("overlay", defaults.overlay),
            resolution = node.int("resolution", defaults.resolution),
            msaa = node.int("msaa", defaults.msaa),
            fxaa = node.bool("fxaa", defaults.fxaa),
            anisotropic = node.int("anisotropic", defaults.anisotropic),
            sharpen = node.int("sharpen", defaults.sharpen),
            presentFilter = PresentFilter.fromWire(
                node.text("presentFilter", defaults.presentFilter.wire)
            ),
            fsrMode = FsrMode.fromWire(node.text("fsrMode", defaults.fsrMode.wire)),
            textures = node.bool("textures", defaults.textures),
            hdModels = node.bool("hdModels", defaults.hdModels),
            textureLoading = TextureLoading.fromWire(
                node.text("textureLoading", defaults.textureLoading.wire)
            ),
            shaderWarmup = node.bool("shaderWarmup", defaults.shaderWarmup),
            renderer = node.text("renderer", defaults.renderer),
            skipMovies = node.bool("skipMovies", defaults.skipMovies),
            textSpeed = TextSpeed.fromWire(node.text("textSpeed", defaults.textSpeed.wire)),
            hdText = HdText.fromWire(node.text("hdText", defaults.hdText.wire)),
            fastForward = FastForwardMode.fromWire(
                node.text("fastForward", defaults.fastForward.wire)
            ),
            fastForwardSpeed = node.int("fastForwardSpeed", defaults.fastForwardSpeed),
            fastForwardSounds = node.bool("fastForwardSounds", defaults.fastForwardSounds),
            muteAlarm = node.bool("muteAlarm", defaults.muteAlarm),
            skipBattleAnimations = node.bool("skipBattleAnimations", defaults.skipBattleAnimations),
            battleSpeed = node.decimal("battleSpeed", defaults.battleSpeed),
            quickMoves = node.bool("quickMoves", defaults.quickMoves),
            quickStatus = node.bool("quickStatus", defaults.quickStatus),
            saveAnywhere = node.bool("saveAnywhere", defaults.saveAnywhere),
            companionFps = node.bool("companionFps", defaults.companionFps),
            buttonPrompts = ButtonPromptStyle.fromWire(
                node.text("buttonPrompts", defaults.buttonPrompts.wire)
            ),
            promptPad = PromptPadStyle.fromWire(node.text("promptPad", defaults.promptPad.wire)),
            shinyShadow = node.bool("shinyShadow", defaults.shinyShadow),
            shinyStarters = node.bool("shinyStarters", defaults.shinyStarters),
            shinyOdds = node.int("shinyOdds", defaults.shinyOdds),
            prizeMoney = node.decimal("prizeMoney", defaults.prizeMoney),
            pokeCoupons = node.decimal("pokeCoupons", defaults.pokeCoupons),
            difficultyLevels = node.int("difficultyLevels", defaults.difficultyLevels),
            difficultyLevelsFrom = DifficultyLevelsFrom.fromWire(
                node.text("difficultyLevelsFrom", defaults.difficultyLevelsFrom.wire)
            ),
            difficultyEvolve = node.bool("difficultyEvolve", defaults.difficultyEvolve),
            difficultyTeam = node.int("difficultyTeam", defaults.difficultyTeam),
            difficultyShadows = node.int("difficultyShadows", defaults.difficultyShadows),
            chooseStarters = node.bool("chooseStarters", defaults.chooseStarters),
            tmNames = node.bool("tmNames", defaults.tmNames),
            infiniteTms = node.bool("infiniteTms", defaults.infiniteTms),
            premierBalls = node.bool("premierBalls", defaults.premierBalls),
            expAll = node.bool("expAll", defaults.expAll),
            expAllShare = node.decimal("expAllShare", defaults.expAllShare),
            skipMovePrompt = node.bool("skipMovePrompt", defaults.skipMovePrompt),
            healAfterBattle = node.bool("healAfterBattle", defaults.healAfterBattle),
            cstickMove = node.bool("cstickMove", defaults.cstickMove),
            partnerPass = node.bool("partnerPass", defaults.partnerPass),
            moveRelearner = node.bool("moveRelearner", defaults.moveRelearner),
            skipMtBattleQuestion = node.bool(
                "skipMtBattleQuestion", defaults.skipMtBattleQuestion
            ),
            coop = node.bool("coop", defaults.coop),
            coopHero = CoopHero.fromWire(node.text("coopHero", defaults.coopHero.wire)),
            coopSplit = CoopSplit.fromWire(node.text("coopSplit", defaults.coopSplit.wire)),
            coopPads = CoopPads.fromWire(node.text("coopPads", defaults.coopPads.wire)),
            battleLighting = node.bool("battleLighting", defaults.battleLighting),
            shadowAura = node.bool("shadowAura", defaults.shadowAura),
            pokeSpotPool = node.bool("pokeSpotPool", defaults.pokeSpotPool),
            chooseHero = node.bool("chooseHero", defaults.chooseHero),
            language = node.text("language", defaults.language),
            backgroundInput = node.bool("backgroundInput", defaults.backgroundInput),
            padMode = PadMode.fromWire(node.text("padMode", defaults.padMode.wire)),
            keyBindings = node.bindings("keyBindings"),
            padBindings = node.bindings("padBindings"),
            stickDeadzone = node.int("stickDeadzone", defaults.stickDeadzone),
            triggerClick = node.int("triggerClick", defaults.triggerClick),
            rumbleStrength = node.int("rumbleStrength", defaults.rumbleStrength),
            volumeMaster = node.int("volumeMaster", defaults.volumeMaster),
            volumeMusic = node.int("volumeMusic", defaults.volumeMusic),
            volumeEffects = node.int("volumeEffects", defaults.volumeEffects),
            cryVolumeOwn = node.bool("cryVolumeOwn", defaults.cryVolumeOwn),
            volumeCries = node.int("volumeCries", defaults.volumeCries),
            gbaAutoPower = node.bool("gbaAutoPower", defaults.gbaAutoPower),
            gbaTradeAnytime = node.bool("gbaTradeAnytime", defaults.gbaTradeAnytime),
            gbaVolume = node.int("gbaVolume", defaults.gbaVolume),
            randomizer = node.bool("randomizer", defaults.randomizer),
            randomizerSeed = node.text("randomizerSeed", defaults.randomizerSeed),
            randomizerStarters = node.bool("randomizerStarters", defaults.randomizerStarters),
            randomizerShadow = node.bool("randomizerShadow", defaults.randomizerShadow),
            randomizerTrainers = node.bool("randomizerTrainers", defaults.randomizerTrainers),
            randomizerGifts = node.bool("randomizerGifts", defaults.randomizerGifts),
            randomizerSimilar = node.bool("randomizerSimilar", defaults.randomizerSimilar),
            randomizerNoLegendaries = node.bool(
                "randomizerNoLegendaries", defaults.randomizerNoLegendaries
            ),
            randomizerPacks = node.bool("randomizerPacks", defaults.randomizerPacks),
            randomizerNoRepeats = node.bool("randomizerNoRepeats", defaults.randomizerNoRepeats),
            randomizerBaseForms = node.bool("randomizerBaseForms", defaults.randomizerBaseForms),
            randomizerGen1 = node.bool("randomizerGen1", defaults.randomizerGen1),
            randomizerGen2 = node.bool("randomizerGen2", defaults.randomizerGen2),
            randomizerGen3 = node.bool("randomizerGen3", defaults.randomizerGen3),
            randomizerGen4 = node.bool("randomizerGen4", defaults.randomizerGen4),
            randomizerGen5 = node.bool("randomizerGen5", defaults.randomizerGen5),
            randomizerGen6 = node.bool("randomizerGen6", defaults.randomizerGen6),
            battleRules = node.int("battleRules", defaults.battleRules),
            generationPokemon = node.intList("generationPokemon") ?: defaults.generationPokemon,
            fairyType = node.bool("fairyType", defaults.fairyType),
            mechanicChanges = node.boolMap("mechanicChanges"),
            learnsets = node.text("learnsets", defaults.learnsets),
            pbrReplaceAll = node.bool("pbrReplaceAll", defaults.pbrReplaceAll)
        )
    }

    // ------------------------------------------------------------------ JSON accessors

    private fun JsonObject.text(key: String, fallback: String): String {
        val primitive = this[key] as? JsonPrimitive ?: return fallback
        if (primitive is JsonNull) return fallback
        return primitive.content
    }

    private fun JsonObject.int(key: String, fallback: Int): Int =
        (this[key] as? JsonPrimitive)?.intOrNull ?: fallback

    private fun JsonObject.bool(key: String, fallback: Boolean): Boolean =
        (this[key] as? JsonPrimitive)?.booleanOrNull ?: fallback

    private fun JsonObject.decimal(key: String, fallback: Double): Double =
        (this[key] as? JsonPrimitive)?.doubleOrNull ?: fallback

    private fun JsonObject.intList(key: String): List<Int>? {
        val array = this[key] as? JsonArray ?: return null
        return array.mapNotNull { (it as? JsonPrimitive)?.intOrNull }
    }

    private fun JsonObject.boolMap(key: String): Map<String, Boolean> {
        val node = this[key] as? JsonObject ?: return emptyMap()
        val result = LinkedHashMap<String, Boolean>()
        for ((name, value) in node) {
            (value as? JsonPrimitive)?.booleanOrNull?.let { result[name] = it }
        }
        return result
    }

    private fun JsonObject.bindings(key: String): Map<String, List<String>> {
        val node = this[key] as? JsonObject ?: return emptyMap()
        val result = LinkedHashMap<String, List<String>>()
        for ((control, value) in node) {
            val array = value as? JsonArray ?: continue
            result[control] = array.mapNotNull { (it as? JsonPrimitive)?.content }
        }
        return result
    }

    /** Exposed for a caller that wants the raw element (a debug screen, a test). */
    fun element(text: String): JsonElement? = try {
        Json.parseToJsonElement(text)
    } catch (_: Exception) {
        null
    }
}
