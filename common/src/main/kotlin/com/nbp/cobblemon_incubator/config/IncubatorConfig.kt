package com.nbp.cobblemon_incubator.config

import com.google.gson.GsonBuilder
import com.nbp.cobblemon_incubator.CobblemonIncubator
import dev.architectury.platform.Platform
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import kotlin.math.roundToInt

object IncubatorConfig {
    private const val FILE_NAME = "cobblemon_incubator.json"
    // ContainerData syncs values as signed 16-bit shorts, so the sync marker must fit in bits 0..14.
    private const val SYNC_MARKER = 1 shl 14
    private const val SYNC_VALUE_MASK = SYNC_MARKER - 1
    const val DISPLAY_MODEL = 1 shl 0
    const val DISPLAY_SPECIES = 1 shl 1
    const val DISPLAY_NATURE = 1 shl 2
    const val DISPLAY_ABILITY = 1 shl 3
    const val DISPLAY_IVS = 1 shl 4
    const val DISPLAY_GENDER = 1 shl 5
    const val UPGRADE_SPEED = 1 shl 0
    const val UPGRADE_PC = 1 shl 1
    const val UPGRADE_FILTER = 1 shl 2
    const val UPGRADE_ANALYSE = 1 shl 3
    const val FILTER_SPECIES = 1 shl 0
    const val FILTER_NATURE = 1 shl 1
    const val FILTER_ABILITY = 1 shl 2
    const val FILTER_IVS = 1 shl 3
    const val FILTER_REJECT_ACTION = 1 shl 4
    const val FILTER_DELETE_REJECT_ACTION = 1 shl 5
    const val FILTER_GENDER = 1 shl 6
    const val FILTER_MIN_PERFECT_IVS = 1 shl 7
    const val AUTOMATION_INPUT = 1 shl 0
    const val AUTOMATION_OUTPUT = 1 shl 1
    private val gson = GsonBuilder().setPrettyPrinting().create()

    data class Snapshot(
        val baseSpeed: Int = 5,
        val speedUpgradeMultiplier: Double = 2.0,
        val ignoreFilterOnShiny: Boolean = true,
        val displayMask: Int = DISPLAY_MODEL or DISPLAY_SPECIES or DISPLAY_NATURE or DISPLAY_ABILITY or DISPLAY_IVS or DISPLAY_GENDER,
        val upgradeMask: Int = UPGRADE_SPEED or UPGRADE_PC or UPGRADE_FILTER or UPGRADE_ANALYSE,
        val filterMask: Int = FILTER_SPECIES or FILTER_NATURE or FILTER_ABILITY or FILTER_GENDER or FILTER_IVS or FILTER_MIN_PERFECT_IVS or FILTER_REJECT_ACTION or FILTER_DELETE_REJECT_ACTION,
        val automationMask: Int = AUTOMATION_INPUT or AUTOMATION_OUTPUT,
        val geneFusionEnabled: Boolean = true,
        val geneFusionChargePerLevel: Double = 0.5,
        val geneFusionCostMultiplier: Double = 1.0,
        val geneFusionSyringeMaxCharge: Int = 500
    ) {
        fun sanitize(): Snapshot {
            return copy(
                baseSpeed = baseSpeed.coerceIn(1, 100_000),
                speedUpgradeMultiplier = speedUpgradeMultiplier
                    .takeIf { it.isFinite() }
                    ?.coerceIn(0.01, 1_000.0)
                    ?: 2.0,
                displayMask = displayMask and SYNC_VALUE_MASK,
                upgradeMask = upgradeMask and SYNC_VALUE_MASK,
                filterMask = filterMask and SYNC_VALUE_MASK,
                automationMask = automationMask and SYNC_VALUE_MASK,
                geneFusionChargePerLevel = geneFusionChargePerLevel
                    .takeIf { it.isFinite() }
                    ?.coerceIn(0.1, 1000.0)
                    ?: 0.5,
                geneFusionCostMultiplier = geneFusionCostMultiplier
                    .takeIf { it.isFinite() }
                    ?.coerceIn(0.01, 1000.0)
                    ?: 1.0,
                geneFusionSyringeMaxCharge = geneFusionSyringeMaxCharge.coerceIn(1, 100_000)
            )
        }
    }

