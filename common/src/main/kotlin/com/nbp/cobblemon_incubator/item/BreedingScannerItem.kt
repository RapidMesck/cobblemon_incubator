package com.nbp.cobblemon_incubator.item

import com.cobblemon.mod.common.block.PastureBlock
import com.cobblemon.mod.common.block.entity.PokemonPastureBlockEntity
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity
import com.nbp.cobblemon_incubator.CobblemonIncubator
import com.nbp.cobblemon_incubator.util.CobbreedingPreviewCompat
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.InteractionResult
import net.minecraft.world.item.Item
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.TooltipFlag
import net.minecraft.world.item.context.UseOnContext

class BreedingScannerItem(properties: Properties) : Item(properties) {
    override fun useOn(context: UseOnContext): InteractionResult {
        val level = context.level
        val player = context.player
        if (level.isClientSide) return InteractionResult.SUCCESS
        if (player !is ServerPlayer) return InteractionResult.PASS

        try {
            val clickedPos = context.clickedPos
            val state = level.getBlockState(clickedPos)
            val blockEntity = level.getBlockEntity(clickedPos)

            val pastureEntity = when {
                blockEntity is PokemonPastureBlockEntity -> blockEntity
                state.block is PastureBlock -> {
                    val basePos = (state.block as PastureBlock).getBasePosition(state, clickedPos)
                    level.getBlockEntity(basePos) as? PokemonPastureBlockEntity
                }
                else -> null
            }

            if (pastureEntity == null) {
                player.sendSystemMessage(
                    Component.translatable("message.cobblemon_incubator.breeding_scanner.use_on_pasture")
                        .withStyle(ChatFormatting.YELLOW)
                )
                return InteractionResult.FAIL
            }

            val tetherings = try {
                pastureEntity.tetheredPokemon.toList()
            } catch (e: Throwable) {
                CobblemonIncubator.logger.warn("Failed to read pasture tethered pokemon", e)
                emptyList()
            }

            val pokemon = tetherings.mapNotNull { tethering ->
                try {
                    val entity = level.getEntity(tethering.entityId) as? PokemonEntity
                    entity?.pokemon ?: tethering.getPokemon()
                } catch (e: Throwable) {
                    CobblemonIncubator.logger.debug("Failed to resolve pokemon for pasture tethering: ${tethering.pokemonId}", e)
                    null
                }
            }

            val report = CobbreedingPreviewCompat.buildReport(pokemon)
            report.forEach(player::sendSystemMessage)
            return InteractionResult.SUCCESS
        } catch (e: Throwable) {
            CobblemonIncubator.logger.error("Error using Breeding Scanner on pasture", e)
            player.sendSystemMessage(
                Component.translatable("message.cobblemon_incubator.breeding_scanner.error")
                    .withStyle(ChatFormatting.RED)
            )
            return InteractionResult.FAIL
        }
    }

    override fun appendHoverText(
        stack: ItemStack,
        context: TooltipContext,
        tooltipComponents: MutableList<Component>,
        tooltipFlag: TooltipFlag
    ) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag)
        tooltipComponents.add(
            Component.translatable("item.cobblemon_incubator.breeding_scanner.description")
                .withStyle(ChatFormatting.GRAY)
        )
    }
}
