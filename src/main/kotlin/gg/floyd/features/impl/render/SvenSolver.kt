package gg.floyd.features.impl.render

import gg.floyd.clickgui.settings.impl.BooleanSetting
import gg.floyd.events.RenderEvent
import gg.floyd.events.TickEvent
import gg.floyd.events.core.on
import gg.floyd.features.Category
import gg.floyd.features.Module
import gg.floyd.utils.Color
import gg.floyd.utils.render.drawText
import gg.floyd.utils.render.drawTracer
import gg.floyd.utils.renderPos
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.animal.wolf.Wolf
import net.minecraft.world.phys.Vec3

object SvenSolver : Module(
    name = "Sven Solver",
    category = Category.RENDER,
    description = "Highlights the likely possessed wolf from your own Tier V boss using Mob ESP colors. Tracks the first flight and confirms both landings."
) {
    private val tracer by BooleanSetting("Tracer", true, desc = "Draws a line from your crosshair to the highlighted wolf.")
    private var level: ClientLevel? = null
    private var healthTag: Entity? = null
    private var ownerTag: Entity? = null
    private var boss: Wolf? = null
    private var pack = emptyList<Wolf>()
    private var tracker: SvenTracker? = null
    private var target: Wolf? = null

    init {
        on<gg.floyd.events.WorldEvent.Unload> { reset(); level = null }
        on<TickEvent.End> { scan() }
        on<RenderEvent.Extract> {
            val wolf = target ?: return@on
            if (!marks(wolf)) return@on
            val distance = mc.player?.distanceTo(wolf) ?: return@on
            val scale = maxOf(1.35f, distance / 9f)
            // Text hangs down from the anchor. Leave a small gap below the glyphs.
            val height = wolf.bbHeight + 0.22 + mc.font.lineHeight * 0.025 * scale
            val color = FloydMobEsp.outlineColor(wolf)
            val pos = wolf.renderPos
            if (tracer) {
                drawTracer(pos.add(0.0, wolf.bbHeight * 0.5, 0.0), Color(color),
                    depth = false, thickness = 2f, mirrorBehindCamera = true)
            }
            drawText("POSSESSED", pos.add(0.0, height, 0.0), scale, false, color)
        }
    }

    fun active() = enabled && target?.isAlive == true && level === mc.level
    fun marks(entity: Entity) = entity === target && active()
    fun state() = mapOf("enabled" to enabled, "packSize" to pack.size, "owner" to ownerTag?.customName?.string,
        "tracer" to tracer, "target" to target?.id, "cue" to tracker?.cue, "color" to target?.let { FloydMobEsp.outlineColor(it) })

    override fun onDisable() {
        reset()
        level = null
        super.onDisable()
    }

    private fun reset() {
        target = null
        tracker = null
        pack = emptyList()
        boss = null
        healthTag = null
        ownerTag = null
    }

    private fun scan() {
        val world = mc.level ?: return reset()
        val player = mc.player ?: return reset()
        if (level !== world) {
            reset()
            level = world
        }

        if (boss == null) {
            val entries = mutableListOf<SvenSpawn.Entry>()
            for (entity in world.entitiesForRendering()) {
                if (entity !is Wolf && entity !is ArmorStand) continue
                if (entity.distanceToSqr(player) > 48 * 48 || !entity.isAlive) continue
                if (entity is Wolf) entries.add(SvenSpawn.Entry(entity.id, entity.position(), null))
                else entity.customName?.string?.let { entries.add(SvenSpawn.Entry(entity.id, entity.position(), it)) }
            }
            val match = SvenSpawn.find(entries, player.gameProfile.name) ?: return
            val chiefs = match.chiefs.map { world.getEntity(it) as? Wolf ?: return }
            val soul = world.getEntity(match.soul) as? Wolf ?: return
            ownerTag = world.getEntity(match.owner) ?: return
            healthTag = world.getEntity(match.health) ?: return reset()
            boss = soul
            pack = chiefs
            tracker = SvenTracker()
        }
        val soul = boss ?: return
        val tag = ownerTag ?: return reset()
        if (!soul.isAlive || soul.distanceToSqr(player) > 48 * 48 || tag.isRemoved ||
            !SvenTracker.ownedBy(tag.customName?.string, player.gameProfile.name)) return reset()
        val name = healthTag?.takeUnless { it.isRemoved }?.customName?.string ?: return reset()
        val hp = SvenTracker.health(name) ?: return reset()
        if (hp <= 20.0) return reset()
        if (pack.any { !it.isAlive || it.distanceToSqr(soul) > 48 * 48 }) return reset()
        val index = tracker!!.step(soul.position(), pack.map { it.position() }, hp)
        target = index?.let { pack[it] }
    }
}

// Hypixel can allocate unrelated entities between any two parts of the spawn.
// Bind once by name and position, then retain the same wolves through both phases.
internal object SvenSpawn {
    data class Entry(val id: Int, val pos: Vec3, val label: String?)
    data class Match(val soul: Int, val health: Int, val owner: Int, val chiefs: List<Int>)

