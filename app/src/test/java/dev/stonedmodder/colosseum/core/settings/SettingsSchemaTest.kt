package dev.stonedmodder.colosseum.core.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The schema's promises, asserted on the JVM: the defaults are the desktop's, a document survives a
 * round trip, a key this build has never heard of does not break it, and every environment value is
 * spelled the way the core reads it.
 */
class SettingsSchemaTest {

    @get:Rule
    val temporary = TemporaryFolder()

    private val filesDir: File by lazy { temporary.newFolder("files") }
    private val paths: SettingsPaths by lazy { SettingsPaths.forApp(filesDir) }

    // ------------------------------------------------------------------ defaults

    @Test
    fun `the defaults are the desktop's own`() {
        val settings = GameSettings()
        // The five values the parity document calls out as the ones a player notices first.
        assertEquals(60, settings.frameRate)
        assertEquals(4, settings.resolution)
        assertEquals(Widescreen.AUTO, settings.widescreen)
        assertTrue(settings.textures)
        assertTrue(settings.hdModels)
        // And the ones whose default is easy to get backwards.
        assertTrue("quick moves is on unless turned off", settings.quickMoves)
        assertTrue("premier balls is on unless turned off", settings.premierBalls)
        assertTrue("partner pass is on unless turned off", settings.partnerPass)
        assertTrue("co-op is on unless turned off", settings.coop)
        assertFalse("infinite TMs is off unless turned on", settings.infiniteTms)
        assertFalse("shadow aura is off unless turned on", settings.shadowAura)
        assertEquals(1.5, settings.battleSpeed, 0.0001)
        assertEquals(8192, settings.shinyOdds)
        assertEquals(100, settings.volumeMaster)
        assertEquals(10, settings.stickDeadzone)
        assertEquals("gles3", settings.renderer)
    }

    @Test
    fun `a default document round-trips unchanged`() {
        val text = SettingsSchema.encode(GameSettings(), paths)
        assertEquals(GameSettings(), SettingsSchema.decode(text))
    }

    // ------------------------------------------------------------------ round trip

    @Test
    fun `every kind of value survives a round trip`() {
        val settings = GameSettings(
            widescreen = Widescreen.WIDE_16_9,
            hudEdges = false,
            frameRate = 120,
            fullscreen = true,
            fullscreenMode = FullscreenMode.EXCLUSIVE,
            exclusiveResolution = "1920x1080",
            display = DisplayTarget.Monitor(2),
            vsync = Vsync.ADAPTIVE,
            aspect = Aspect.INTEGER,
            brightness = 150,
            overlay = true,
            resolution = 2,
            msaa = 4,
            fxaa = true,
            anisotropic = 8,
            sharpen = 60,
            presentFilter = PresentFilter.FSR,
            fsrMode = FsrMode.PERFORMANCE,
            textures = false,
            hdModels = false,
            textureLoading = TextureLoading.ALL,
            shaderWarmup = false,
            skipMovies = true,
            textSpeed = TextSpeed.INSTANT,
            hdText = HdText.UPSCALED,
            fastForward = FastForwardMode.TOGGLE,
            fastForwardSpeed = 8,
            fastForwardSounds = true,
            muteAlarm = true,
            skipBattleAnimations = true,
            battleSpeed = 3.0,
            quickMoves = false,
            quickStatus = false,
            buttonPrompts = ButtonPromptStyle.PLAYSTATION,
            promptPad = PromptPadStyle.NINTENDO,
            shinyShadow = false,
            shinyStarters = false,
            shinyOdds = 32,
            prizeMoney = 2.0,
            pokeCoupons = 1.5,
            difficultyLevels = 20,
            difficultyLevelsFrom = DifficultyLevelsFrom.PARTY,
            difficultyEvolve = true,
            difficultyTeam = 3,
            difficultyShadows = 12,
            chooseStarters = false,
            tmNames = false,
            infiniteTms = true,
            premierBalls = false,
            expAll = true,
            expAllShare = 0.25,
            skipMovePrompt = true,
            healAfterBattle = true,
            cstickMove = true,
            partnerPass = false,
            moveRelearner = false,
            skipMtBattleQuestion = true,
            coop = false,
            coopHero = CoopHero.RED,
            coopSplit = CoopSplit.STACKED,
            coopPads = CoopPads.KEYBOARD,
            battleLighting = false,
            shadowAura = true,
            pokeSpotPool = false,
            chooseHero = false,
            language = "de",
            backgroundInput = true,
            padMode = PadMode.SINGLE,
            keyBindings = mapOf("A" to listOf("ENTER"), "B" to listOf("ESCAPE", "F1")),
            padBindings = mapOf("Z" to listOf("PAD_LB+PAD_RB")),
            stickDeadzone = 25,
            triggerClick = 50,
            rumbleStrength = 0,
            volumeMaster = 40,
            volumeMusic = 30,
            volumeEffects = 70,
            cryVolumeOwn = true,
            volumeCries = 80,
            gbaAutoPower = false,
            gbaTradeAnytime = false,
            gbaVolume = 60,
            randomizer = true,
            randomizerSeed = "00ABCDEF",
            randomizerTrainers = true,
            randomizerNoLegendaries = true,
            randomizerGen4 = false,
            battleRules = 4,
            generationPokemon = listOf(1, 2, 3, 4),
            fairyType = true,
            mechanicChanges = mapOf("physicalSpecialSplit" to true, "sleepTurns" to false),
            learnsets = "4",
            pbrReplaceAll = true
        )
        val text = SettingsSchema.encode(settings, paths)
        assertEquals(settings, SettingsSchema.decode(text))
    }

