package com.nbp.cobblemon_incubator.util

import com.cobblemon.mod.common.Cobblemon
import com.cobblemon.mod.common.api.events.CobblemonEvents
import com.cobblemon.mod.common.api.events.pokemon.HatchEggEvent
import com.cobblemon.mod.common.api.pokemon.PokemonProperties
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies
import com.cobblemon.mod.common.api.pokemon.feature.FlagSpeciesFeature
import com.cobblemon.mod.common.api.pokemon.stats.Stats
import com.cobblemon.mod.common.pokemon.FormData
import com.cobblemon.mod.common.pokemon.Gender
import com.cobblemon.mod.common.pokemon.Pokemon
import com.nbp.cobblemon_incubator.CobblemonIncubator
import com.nbp.cobblemon_incubator.config.IncubatorConfig
import net.minecraft.ChatFormatting
import net.minecraft.core.component.DataComponents
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.resources.ResourceLocation
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.item.ItemStack
import java.lang.reflect.Method
import java.util.UUID
import kotlin.random.Random

object CobbreedingCompat {
    private val timerId = ResourceLocation.fromNamespaceAndPath("cobbreeding", "timer")
    private val nameId = ResourceLocation.fromNamespaceAndPath("cobbreeding", "name")

    private val extractPropertiesMethod: Method? by lazy {
        runCatching {
            Class.forName("ludichat.cobbreeding.EggUtilities")
                .methods
                .firstOrNull { method ->
                    method.name == "extractProperties" &&
                        method.parameterTypes.size == 1 &&
                        ItemStack::class.java.isAssignableFrom(method.parameterTypes[0])
                }
        }.getOrNull()
    }

    private val createEggMethod: Method? by lazy {
        runCatching {
            Class.forName("ludichat.cobbreeding.EggUtilities")
                .methods
                .firstOrNull { method ->
                    method.name == "getEggFromPokemonProperties" &&
                        method.parameterTypes.size >= 1 &&
                        PokemonProperties::class.java.isAssignableFrom(method.parameterTypes[0])
                }
        }.getOrNull()
    }

    private val randomEggMethod: Method? by lazy {
        runCatching {
            Class.forName("ludichat.cobbreeding.EggUtilities")
                .methods
                .firstOrNull { method ->
                    method.name == "randomEgg" && method.parameterTypes.isEmpty()
                }
        }.getOrNull()
    }

    fun isRandomEgg(properties: PokemonProperties?): Boolean {
        return properties?.species.equals("random", ignoreCase = true)
    }

    private fun resolveRandomForm(): FormData? {
        val fromCobbreeding = runCatching {
            randomEggMethod?.invoke(null) as? FormData
        }.onFailure {
            CobblemonIncubator.logger.warn("Falha ao sortear especie aleatoria via Cobbreeding", it)
        }.getOrNull()
        if (fromCobbreeding != null) return fromCobbreeding

        return runCatching { PokemonSpecies.random().standardForm }.getOrNull()
    }

    fun isEgg(stack: ItemStack): Boolean {
        if (stack.isEmpty) return false
        return extractProperties(stack) != null || BuiltInRegistries.ITEM.getKey(stack.item).namespace == "cobbreeding"
    }

    fun extractProperties(stack: ItemStack): PokemonProperties? {
        if (stack.isEmpty) return null

        val customData = stack.get(DataComponents.CUSTOM_DATA)
        if (customData != null) {
            val tag = customData.copyTag()
            if (tag.contains("PouchEggProps")) {
                val propStr = tag.getString("PouchEggProps")
                if (propStr.isNotBlank()) {
                    val parsed = runCatching { PokemonProperties.parse(propStr) }.getOrNull()
                    if (parsed != null) {
                        if (tag.contains("PouchEggGender")) {
                            val genderName = tag.getString("PouchEggGender")
                            val gender = runCatching { Gender.valueOf(genderName) }.getOrNull()
                            if (gender != null) parsed.gender = gender
                        }
                        return parsed
                    }
                }
            }
        }

        return runCatching {
            extractPropertiesMethod?.invoke(null, stack) as? PokemonProperties
        }.onFailure {
            CobblemonIncubator.logger.debug("Nao foi possivel ler propriedades do ovo Cobbreeding", it)
        }.getOrNull()
    }