    private data class Values(
        var baseSpeed: Int = 5,
        var speedUpgradeMultiplier: Double = 2.0,
        var ignoreFilterOnShiny: Boolean = true,
        var display: DisplayOptions? = DisplayOptions(),
        var upgrades: UpgradeOptions? = UpgradeOptions(),
        var filters: FilterOptions? = FilterOptions(),
        var automation: AutomationOptions? = AutomationOptions(),
        var geneFusion: GeneFusionOptions? = GeneFusionOptions()
    )

    private data class DisplayOptions(
        var pokemonModel: Boolean = true,
        var species: Boolean = true,
        var nature: Boolean = true,
        var ability: Boolean = true,
        var ivs: Boolean = true,
        var gender: Boolean = true
    )

    private data class UpgradeOptions(
        var speed: Boolean = true,
        var pc: Boolean = true,
        var filter: Boolean = true,
        var analyse: Boolean = true
    )

    private data class FilterOptions(
        var species: Boolean = true,
        var nature: Boolean = true,
        var ability: Boolean = true,
        var gender: Boolean = true,
        var ivs: Boolean = true,
        var minPerfectIvs: Boolean = true,
        var rejectAction: Boolean = true,
        var deleteRejectedEggs: Boolean = true
    )

    private data class AutomationOptions(
        var autoInputFromPastures: Boolean = true,
        var autoOutputToInventories: Boolean = true
    )

    private data class GeneFusionOptions(
        var isEnabled: Boolean = true,
        var chargePerLevel: Double = 0.5,
        var costMultiplier: Double = 1.0,
        var syringeMaxCharge: Int = 500
    )

    @Volatile
    private var localConfig: Snapshot = Values().toSnapshot()

    @Volatile
    private var syncedConfig: Snapshot? = null

    private val activeConfig: Snapshot
        get() = syncedConfig ?: localConfig

    val baseSpeed: Int
        get() = activeConfig.baseSpeed

    val speedUpgradeMultiplier: Double
        get() = activeConfig.speedUpgradeMultiplier

    val ignoreFilterOnShiny: Boolean
        get() = activeConfig.ignoreFilterOnShiny

    val upgradedSpeed: Int
        get() = (baseSpeed * speedUpgradeMultiplier).roundToInt().coerceAtLeast(1)

    val displayPokemonModel: Boolean
        get() = enabled(displayMask, DISPLAY_MODEL)

    val displaySpecies: Boolean
        get() = enabled(displayMask, DISPLAY_SPECIES)

    val displayNature: Boolean
        get() = enabled(displayMask, DISPLAY_NATURE)

    val displayAbility: Boolean
        get() = enabled(displayMask, DISPLAY_ABILITY)

    val displayIvs: Boolean
        get() = enabled(displayMask, DISPLAY_IVS)

    val displayGender: Boolean
        get() = enabled(displayMask, DISPLAY_GENDER)

    val speedUpgradeEnabled: Boolean
        get() = enabled(upgradeMask, UPGRADE_SPEED)

    val pcUpgradeEnabled: Boolean
        get() = enabled(upgradeMask, UPGRADE_PC)

    val filterUpgradeEnabled: Boolean
        get() = enabled(upgradeMask, UPGRADE_FILTER)

    val analyseUpgradeEnabled: Boolean
        get() = enabled(upgradeMask, UPGRADE_ANALYSE)

    val speciesFilterEnabled: Boolean
        get() = enabled(filterMask, FILTER_SPECIES)

    val natureFilterEnabled: Boolean
        get() = enabled(filterMask, FILTER_NATURE)

    val abilityFilterEnabled: Boolean
        get() = enabled(filterMask, FILTER_ABILITY)

    val ivFilterEnabled: Boolean
        get() = enabled(filterMask, FILTER_IVS)

    val genderFilterEnabled: Boolean
        get() = enabled(filterMask, FILTER_GENDER)

    val minPerfectIvsFilterEnabled: Boolean
        get() = enabled(filterMask, FILTER_MIN_PERFECT_IVS)

    val rejectActionFilterEnabled: Boolean
        get() = enabled(filterMask, FILTER_REJECT_ACTION)

    val deleteRejectedEggsEnabled: Boolean
        get() = enabled(filterMask, FILTER_DELETE_REJECT_ACTION)

    val autoInputFromPastures: Boolean
        get() = enabled(automationMask, AUTOMATION_INPUT)