    @Test
    fun `the file says its version and carries both halves`() {
        val text = SettingsSchema.encode(GameSettings(), paths)
        assertTrue(text.contains("\"version\": ${SettingsSchema.VERSION}"))
        assertTrue(text.contains("\"env\""))
        assertTrue(text.contains("\"settings\""))
        assertTrue(text.contains("\"COLO_FPS\": \"60\""))
    }

    // ------------------------------------------------------------------ forward compatibility

    @Test
    fun `a key this build does not know is ignored and loses nothing else`() {
        val text = """
            {
              "version": 2,
              "settings": {
                "frameRate": 120,
                "someSettingFromANewerLauncher": { "nested": [1, 2, 3] },
                "widescreen": "16:9"
              }
            }
        """.trimIndent()
        val settings = SettingsSchema.decode(text)
        assertEquals(120, settings.frameRate)
        assertEquals(Widescreen.WIDE_16_9, settings.widescreen)
        // Everything the document did not mention is the desktop default.
        assertEquals(GameSettings().resolution, settings.resolution)
    }

    @Test
    fun `a value outside the allowed set keeps the default and nothing else changes`() {
        val text = """
            {
              "settings": {
                "frameRate": 144,
                "resolution": 9,
                "msaa": 3,
                "brightness": 400,
                "vsync": "always",
                "presentFilter": "anisotropic",
                "battleSpeed": 12.5,
                "expAllShare": 4.0,
                "shinyOdds": 2,
                "stickDeadzone": 99,
                "volumeMusic": -5
              }
            }
        """.trimIndent()
        val settings = SettingsSchema.decode(text)
        assertEquals(60, settings.frameRate)
        assertEquals(4, settings.resolution)
        assertEquals(0, settings.msaa)
        assertEquals(200, settings.brightness)
        assertEquals(Vsync.OFF, settings.vsync)
        assertEquals(PresentFilter.BILINEAR, settings.presentFilter)
        assertEquals(5.0, settings.battleSpeed, 0.0001)
        assertEquals(1.0, settings.expAllShare, 0.0001)
        assertEquals(8192, settings.shinyOdds)
        assertEquals(50, settings.stickDeadzone)
        assertEquals(0, settings.volumeMusic)
    }

    @Test
    fun `a document that is not JSON is the defaults, not an exception`() {
        assertEquals(GameSettings(), SettingsSchema.decode("{ this is not json"))
        assertEquals(GameSettings(), SettingsSchema.decode(""))
        assertEquals(GameSettings(), SettingsSchema.decode("[]"))
    }

    @Test
    fun `a flat hand-written document is read as the settings`() {
        val settings = SettingsSchema.decode("""{"frameRate": 120, "widescreen": "21:9"}""")
        assertEquals(120, settings.frameRate)
        assertEquals(Widescreen.WIDE_21_9, settings.widescreen)
    }