    fun getEggName(stack: ItemStack): String? {
        val component = BuiltInRegistries.DATA_COMPONENT_TYPE.get(nameId)
        @Suppress("UNCHECKED_CAST")
        return component?.let { stack.get(it as net.minecraft.core.component.DataComponentType<String>) }
    }

    fun getTimer(stack: ItemStack): Int? {
        val customData = stack.get(DataComponents.CUSTOM_DATA)
        if (customData != null) {
            val tag = customData.copyTag()
            if (tag.contains("PouchEggTimer")) {
                return tag.getInt("PouchEggTimer")
            }
        }
        val component = BuiltInRegistries.DATA_COMPONENT_TYPE.get(timerId)
        @Suppress("UNCHECKED_CAST")
        return component?.let { stack.get(it as net.minecraft.core.component.DataComponentType<Int>) }
    }

    fun setTimer(stack: ItemStack, timer: Int) {
        val component = BuiltInRegistries.DATA_COMPONENT_TYPE.get(timerId) ?: return
        @Suppress("UNCHECKED_CAST")
        stack.set(component as net.minecraft.core.component.DataComponentType<Int>, timer.coerceAtLeast(0))
    }

    private fun findSpecies(speciesId: String) = PokemonSpecies.species.firstOrNull {
        it.resourceIdentifier.toString().equals(speciesId, ignoreCase = true) ||
            it.resourceIdentifier.path.equals(speciesId.substringAfter(':'), ignoreCase = true)
    }

    /**
     * Cobbreeding does not roll the egg's gender until it actually hatches, so eggs sitting in the
     * incubator have no gender to show. We roll it ourselves from the species' gender ratio using a
     * seed derived from the egg's own fixed data (species/form/nature/ability/ivs/moves), so repeated
     * calls for the same egg always agree, and lock it onto [properties] so the eventual hatch matches.
     */
    fun resolveGender(properties: PokemonProperties): Gender? {
        properties.gender?.let { return it }
        val rolled = rollGender(properties) ?: return null
        properties.gender = rolled
        return rolled
    }

    fun resolveGenderName(properties: PokemonProperties): String? = resolveGender(properties)?.name

    fun sanitizeForClientDisplay(
        properties: PokemonProperties,
        includeModel: Boolean = true
    ): PokemonProperties? {
        val resolvedGender = if (IncubatorConfig.displayGender) resolveGender(properties) else null
        val includeSpeciesData = IncubatorConfig.displaySpecies || (includeModel && IncubatorConfig.displayPokemonModel)

        val sanitized = PokemonProperties()
        var hasAny = false

        if (includeSpeciesData) {
            if (!properties.species.isNullOrBlank()) {
                sanitized.species = properties.species
                hasAny = true
            }
            if (!properties.form.isNullOrBlank()) {
                sanitized.form = properties.form
            }
            if (properties.shiny == true) {
                sanitized.shiny = true
            }
            if (!properties.aspects.isNullOrEmpty()) {
                sanitized.aspects = HashSet(properties.aspects)
            }
            if (!properties.pokeball.isNullOrBlank()) {
                sanitized.pokeball = properties.pokeball
            }
        }
        if (IncubatorConfig.displayNature && !properties.nature.isNullOrBlank()) {
            sanitized.nature = properties.nature
            hasAny = true
        }
        if (IncubatorConfig.displayAbility && !properties.ability.isNullOrBlank()) {
            sanitized.ability = properties.ability
            hasAny = true
        }
        if (IncubatorConfig.displayIvs && properties.ivs != null) {
            sanitized.ivs = properties.ivs
            hasAny = true
        }
        if (IncubatorConfig.displayGender && resolvedGender != null) {
            sanitized.gender = resolvedGender
            hasAny = true
        }

        return if (hasAny) sanitized else null
    }