    fun find(entries: List<Entry>, player: String): Match? {
        val souls = entries.filter { it.label?.contains("Packmaster Soul", true) == true }
        if (souls.isEmpty()) return null
        val ordered = entries.sortedBy { it.id }
        fun model(line: Entry): Entry? {
            // The health hologram is normally the next entity above the model.
            val below = ordered.filter { it.label == null && it.id < line.id && line.id - it.id <= 16 &&
                line.pos.y - it.pos.y in 0.4..2.4 && line.pos.subtract(it.pos).horizontalDistance() < 0.85 }
            return below.lastOrNull()?.takeIf { it.id == line.id - 1 || below.size == 1 }
        }
        return souls.mapNotNull { health ->
            val soul = model(health) ?: return@mapNotNull null
            val next = souls.filter { it.id > health.id }.minOfOrNull { it.id } ?: Int.MAX_VALUE
            val group = ordered.filter { it.id > health.id && it.id < next && it.id - health.id <= 64 }
            val labels = SvenTracker.roles.map { role ->
                group.firstOrNull { it.label?.contains(role, true) == true } ?: return@mapNotNull null
            }
            // Only the boss owner line precedes the chiefs. Additional owner
            // lines for individual wolves may follow and must never claim a boss.
            val first = labels.minOf { it.id }
            val owner = group.firstOrNull { it.id < first && SlayerBossOwnership.owner(it.label.orEmpty()) != null }
                ?: return@mapNotNull null
            if (!SvenTracker.ownedBy(owner.label, player) || owner.pos.distanceToSqr(health.pos) > 1.0) return@mapNotNull null
            val chiefs = labels.map { label ->
                val wolf = model(label) ?: return@mapNotNull null
                if (wolf.id <= owner.id || wolf.pos.distanceToSqr(soul.pos) > 40 * 40) return@mapNotNull null
                wolf.id
            }
            if (chiefs.distinct().size != 4) return@mapNotNull null
            Match(soul.id, health.id, owner.id, chiefs)
        }.singleOrNull()
    }
}

internal class SvenTracker {
    companion object {
        val roles = listOf("Warrior Wolf", "Ranger Wolf", "Howling Wolf", "Explosive Wolf")
        private val formatting = Regex("§.")
        private val currentHp = Regex("""([\d.]+)([MmKk]?)\s*(?:/\s*[\d.]+[MmKk]?)?\s*❤""")

        fun ownedBy(tag: String?, player: String) =
            SlayerBossOwnership.owner(tag.orEmpty()).equals(player, ignoreCase = true)

        fun health(name: String): Double? {
            val text = name.replace(formatting, "").replace(",", "")
            if (!text.contains("Packmaster Soul", true)) return null
            val match = currentHp.find(text) ?: return null
            val value = match.groupValues[1].toDoubleOrNull() ?: return null
            return when (match.groupValues[2].lowercase()) {
                "m" -> value
                "k" -> value / 1000
                else -> value / 1_000_000
            }
        }
    }

    private var baseY: Double? = null
    private var peak: Vec3? = null
    private var chosen: Int? = null
    private var hpAtLanding = 0.0
    private var previous: List<Vec3>? = null
    private var landingTicks = 0
    var cue: String? = null
        private set

    fun step(soul: Vec3, wolves: List<Vec3>, hp: Double): Int? {
        val last = previous
        previous = wolves
        val ground = baseY ?: soul.y
        if (hp <= 20 || (chosen != null && hp < hpAtLanding)) {
            chosen = null
            cue = null
            peak = null
            landingTicks = 0
        }
        if (hp <= 20) return null

        // A new lift cancels the previous selection, even with the same five entities.
        if (peak == null && soul.y - ground >= 1.7) {
            peak = soul
            chosen = null
            cue = null
            landingTicks = 0
        }
        if (peak == null) {
            baseY = if (soul.y <= ground) soul.y else minOf(soul.y, ground + 0.08)
            return chosen
        }
        if (soul.y > peak!!.y) peak = soul
        val top = peak!!
        val spread = last != null && wolves.indices.count {
            wolves[it].distanceToSqr(last[it]) > 1.0
        } >= 2
        if (spread || top.y - soul.y > 0.65) landingTicks = maxOf(landingTicks, 1)
        // The first flight has a visible direction before the Soul reaches
        // the wolf. Only predict when one ray clearly fits the descent.
        val motion = soul.subtract(top)
        val flight = if (hp > 40 && motion.horizontalDistance() >= 0.14 && motion.y < -0.025) {
            val direction = motion.normalize()
            val alignment = wolves.map { it.subtract(top).normalize().dot(direction) }
            val best = alignment.indices.maxBy { alignment[it] }
            best.takeIf { alignment[it] >= 0.97 && alignment.sortedDescending()[1] < alignment[it] - 0.08 }
        } else null
        if (flight != null) {
            cue = "Soul flight"
            landingTicks = maxOf(landingTicks, 1)
        } else if (cue == "Soul flight") cue = null
        if (landingTicks == 0) return null
        if (++landingTicks > 65) {
            baseY = soul.y
            peak = null
            cue = null
            return null
        }

        // In both phases the Soul lands on the possessed wolf, including when
        // invisible. Require a unique 3D overlap, never a guess from pursuit speed.
        val nearest = wolves.indices.singleOrNull { wolves[it].distanceToSqr(soul) <= 0.65 * 0.65 }
            ?: return flight
        if (wolves.indices.any { it != nearest && wolves[it].distanceToSqr(soul) < 1.5 * 1.5 }) return null
        chosen = nearest
        hpAtLanding = hp
        baseY = soul.y
        peak = null
        cue = "Soul landing"
        return chosen
    }
}