    @Test
    fun `a randomizer with no seed is given one, in the game's eight-hex form`() {
        val settings = SettingsSchema.sanitize(GameSettings(randomizer = true)) { "0000BEEF" }
        assertEquals("0000BEEF", settings.randomizerSeed)
        assertTrue(SettingsSchema.sanitize(GameSettings(randomizerSeed = "abc")).randomizerSeed == "00000ABC")
        assertEquals("", SettingsSchema.sanitize(GameSettings(randomizerSeed = "zzz")).randomizerSeed)
    }

    // ------------------------------------------------------------------ the environment

    @Test
    fun `the always-sent keys are the desktop's keys with the desktop's spellings`() {
        val env = SettingsSchema.toEnvironment(GameSettings(), paths)
        assertEquals("0", env["SDL_ENABLE_SCREEN_KEYBOARD"])
        assertEquals("gles3", env["SMS_GX_BACKEND"])
        assertEquals("4", env["SMS_GX_SCALE"])
        assertEquals("60", env["COLO_FPS"])
        assertEquals("auto", env["COLO_WIDESCREEN"])
        assertEquals("edges", env["COLO_WIDESCREEN_HUD"])
        assertEquals("0", env["SMS_FULLSCREEN"])
        assertEquals("desktop", env["SMS_FULLSCREEN_TYPE"])
        assertEquals("0", env["SMS_VSYNC"])
        assertEquals("0", env["SMS_OVERLAY"])
        assertEquals("0", env["COLO_BACKGROUND_INPUT"])
        assertEquals("players", env["COLO_PADS"])
        assertEquals("10", env["COLO_STICK_DEADZONE"])
        assertEquals("85", env["COLO_TRIGGER_CLICK"])
        assertEquals("1", env["COLO_RUMBLE"])
        assertEquals("100", env["COLO_RUMBLE_STRENGTH"])
        assertEquals("0", env["SMS_MSAA"])
        assertEquals("0", env["SMS_FXAA"])
        assertEquals("16", env["SMS_ANISO"])
        assertEquals("0", env["SMS_SHARPEN"])
        assertEquals("1.00", env["SMS_GAMMA"])
        assertEquals("keep", env["SMS_ASPECT"])
        assertEquals("bilinear", env["SMS_PRESENT_FILTER"])
        assertEquals("quality", env["SMS_FSR_MODE"])
        assertEquals("1", env["SMS_TEXTURE_PACK_PRELOAD"])
        assertEquals("3000", env["SMS_TEXTURE_PACK_MB"])
        assertEquals("1", env["SMS_GX_SHADER_WARMUP"])
        // The two the game's Beta builds made ambiguous are always said outright.
        assertEquals("1", env["COLO_COOP"])
        assertEquals("0", env["COLO_SHADOW_AURA"])
        assertEquals("auto", env["SMS_BUTTON_PROMPTS"])
        assertEquals("match", env["SMS_BUTTON_PROMPT_PAD"])
        assertEquals("1", env["COLO_QUICK_MOVES"])
        assertEquals("1", env["COLO_FAST_STATUS"])
    }

    @Test
    fun `the acceptance case from the parity document is two keys`() {
        // 04-feature-parity.md P0-1: write fps 120 and 16:9, launch, gxstats reports both.
        val env = SettingsSchema.toEnvironment(
            GameSettings(frameRate = 120, widescreen = Widescreen.WIDE_16_9),
            paths
        )
        assertEquals("120", env["COLO_FPS"])
        assertEquals("16:9", env["COLO_WIDESCREEN"])
    }

