package com.nbp.cobblemon_incubator.network

import com.nbp.cobblemon_incubator.CobblemonIncubator
import com.nbp.cobblemon_incubator.config.IncubatorConfig
import dev.architectury.networking.NetworkManager
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.codec.StreamCodec
import net.minecraft.network.protocol.common.custom.CustomPacketPayload
import net.minecraft.resources.ResourceLocation

data class SyncConfigPacket(
    val snapshot: IncubatorConfig.Snapshot
) : CustomPacketPayload {

    companion object {
        val TYPE: CustomPacketPayload.Type<SyncConfigPacket> =
            CustomPacketPayload.Type(ResourceLocation.fromNamespaceAndPath(CobblemonIncubator.MOD_ID, "sync_config"))

        val CODEC: StreamCodec<RegistryFriendlyByteBuf, SyncConfigPacket> = StreamCodec.of(
            { buf, packet ->
                val cfg = packet.snapshot
                buf.writeVarInt(cfg.baseSpeed)
                buf.writeDouble(cfg.speedUpgradeMultiplier)
                buf.writeBoolean(cfg.ignoreFilterOnShiny)
                buf.writeVarInt(cfg.displayMask)
                buf.writeVarInt(cfg.upgradeMask)
                buf.writeVarInt(cfg.filterMask)
                buf.writeVarInt(cfg.automationMask)
                buf.writeBoolean(cfg.geneFusionEnabled)
                buf.writeDouble(cfg.geneFusionChargePerLevel)
                buf.writeDouble(cfg.geneFusionCostMultiplier)
                buf.writeVarInt(cfg.geneFusionSyringeMaxCharge)
            },
            { buf ->
                SyncConfigPacket(
                    IncubatorConfig.Snapshot(
                        baseSpeed = buf.readVarInt(),
                        speedUpgradeMultiplier = buf.readDouble(),
                        ignoreFilterOnShiny = buf.readBoolean(),
                        displayMask = buf.readVarInt(),
                        upgradeMask = buf.readVarInt(),
                        filterMask = buf.readVarInt(),
                        automationMask = buf.readVarInt(),
                        geneFusionEnabled = buf.readBoolean(),
                        geneFusionChargePerLevel = buf.readDouble(),
                        geneFusionCostMultiplier = buf.readDouble(),
                        geneFusionSyringeMaxCharge = buf.readVarInt()
                    ).sanitize()
                )
            }
        )

        fun handle(packet: SyncConfigPacket, context: NetworkManager.PacketContext) {
            context.queue {
                IncubatorConfig.applySyncedConfig(packet.snapshot)
            }
        }
    }

    override fun type(): CustomPacketPayload.Type<out CustomPacketPayload> = TYPE
}