    val autoOutputToInventories: Boolean
        get() = enabled(automationMask, AUTOMATION_OUTPUT)

    val geneFusionEnabled: Boolean
        get() = activeConfig.geneFusionEnabled

    val geneFusionChargePerLevel: Double
        get() = activeConfig.geneFusionChargePerLevel

    val geneFusionCostMultiplier: Double
        get() = activeConfig.geneFusionCostMultiplier

    val geneFusionSyringeMaxCharge: Int
        get() = activeConfig.geneFusionSyringeMaxCharge

    val displayMask: Int
        get() = activeConfig.displayMask

    val upgradeMask: Int
        get() = activeConfig.upgradeMask

    val filterMask: Int
        get() = activeConfig.filterMask

    val automationMask: Int
        get() = activeConfig.automationMask

    val syncedDisplayMask: Int
        get() = syncMask(localConfig.displayMask)

    val syncedUpgradeMask: Int
        get() = syncMask(localConfig.upgradeMask)

    val syncedFilterMask: Int
        get() = syncMask(localConfig.filterMask)

    val syncedAutomationMask: Int
        get() = syncMask(localConfig.automationMask)

    fun localSnapshot(): Snapshot = localConfig

    fun applySyncedConfig(snapshot: Snapshot) {
        val sanitized = snapshot.sanitize()
        syncedConfig = sanitized
        CobblemonIncubator.logger.info(
            "Applied synced server incubator config: baseSpeed={}, speedUpgradeMultiplier={}, displayMask={}, upgradeMask={}, filterMask={}, automationMask={}, geneFusion(enabled={}, chargePerLevel={}, costMultiplier={}, syringeMaxCharge={})",
            sanitized.baseSpeed,
            sanitized.speedUpgradeMultiplier,
            sanitized.displayMask,
            sanitized.upgradeMask,
            sanitized.filterMask,
            sanitized.automationMask,
            sanitized.geneFusionEnabled,
            sanitized.geneFusionChargePerLevel,
            sanitized.geneFusionCostMultiplier,
            sanitized.geneFusionSyringeMaxCharge
        )
    }

    fun clearSyncedConfig() {
        syncedConfig = null
    }

    fun load() {
        loadFrom(Platform.getConfigFolder().resolve(FILE_NAME))
    }

    internal fun loadFrom(path: Path) {
        val readResult = read(path)
        val sanitized = readResult.values.sanitize()
        localConfig = sanitized.toSnapshot()
        syncedConfig = null
        if (readResult.shouldWrite) {
            write(path, sanitized)
        }
        CobblemonIncubator.logger.info(
            "Loaded incubator config from {}: baseSpeed={}, speedUpgradeMultiplier={}, upgradedSpeed={}, displayMask={}, upgradeMask={}, filterMask={}, automationMask={}, geneFusion(enabled={}, chargePerLevel={}, costMultiplier={}, syringeMaxCharge={})",
            path,
            baseSpeed,
            speedUpgradeMultiplier,
            upgradedSpeed,
            displayMask,
            upgradeMask,
            filterMask,
            automationMask,
            geneFusionEnabled,
            geneFusionChargePerLevel,
            geneFusionCostMultiplier,
            geneFusionSyringeMaxCharge
        )
    }

    fun resolveSyncedMask(value: Int, fallback: Int): Int {
        return if (value and SYNC_MARKER != 0) value and SYNC_VALUE_MASK else fallback
    }

    fun enabled(mask: Int, flag: Int): Boolean = mask and flag != 0

    fun hasAnyFilterEnabled(mask: Int = filterMask): Boolean {
        return enabled(mask, FILTER_SPECIES) ||
            enabled(mask, FILTER_NATURE) ||
            enabled(mask, FILTER_ABILITY) ||
            enabled(mask, FILTER_GENDER) ||
            enabled(mask, FILTER_IVS) ||
            enabled(mask, FILTER_MIN_PERFECT_IVS) ||
            (enabled(mask, FILTER_REJECT_ACTION) && enabled(mask, FILTER_DELETE_REJECT_ACTION))
    }

    private data class ReadResult(val values: Values, val shouldWrite: Boolean)

