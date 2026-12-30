package gg.floyd.features.impl.hiders

import gg.floyd.events.TickEvent
import gg.floyd.events.WorldEvent
import gg.floyd.events.core.on
import gg.floyd.features.Category
import gg.floyd.features.Module
import gg.floyd.features.impl.render.SlayerBossOwnership
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player
import kotlin.math.abs

object FloydHideOthersSlayerBosses : Module(
    name = "Hide Others Slayer Bosses",
    category = Category.HIDERS,
    description = "Hides Slayer bosses labeled with another player's name. Keeps your own boss and unconfirmed mobs visible."
) {
    private var hidden = emptySet<Int>()
    private var matches = emptyMap<Int, SlayerBossOwnership.Label>()
    private val suppressed = linkedSetOf<Int>()
    private var renderChecks = 0L
    private val healthText = Regex("[❤♥]|[0-9,.]+[kKmMbB]?/[0-9,.]+[kKmMbB]?")
    private fun point(e: Entity) = SlayerBossOwnership.Point(e.id,e.x,e.y,e.z)

    init {
        on<TickEvent.End> { scan() }
        on<WorldEvent.Unload> { clear() }
    }

    private fun scan() {
        val level = mc.level ?: return clear()
        val player = mc.player ?: return clear()
        val entities = level.entitiesForRendering().filterNot { it.isRemoved }.toList()
        val stands = entities.filterIsInstance<ArmorStand>()
        val labels = stands.mapNotNull { stand ->
            SlayerBossOwnership.owner(stand.customName?.string ?: "")?.let { SlayerBossOwnership.Label(point(stand),it) }
        }
        val mobs = entities.filterIsInstance<LivingEntity>().filterNot { it is ArmorStand || it is Player || !it.isAlive }
        matches = SlayerBossOwnership.match(labels,mobs.map(::point))
        val hiddenBosses = matches.filterValues { !it.owner.equals(player.gameProfile.name,ignoreCase=true) }.keys
        val next = linkedSetOf<Int>()
        for (id in hiddenBosses) {
            next.add(id)
            next.add(matches.getValue(id).point.id)
            // Hide connected model parts too, but never a player riding a boss.
            fun parts(entity: Entity) {
                for (passenger in entity.passengers) if (passenger !is Player) {
                    next.add(passenger.id); parts(passenger)
                }
            }
            level.getEntity(id)?.let(::parts)
        }
        // Health holograms are separate armor stands. Associate them independently so
        // another player's overlapping nameplate is never removed by a broad radius.
        for (stand in stands) {
            val text = stand.customName?.string ?: continue
            if (SlayerBossOwnership.owner(text) != null || !healthText.containsMatchIn(text)) continue
            val candidates = matches.entries.mapNotNull { (id,label) ->
                val mob = level.getEntity(id) ?: return@mapNotNull null
                val p = point(stand)
                val distance = SlayerBossOwnership.horizontal(p,point(mob))
                if (distance <= .36 && stand.y >= mob.y && stand.y <= label.point.y+.3) id to distance else null
            }.sortedBy { it.second }
            if (candidates.isNotEmpty() && (candidates.size == 1 || abs(candidates[0].second-candidates[1].second) > .05) && candidates[0].first in hiddenBosses) next.add(stand.id)
        }
        hidden = next
    }

    @JvmStatic fun shouldHide(entity: Entity): Boolean = enabled && entity !is Player && entity.id in hidden
    @JvmStatic fun hideForRendering(entity: Entity): Boolean {
        if (!shouldHide(entity)) return false
        suppressed.add(entity.id); renderChecks++
        return true
    }
    private fun clear() { hidden=emptySet(); matches=emptyMap(); suppressed.clear(); renderChecks=0 }
    override fun onDisable() { clear(); super.onDisable() }
    fun state(): Map<String,Any?> = mapOf("enabled" to enabled,"hiddenEntityIds" to hidden.toList(),
        "bosses" to matches.map { (id,label) -> mapOf("entityId" to id,"owner" to label.owner,"ownerLabelId" to label.point.id,"hidden" to (id in hidden)) },
        "suppressedEntityIds" to suppressed.toList(),"renderChecks" to renderChecks)
}
