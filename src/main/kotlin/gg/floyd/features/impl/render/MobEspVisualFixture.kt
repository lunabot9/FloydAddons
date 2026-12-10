package gg.floyd.features.impl.render

import gg.floyd.FloydAddonsMod.mc
import gg.floyd.utils.ClientPreviewEntities
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Entity
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items

/** Offline-only proof of filtered silhouettes, per-filter colors, health, and six equipment slots. */
object MobEspVisualFixture {
    private val ids = mutableListOf<Int>()
    fun create(star: Boolean = false) {
        check(FabricLoader.getInstance().isDevelopmentEnvironment && mc.singleplayerServer != null) { "Offline development QA only" }
        val level = checkNotNull(mc.level)
        val player = checkNotNull(mc.player)
        ids.forEach { level.removeEntity(it, Entity.RemovalReason.DISCARDED) }; ids.clear()
        val zombie = checkNotNull(ClientPreviewEntities.create(BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.withDefaultNamespace("zombie")).orElseThrow(), level) as? LivingEntity)
        zombie.setPos(player.x - 2, player.y, player.z - 7)
        zombie.customName = Component.literal("Test Zombie").withStyle(ChatFormatting.AQUA)
        zombie.health = 17f
        zombie.setItemSlot(EquipmentSlot.HEAD, ItemStack(Items.DIAMOND_HELMET))
        zombie.setItemSlot(EquipmentSlot.CHEST, ItemStack(Items.NETHERITE_CHESTPLATE))
        zombie.setItemSlot(EquipmentSlot.LEGS, ItemStack(Items.IRON_LEGGINGS))
        zombie.setItemSlot(EquipmentSlot.FEET, ItemStack(Items.GOLDEN_BOOTS))
        zombie.setItemSlot(EquipmentSlot.MAINHAND, ItemStack(Items.DIAMOND_SWORD))
        zombie.setItemSlot(EquipmentSlot.OFFHAND, ItemStack(Items.SHIELD))
        level.addEntity(zombie); ids.add(zombie.id)
        if (star) {
            val label = checkNotNull(ClientPreviewEntities.create(BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.withDefaultNamespace("armor_stand")).orElseThrow(), level) as? net.minecraft.world.entity.decoration.ArmorStand)
            label.setPos(zombie.x, zombie.y + 2.2, zombie.z)
            label.customName = Component.literal("✯ Star Zombie")
            label.isInvisible = true
            level.addEntity(label); ids.add(label.id)
        }
        val cow = checkNotNull(ClientPreviewEntities.create(BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.withDefaultNamespace("cow")).orElseThrow(), level) as? LivingEntity)
        cow.setPos(player.x + 2, player.y, player.z - 7)
        cow.customName = Component.literal("Test Cow").withStyle(ChatFormatting.GREEN)
        level.addEntity(cow); ids.add(cow.id)
        FloydMobEsp.clearFilters()
        if (!star) FloydMobEsp.addTypeFilter("minecraft:zombie")
        FloydMobEsp.addTypeFilter("minecraft:cow")
        FloydMobEsp.setTypeFilterColor("minecraft:cow", "55FF55", false)
    }
}
