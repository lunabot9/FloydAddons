package gg.floyd.features.impl.render

import com.mojang.authlib.GameProfile
import gg.floyd.FloydAddonsMod.mc
import gg.floyd.features.impl.cosmetic.*
import io.netty.buffer.Unpooled
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.player.RemotePlayer
import net.minecraft.network.RegistryFriendlyByteBuf
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import java.util.EnumSet
import java.util.UUID

/** Two offline QA players: a listed target and an unlisted NPC to check the real-player gate. */
object PlayerEspFixture {
    private val listedId = UUID.fromString("a90d9904-1234-4567-8901-111111111111")
    private val npcId = UUID.fromString("a90d9904-1234-4567-8901-222222222222")

    fun setEnabled(enabled: Boolean, distance: Double = 7.0, side: Double = 2.0, cosmetics: Boolean = false) {
        check(FabricLoader.getInstance().isDevelopmentEnvironment && mc.singleplayerServer != null) { "Offline development QA only" }
        require(distance.isFinite() && distance in 0.0001..64.0 && side.isFinite() && side in 0.0..16.0)
        val level = checkNotNull(mc.level)
        val connection = checkNotNull(mc.connection)
        for (id in listOf(listedId, npcId)) {
            level.players().firstOrNull { it.uuid == id }?.let { level.removeEntity(it.id, Entity.RemovalReason.DISCARDED) }
        }
        connection.handlePlayerInfoRemove(ClientboundPlayerInfoRemovePacket(listOf(listedId, npcId)))
        val ids = setOf(listedId, npcId)
        FloydSharedCosmetics.applyDirectoryForTesting(ids, emptyMap())
        FloydCape.retainShared(emptySet())
        if (!enabled) return
        if (cosmetics) {
            val pixels = CapePixels.encode(16, 24, intArrayOf(100)) { _, x, y ->
                if ((x / 4 + y / 4) % 2 == 0) 0xff00ffff.toInt() else 0xffba00ff.toInt()
            }
            val bytes = java.util.Base64.getDecoder().decode(pixels)
            val hash = CapePixels.id(bytes)
            FloydCape.installShared(hash, CapePixels.decode(bytes))
            FloydSharedCosmetics.applyDirectoryForTesting(ids, mapOf(
                listedId to SharedAppearance(cape = SharedCapeAppearance(true, hash),
                    chinaHat = SharedChinaHat(enabled = true, colorMode = 1, angles = 16, brim = 0x00ffff)),
                npcId to SharedAppearance(model = SharedModelAppearance(true, "Low Poly Tung"))
            ))
        }
        val self = checkNotNull(mc.player)
        val buffer = RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess())
        try {
            buffer.writeEnumSet(EnumSet.of(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER, ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED), ClientboundPlayerInfoUpdatePacket.Action::class.java)
            buffer.writeVarInt(1)
            buffer.writeUUID(listedId)
            buffer.writeUtf("EspTestPlayer")
            buffer.writeVarInt(0) // profile properties
            buffer.writeBoolean(true)
            connection.handlePlayerInfoUpdate(ClientboundPlayerInfoUpdatePacket.STREAM_CODEC.decode(buffer))
        } finally { buffer.release() }
        connection.getPlayerInfo(listedId)?.setTabListDisplayName(
            net.minecraft.network.chat.Component.literal("[63] ").withStyle(net.minecraft.ChatFormatting.GREEN)
                .append(net.minecraft.network.chat.Component.literal("EspTestPlayer").withStyle(net.minecraft.ChatFormatting.AQUA)))
        for ((id, x) in listOf(listedId to -side, npcId to side)) {
            val player = RemotePlayer(level, GameProfile(id, if (id == listedId) "EspTestPlayer" else "EspTestNPC"))
            gg.floyd.utils.ClientPreviewEntities.assignId(player)
            player.setPos(self.x + x, self.y, self.z - distance)
            if (cosmetics) {
                player.yRot = 180f
                player.yHeadRot = 180f
                player.yBodyRot = 180f
                level.addEntity(player)
                if (id == npcId) check(FloydPlayerModel.selectedModelFor(player.id) == "Low Poly Tung")
                continue
            }
            player.yRot = 0f
            player.yHeadRot = 0f
            player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack(Items.DIAMOND_SWORD))
            player.setItemSlot(EquipmentSlot.HEAD, ItemStack(Items.DIAMOND_HELMET))
            player.setItemSlot(EquipmentSlot.CHEST, ItemStack(Items.NETHERITE_CHESTPLATE))
            player.setItemSlot(EquipmentSlot.LEGS, ItemStack(Items.IRON_LEGGINGS))
            player.setItemSlot(EquipmentSlot.FEET, ItemStack(Items.GOLDEN_BOOTS))
            player.setItemSlot(EquipmentSlot.OFFHAND, ItemStack(Items.SHIELD))
            player.health = 17f
            level.addEntity(player)
        }
    }
}
