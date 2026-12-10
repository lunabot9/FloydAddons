package gg.floyd.features.impl.render

import gg.floyd.FloydAddonsMod.mc
import gg.floyd.utils.ClientPreviewEntities
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand

/** Stationary client-only mobs and separate owner/health holograms for rendering proof. */
object SlayerBossVisibilityFixture {
    private val entities = linkedMapOf<String,Entity>()
    fun create() {
        check(FabricLoader.getInstance().isDevelopmentEnvironment && mc.singleplayerServer != null) { "Offline development QA only" }
        val level=checkNotNull(mc.level); val player=checkNotNull(mc.player)
        clear()
        fun spawn(key:String,type:String,x:Double,name:String?=null,y:Double=player.y):Entity {
            val entity=checkNotNull(ClientPreviewEntities.create(BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.withDefaultNamespace(type)).orElseThrow(),level))
            entity.setPos(player.x+x,y,player.z-7)
            if(name!=null) { entity.customName=Component.literal(name);entity.isCustomNameVisible=true }
            if(entity is ArmorStand) { entity.isInvisible=true;entity.isNoGravity=true }
            level.addEntity(entity);entities[key]=entity
            return entity
        }
        spawn("ownBoss","wolf",-2.5)
        spawn("ownOwner","armor_stand",-2.5,"§b${player.gameProfile.name}'s §cSLAYER BOSS",player.y+1.2)
        spawn("ownHealth","armor_stand",-2.5,"§aSven Packmaster §c8M/8M❤",player.y+.9)
        spawn("otherBoss","wolf",2.5)
        spawn("otherOwner","armor_stand",2.5,"§bKoluszki's §cSLAYER BOSS",player.y+1.2)
        spawn("otherHealth","armor_stand",2.5,"§aSven Packmaster §c8M/8M❤",player.y+.9)
        spawn("ordinaryMob","cow",5.5,"Ordinary mob")
    }
    fun changeOtherOwner(own:Boolean) {
        check(mc.singleplayerServer!=null)
        entities["otherOwner"]?.customName=Component.literal("§b${if(own)mc.player?.gameProfile?.name else "Koluszki"}'s §cSLAYER BOSS")
    }
    fun clear() { val level=mc.level; entities.values.forEach { level?.removeEntity(it.id,Entity.RemovalReason.DISCARDED) };entities.clear() }
    fun state()=entities.mapValues { it.value.id }
}
