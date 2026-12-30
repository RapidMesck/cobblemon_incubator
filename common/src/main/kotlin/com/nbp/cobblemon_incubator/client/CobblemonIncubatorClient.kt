package com.nbp.cobblemon_incubator.client

import com.nbp.cobblemon_incubator.client.screen.EggIncubatorScreen
import com.nbp.cobblemon_incubator.client.screen.EggPouchScreen
import com.nbp.cobblemon_incubator.client.screen.GeneFusionScreen
import com.nbp.cobblemon_incubator.config.IncubatorConfig
import com.nbp.cobblemon_incubator.registry.ModRegistries
import dev.architectury.event.events.client.ClientPlayerEvent
import dev.architectury.registry.menu.MenuRegistry
import dev.architectury.registry.client.rendering.RenderTypeRegistry
import net.minecraft.client.renderer.RenderType

object CobblemonIncubatorClient {
    fun registerScreen() {
        MenuRegistry.registerScreenFactory(ModRegistries.EGG_INCUBATOR_MENU.get(), ::EggIncubatorScreen)
        MenuRegistry.registerScreenFactory(ModRegistries.GENE_FUSION_MENU.get(), ::GeneFusionScreen)
        MenuRegistry.registerScreenFactory(ModRegistries.EGG_POUCH_MENU.get(), ::EggPouchScreen)
    }

    fun registerRenderTypes() {
        RenderTypeRegistry.register(RenderType.translucent(), ModRegistries.EGG_INCUBATOR.get())
        RenderTypeRegistry.register(RenderType.translucent(), ModRegistries.GENE_FUSION.get())
        RenderTypeRegistry.register(RenderType.cutout(), ModRegistries.EGG_INCUBATOR.get())
        RenderTypeRegistry.register(RenderType.cutout(), ModRegistries.GENE_FUSION.get())
    }

    fun registerClientEvents() {
        ClientPlayerEvent.CLIENT_PLAYER_QUIT.register { _ ->
            IncubatorConfig.clearSyncedConfig()
        }
    }

    fun init() {
        registerScreen()
        registerRenderTypes()
        registerClientEvents()
    }
}