    private fun rollGender(properties: PokemonProperties): Gender? {
        val speciesId = properties.species ?: return null
        val species = findSpecies(speciesId) ?: return null
        val possible = species.possibleGenders
        if (possible.size <= 1) return possible.firstOrNull()
        if (Gender.GENDERLESS in possible) return Gender.GENDERLESS

        val seed = properties.asString(" ").hashCode().toLong()
        val random = Random(seed)

        val allForms = species.forms
        val isGenderedForms = allForms.any { it.maleRatio == 1F } && allForms.any { it.maleRatio == 0F }
        if (isGenderedForms) {
            return if (random.nextFloat() < 0.5F) Gender.MALE else Gender.FEMALE
        }

        val form = properties.form?.let { formId ->
            species.forms.firstOrNull {
                it.formOnlyShowdownId().equals(formId, true) || it.name.equals(formId, true)
            }
        } ?: species.standardForm

        if (form.possibleGenders.size <= 1) return form.possibleGenders.firstOrNull()

        val ratio = if (form.maleRatio in 0F..1F) form.maleRatio else species.maleRatio
        return if (random.nextFloat() < ratio) Gender.MALE else Gender.FEMALE
    }

    fun getSpeciesDisplayName(stack: ItemStack): Component {
        val properties = extractProperties(stack)
        val speciesId = properties?.species ?: return Component.translatable("tooltip.cobblemon_incubator.unknown_pokemon")
        val species = findSpecies(speciesId)
        val isShiny = properties.shiny == true
        val baseName = species?.translatedName ?: Component.literal(displayName(speciesId))
        val name = if (isShiny) Component.literal("★ ").append(baseName) else baseName
        val tooltip = buildPokemonTooltip(properties)
        return name.copy().withStyle { style ->
            style
                .withColor(if (isShiny) ChatFormatting.GOLD else ChatFormatting.GREEN)
                .withUnderlined(true)
                .withHoverEvent(HoverEvent(HoverEvent.Action.SHOW_TEXT, tooltip))
        }
    }

    fun getSpeciesDisplayName(pokemon: Pokemon): Component {
        val isShiny = pokemon.shiny
        val baseName = pokemon.species.translatedName
        val name = if (isShiny) Component.literal("★ ").append(baseName) else baseName
        val tooltip = buildPokemonTooltip(pokemon)
        return name.copy().withStyle { style ->
            style
                .withColor(if (isShiny) ChatFormatting.GOLD else ChatFormatting.GREEN)
                .withUnderlined(true)
                .withHoverEvent(HoverEvent(HoverEvent.Action.SHOW_TEXT, tooltip))
        }
    }

    private fun buildPokemonTooltip(pokemon: Pokemon): Component {
        val nature = nameComponent(pokemon.nature.name.toString())
        val ability = nameComponent(pokemon.ability.name)
        val ivs = pokemon.ivs

        val builder = Component.empty()
        if (pokemon.shiny) {
            builder.append(Component.literal("★ Shiny").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                .append("\n")
        }
        return builder
            .append(Component.translatable("tooltip.cobblemon_incubator.nature", nature))
            .append("\n")
            .append(Component.translatable("tooltip.cobblemon_incubator.ability", ability))
            .append("\n")
            .append(
                Component.translatable(
                    "tooltip.cobblemon_incubator.ivs",
                    ivs.getOrDefault(Stats.HP),
                    ivs.getOrDefault(Stats.ATTACK),
                    ivs.getOrDefault(Stats.DEFENCE),
                    ivs.getOrDefault(Stats.SPECIAL_ATTACK),
                    ivs.getOrDefault(Stats.SPECIAL_DEFENCE),
                    ivs.getOrDefault(Stats.SPEED)
                )
            )
            .withStyle(ChatFormatting.GRAY)
    }

    private fun buildPokemonTooltip(properties: PokemonProperties): Component {
        val nature = nameComponent(properties.nature)
        val ability = nameComponent(properties.ability)
        val ivs = properties.ivs

        val builder = Component.empty()
        if (properties.shiny == true) {
            builder.append(Component.literal("★ Shiny").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD))
                .append("\n")
        }
        return builder
            .append(Component.translatable("tooltip.cobblemon_incubator.nature", nature))
            .append("\n")
            .append(Component.translatable("tooltip.cobblemon_incubator.ability", ability))
            .append("\n")
            .append(
                if (ivs == null) {
                    Component.translatable("tooltip.cobblemon_incubator.ivs_unknown")
                } else {
                    Component.translatable(
                        "tooltip.cobblemon_incubator.ivs",
                        ivs.getOrDefault(Stats.HP),
                        ivs.getOrDefault(Stats.ATTACK),
                        ivs.getOrDefault(Stats.DEFENCE),
                        ivs.getOrDefault(Stats.SPECIAL_ATTACK),
                        ivs.getOrDefault(Stats.SPECIAL_DEFENCE),
                        ivs.getOrDefault(Stats.SPEED)
                    )
                }
            )
            .withStyle(ChatFormatting.GRAY)
    }