    private fun read(path: Path): ReadResult {
        if (!Files.exists(path)) return ReadResult(Values(), shouldWrite = true)
        return try {
            val parsed = Files.newBufferedReader(path, StandardCharsets.UTF_8).use { reader ->
                gson.fromJson(reader, Values::class.java)
            }
            if (parsed == null) {
                ReadResult(Values(), shouldWrite = true)
            } else {
                ReadResult(parsed, shouldWrite = true)
            }
        } catch (t: Throwable) {
            CobblemonIncubator.logger.error(
                "Failed to parse $path; using default values without overwriting the existing file",
                t
            )
            ReadResult(Values(), shouldWrite = false)
        }
    }

    private fun write(path: Path, config: Values) {
        runCatching {
            Files.createDirectories(path.parent)
            Files.newBufferedWriter(path, StandardCharsets.UTF_8).use { writer ->
                gson.toJson(config, writer)
            }
        }.onFailure {
            CobblemonIncubator.logger.error("Failed to write incubator config to $path", it)
        }
    }

    private fun Values.sanitize(): Values {
        baseSpeed = baseSpeed.coerceIn(1, 100_000)
        speedUpgradeMultiplier = speedUpgradeMultiplier
            .takeIf { it.isFinite() }
            ?.coerceIn(0.01, 1_000.0)
            ?: 2.0
        display = display ?: DisplayOptions()
        upgrades = upgrades ?: UpgradeOptions()
        filters = filters ?: FilterOptions()
        automation = automation ?: AutomationOptions()
        geneFusion = geneFusion ?: GeneFusionOptions()
        geneFusion?.chargePerLevel = geneFusion!!.chargePerLevel
            .takeIf { it.isFinite() }
            ?.coerceIn(0.1, 1000.0)
            ?: 0.5
        geneFusion?.costMultiplier = geneFusion!!.costMultiplier
            .takeIf { it.isFinite() }
            ?.coerceIn(0.01, 1000.0)
            ?: 1.0
        geneFusion?.syringeMaxCharge = geneFusion!!.syringeMaxCharge.coerceIn(1, 100_000)
        return this
    }

    private fun Values.toSnapshot(): Snapshot {
        val d = display ?: DisplayOptions()
        val u = upgrades ?: UpgradeOptions()
        val f = filters ?: FilterOptions()
        val a = automation ?: AutomationOptions()
        val g = geneFusion ?: GeneFusionOptions()
        return Snapshot(
            baseSpeed = baseSpeed,
            speedUpgradeMultiplier = speedUpgradeMultiplier,
            ignoreFilterOnShiny = ignoreFilterOnShiny,
            displayMask = maskOf(
                DISPLAY_MODEL to d.pokemonModel,
                DISPLAY_SPECIES to d.species,
                DISPLAY_NATURE to d.nature,
                DISPLAY_ABILITY to d.ability,
                DISPLAY_IVS to d.ivs,
                DISPLAY_GENDER to d.gender
            ),
            upgradeMask = maskOf(
                UPGRADE_SPEED to u.speed,
                UPGRADE_PC to u.pc,
                UPGRADE_FILTER to u.filter,
                UPGRADE_ANALYSE to u.analyse
            ),
            filterMask = maskOf(
                FILTER_SPECIES to f.species,
                FILTER_NATURE to f.nature,
                FILTER_ABILITY to f.ability,
                FILTER_GENDER to f.gender,
                FILTER_IVS to f.ivs,
                FILTER_MIN_PERFECT_IVS to f.minPerfectIvs,
                FILTER_REJECT_ACTION to f.rejectAction,
                FILTER_DELETE_REJECT_ACTION to f.deleteRejectedEggs
            ),
            automationMask = maskOf(
                AUTOMATION_INPUT to a.autoInputFromPastures,
                AUTOMATION_OUTPUT to a.autoOutputToInventories
            ),
            geneFusionEnabled = g.isEnabled,
            geneFusionChargePerLevel = g.chargePerLevel,
            geneFusionCostMultiplier = g.costMultiplier,
            geneFusionSyringeMaxCharge = g.syringeMaxCharge
        ).sanitize()
    }

    private fun syncMask(mask: Int): Int = (mask and SYNC_VALUE_MASK) or SYNC_MARKER

    private fun maskOf(vararg entries: Pair<Int, Boolean>): Int {
        return entries.fold(0) { mask, (flag, enabled) -> if (enabled) mask or flag else mask }
    }
}