    @Test
    fun `a setting left at its default is not in the file at all`() {
        val env = SettingsSchema.toEnvironment(GameSettings(), paths)
        for (key in listOf(
            "COLO_SKIP_MOVIES", "COLO_TEXT_SPEED", "COLO_FAST_FORWARD", "COLO_FAST_FORWARD_SPEED",
            "COLO_FAST_FORWARD_SOUND", "COLO_MUTE_ALARM", "COLO_RANDOMIZER", "COLO_HD_MODELS",
            "COLO_SHINY_SHADOW", "COLO_SHINY_STARTERS", "COLO_SHINY_ODDS", "COLO_PRIZE_MONEY",
            "COLO_POKE_COUPONS", "COLO_DIFFICULTY", "COLO_CHOOSE_STARTERS", "COLO_TM_NAMES",
            "COLO_INFINITE_TMS", "COLO_EXP_ALL", "COLO_SKIP_MOVE_PROMPT", "COLO_HEAL_AFTER_BATTLE",
            "COLO_CSTICK_MOVE", "COLO_PARTNER_PASS", "COLO_SKIP_MT_BATTLE_QUESTION",
            "COLO_GBA_TRADE_ANYTIME", "COLO_BATTLE_LIGHT", "COLO_POKESPOT_POOL", "COLO_CHOOSE_HERO",
            "COLO_COOP_HERO", "COLO_COOP_SPLIT", "COLO_COOP_PADS", "COLO_BATTLE_SPEED",
            "COLO_HD_TEXT", "COLO_VOLUME", "COLO_MUSIC_VOLUME", "COLO_SFX_VOLUME",
            "COLO_CRY_VOLUME", "SMS_FULLSCREEN_MODE", "SMS_DISPLAY", "COLO_BINDINGS",
            "COLO_LANGUAGE", "COLO_RANDOMIZER_LOG"
        )) {
            assertFalse("$key should be absent at its default", env.containsKey(key))
        }
    }

    @Test
    fun `the HD texture switch is a switch, not a marker`() {
        // 04-feature-parity.md P1-3: off must reach the core as "no packs".
        val on = SettingsSchema.toEnvironment(GameSettings(textures = true), paths)
        val off = SettingsSchema.toEnvironment(GameSettings(textures = false), paths)
        assertEquals(File(filesDir, "textures").absolutePath, on["SMS_TEXTURE_PACKS"])
        assertEquals("0", off["SMS_TEXTURE_PACKS"])
    }

    @Test
    fun `difficulty is one colon-separated string, and absent when nothing is on`() {
        val env = SettingsSchema.toEnvironment(
            GameSettings(
                difficultyLevels = 20,
                difficultyEvolve = true,
                difficultyTeam = 3,
                difficultyShadows = 12,
                difficultyLevelsFrom = DifficultyLevelsFrom.PARTY
            ),
            paths
        )
        assertEquals("20:35:3:12:1", env["COLO_DIFFICULTY"])
        assertNull(SettingsSchema.toEnvironment(GameSettings(), paths)["COLO_DIFFICULTY"])
    }

    @Test
    fun `battle speed says skip, or a number written the way JavaScript writes it`() {
        assertEquals(
            "skip",
            SettingsSchema.toEnvironment(GameSettings(skipBattleAnimations = true), paths)["COLO_BATTLE_SPEED"]
        )
        assertEquals(
            "3",
            SettingsSchema.toEnvironment(GameSettings(battleSpeed = 3.0), paths)["COLO_BATTLE_SPEED"]
        )
        assertEquals(
            "2.5",
            SettingsSchema.toEnvironment(GameSettings(battleSpeed = 2.5), paths)["COLO_BATTLE_SPEED"]
        )
        // 1.0 is a real choice (slower than the 1.5 default), so it is written; the default itself
        // is what must stay out of the file - see `a setting left at its default is not in the file`.
        assertEquals(
            "1",
            SettingsSchema.toEnvironment(GameSettings(battleSpeed = 1.0), paths)["COLO_BATTLE_SPEED"]
        )
    }

    @Test
    fun `the randomizer is seed, options and generations`() {
        val settings = GameSettings(
            randomizer = true,
            randomizerSeed = "DEADBEEF",
            randomizerTrainers = true,
            randomizerGifts = true
        )
        // starters 1 | shadow 2 | trainers 4 | gifts 8 | similar 16 = 31; packs (64) is cleared
        // because this core has no Pokémon packs.
        assertEquals(
            "DEADBEEF:31:7",
            SettingsSchema.randomizerEnvironment(settings)
        )
        // Off is no key at all, and so is a run with nothing to change.
        assertNull(SettingsSchema.randomizerEnvironment(GameSettings(randomizer = false)))
        assertNull(
            SettingsSchema.randomizerEnvironment(
                GameSettings(
                    randomizer = true, randomizerSeed = "DEADBEEF",
                    randomizerStarters = false, randomizerShadow = false,
                    randomizerTrainers = false, randomizerGifts = false
                )
            )
        )
    }

