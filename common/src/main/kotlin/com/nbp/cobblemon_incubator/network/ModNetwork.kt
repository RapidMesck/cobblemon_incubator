package com.nbp.cobblemon_incubator.network

import com.nbp.cobblemon_incubator.config.IncubatorConfig
import dev.architectury.networking.NetworkManager
import dev.architectury.platform.Platform
import dev.architectury.utils.Env
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerPlayer

object ModNetwork {
    fun register() {
        NetworkManager.registerReceiver(
            NetworkManager.c2s(),
            EggPouchActionPacket.TYPE,
            EggPouchActionPacket.CODEC
        ) { packet, context ->
            EggPouchActionPacket.handle(packet, context)
        }

        if (Platform.getEnvironment() == Env.CLIENT) {
            NetworkManager.registerReceiver(
                NetworkManager.s2c(),
                SyncConfigPacket.TYPE,
                SyncConfigPacket.CODEC
            ) { packet, context ->
                SyncConfigPacket.handle(packet, context)
            }
        } else {
            NetworkManager.registerS2CPayloadType(
                SyncConfigPacket.TYPE,
                SyncConfigPacket.CODEC
            )
        }
    }

    fun sendToServer(packet: EggPouchActionPacket) {
        NetworkManager.sendToServer(packet)
    }

    fun sendConfigToPlayer(player: ServerPlayer) {
        if (NetworkManager.canPlayerReceive(player, SyncConfigPacket.TYPE)) {
            NetworkManager.sendToPlayer(player, SyncConfigPacket(IncubatorConfig.localSnapshot()))
        }
    }

    fun sendConfigToAll(server: MinecraftServer) {
        val players = server.playerList?.players ?: return
        if (players.isEmpty()) return
        val packet = SyncConfigPacket(IncubatorConfig.localSnapshot())
        for (player in players) {
            if (NetworkManager.canPlayerReceive(player, SyncConfigPacket.TYPE)) {
                NetworkManager.sendToPlayer(player, packet)
            }
        }
    }
}