    private fun displayName(value: String?): String {
        val clean = value?.substringAfter(':')?.substringAfterLast('/') ?: return "Any"
        return clean.split('-', '_', ' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
    }

    private fun nameComponent(value: String?): Component {
        val clean = value?.substringAfter(':')?.substringAfterLast('/')
        if (clean.isNullOrBlank()) return Component.translatable("gui.cobblemon_incubator.value.any")
        val formatted = clean.split('-', '_', ' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                word.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            }
        return Component.literal(formatted)
    }

    fun hatchToPc(player: ServerPlayer, ownerUuid: UUID, egg: ItemStack): Pokemon? {
        val properties = extractProperties(egg) ?: return null
        val rawSpecies = properties.species ?: return null
        if (isRandomEgg(properties)) {
            val randomForm = resolveRandomForm() ?: return null
            properties.species = randomForm.species.showdownId()
            properties.form = randomForm.formOnlyShowdownId()
        } else if (PokemonSpecies.getByName(rawSpecies) == null && findSpecies(rawSpecies) == null) {
            return null
        }

        return runCatching {
            val pc = Cobblemon.storage.getPC(ownerUuid, player.registryAccess())
            if (pc.getFirstAvailablePosition() == null) {
                player.sendSystemMessage(Component.translatable("message.cobblemon_incubator.pc_full"))
                return@runCatching null
            }

            // Apply form aspects before creation (matches Cobbreeding's PokemonEgg.resolveForm)
            val desiredForm = properties.form
            val resolvedSpeciesId = properties.species
            if (desiredForm != null && resolvedSpeciesId != null) {
                val resolvedForm = findSpecies(resolvedSpeciesId)?.forms?.firstOrNull { form ->
                    form.formOnlyShowdownId().equals(desiredForm, ignoreCase = true) ||
                        form.name.equals(desiredForm, ignoreCase = true) ||
                        form.name.replace(" ", "").equals(desiredForm.replace(" ", ""), ignoreCase = true)
                }
                resolvedForm?.aspects?.forEach { aspect ->
                    properties.customProperties.add(FlagSpeciesFeature(aspect, true))
                }
            }

            resolveGender(properties)
            CobblemonEvents.HATCH_EGG_PRE.post(HatchEggEvent.Pre(properties, player))
            val pokemon = properties.create()
            pokemon.setFriendship(120)

            // Ensure form is preserved for datapack forms (e.g. Laser's Fakemon)
            if (desiredForm != null && !desiredForm.equals(pokemon.form.name, ignoreCase = true)) {
                val resolved = pokemon.species.forms.firstOrNull { form ->
                    form.formOnlyShowdownId().equals(desiredForm, ignoreCase = true) ||
                        form.name.equals(desiredForm, ignoreCase = true) ||
                        form.name.replace(" ", "").equals(desiredForm.replace(" ", ""), ignoreCase = true)
                }
                if (resolved != null) {
                    pokemon.form = resolved
                }
            }

            if (!pc.add(pokemon)) {
                player.sendSystemMessage(Component.translatable("message.cobblemon_incubator.pc_full"))
                return@runCatching null
            }
            Cobblemon.playerDataManager.getPokedexData(ownerUuid).obtain(pokemon)
            CobblemonEvents.HATCH_EGG_POST.post(HatchEggEvent.Post(player, pokemon))
            pokemon
        }.onFailure {
            CobblemonIncubator.logger.error("Falha ao chocar ovo para o PC", it)
        }.getOrNull()
    }

    fun createFusedEgg(properties: PokemonProperties, timer: Int): ItemStack? {
        return runCatching {
            createEggMethod?.invoke(null, properties, timer as Int?) as? ItemStack
        }.onFailure {
            CobblemonIncubator.logger.error("Falha ao criar ovo fusionado via Cobbreeding", it)
        }.getOrNull()
    }
}