    @Test
    fun `the randomizer's capability bits are only sent when the core knows them`() {
        val settings = GameSettings(
            randomizer = true,
            randomizerSeed = "DEADBEEF",
            randomizerPacks = true,
            randomizerNoRepeats = true,
            randomizerBaseForms = true
        )
        assertEquals("DEADBEEF:19:7", SettingsSchema.randomizerEnvironment(settings))
        assertEquals(
            "DEADBEEF:467:7",
            SettingsSchema.randomizerEnvironment(
                settings,
                RandomizerCapabilities(packPokemon = true, noRepeats = true, baseForms = true)
            )
        )
    }

    @Test
    fun `the display choice reaches the core as a zero-based index`() {
        assertEquals("0", SettingsSchema.toEnvironment(GameSettings(display = DisplayTarget.Primary), paths)["SMS_DISPLAY"])
        assertEquals("1", SettingsSchema.toEnvironment(GameSettings(display = DisplayTarget.Monitor(2)), paths)["SMS_DISPLAY"])
        assertNull(SettingsSchema.toEnvironment(GameSettings(), paths)["SMS_DISPLAY"])
    }

    @Test
    fun `a language pack is only named when it is on disk`() {
        assertNull(SettingsSchema.toEnvironment(GameSettings(language = "de"), paths)["COLO_LANGUAGE"])
        val german = File(filesDir, "language/de")
        assertTrue(german.mkdirs())
        assertEquals(
            german.absolutePath,
            SettingsSchema.toEnvironment(GameSettings(language = "de"), paths)["COLO_LANGUAGE"]
        )
    }

    // ------------------------------------------------------------------ presets

    @Test
    fun `a preset is recognised while the six picture keys match it`() {
        val low = GameSettings().withPreset(GraphicsPreset.LOW)
        assertEquals(1, low.resolution)
        assertEquals(GraphicsPreset.LOW, low.graphicsPreset)
        assertEquals(GraphicsPreset.CUSTOM, low.copy(msaa = 4).graphicsPreset)
        assertEquals(GraphicsPreset.CUSTOM, GameSettings().graphicsPreset)
        assertEquals(GraphicsPreset.ULTRA, GameSettings().withPreset(GraphicsPreset.ULTRA).graphicsPreset)
    }

    @Test
    fun `the steam deck preset also sets the screen and fullscreen`() {
        val deck = GameSettings().withPreset(GraphicsPreset.STEAM_DECK)
        assertEquals(Widescreen.WIDE_16_10, deck.widescreen)
        assertTrue(deck.fullscreen)
        assertEquals("16:10", SettingsSchema.toEnvironment(deck, paths)["COLO_WIDESCREEN"])
    }

    // ------------------------------------------------------------------ bindings

    @Test
    fun `bindings are written in the port's file format, only for the controls changed`() {
        val text = ControllerBindings.fileText(
            mapOf("A" to listOf("ENTER")),
            mapOf("Z" to listOf("PAD_LB", "PAD_RB"))
        )
        assertTrue(text.contains("A = ENTER\n"))
        // orre-launcher/src/bindings.js:fileText joins a control's keys and buttons with single
        // spaces (` ${item}`), so two buttons read "PAD_LB PAD_RB".
        assertTrue(text.contains("Z = Z PAD_LB PAD_RB\n"))
        // Unchanged controls keep the game's own keys, and no pad: the desktop writes pads only for
        // the controls a player changed, so the game's own pad layout survives for the rest.
        assertTrue(text.contains("B = LSHIFT C\n"))
        assertTrue(text.contains("START = ENTER\n"))
        assertTrue(text.startsWith("#"))
    }

    @Test
    fun `an unknown key or button is dropped, and a control equal to the default is not a change`() {
        val keys = ControllerBindings.normalizeKeys(
            mapOf(
                "A" to listOf("SPACE", "X"),
                "B" to listOf("NOT_A_KEY", "C"),
                "NOPE" to listOf("A")
            )
        )
        assertNull("A is the default, so it is not a change", keys["A"])
        assertNull("NOPE is not a control", keys["NOPE"])
        assertEquals(listOf("C"), keys["B"])
        val pads = ControllerBindings.normalizePads(
            mapOf("Z" to listOf("PAD_A"), "A" to listOf("PAD_A"))
        )
        assertEquals(listOf("PAD_A"), pads["Z"])
        assertNull("A is the default button, so it is not a change", pads["A"])
    }
}
