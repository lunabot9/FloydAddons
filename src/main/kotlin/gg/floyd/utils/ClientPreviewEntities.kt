package gg.floyd.utils

import net.minecraft.world.entity.Entity
import java.util.concurrent.atomic.AtomicInteger

/** Client-only entities have no server spawn packet to assign an ID in 26.2. */
object ClientPreviewEntities {
    private val nextId = AtomicInteger(-1_000_000)

    @JvmStatic
    fun <T : Entity> assignId(entity: T): T {
        entity.id = nextId.getAndDecrement()
        return entity
    }

    /** Render-only previews must remain available even when monsters cannot spawn in the world. */
    @JvmStatic
    fun <T : Entity> create(type: net.minecraft.world.entity.EntityType<T>, level: net.minecraft.world.level.Level): T? {
        //? if >=26.2 {
        /*val entity = type.create(level, net.minecraft.world.entity.EntitySpawnRequest(net.minecraft.world.entity.EntitySpawnReason.COMMAND, true))
        *///?} else {
        val entity = type.create(level, net.minecraft.world.entity.EntitySpawnReason.COMMAND)
        //?}
        return entity?.let(::assignId)
    }
}
