package gg.floyd.features.impl.render

import net.minecraft.world.phys.Vec3
import kotlin.test.*

class SvenSpawnTest {
    private fun spawn(base: Int, owner: String, gap: Int): List<SvenSpawn.Entry> = buildList {
        fun addLine(id: Int, name: String?, x: Double, y: Double) {
            add(SvenSpawn.Entry(base + id, Vec3(x, y, 0.0), name))
        }
        addLine(0, null, 0.0, 0.0)
        addLine(1, "Packmaster Soul 60M/60M❤", 0.0, 1.25)
        addLine(3 + gap, "$owner's SLAYER BOSS", 0.0, 1.55)
        SvenTracker.roles.forEachIndexed { i, role ->
            val id = 4 + gap + 2 * i
            addLine(id, null, i + 3.0, 0.0)
            addLine(id + 1, role, i + 3.0, 1.25)
            addLine(16 + i, "$owner's SLAYER BOSS", i + 3.0, 1.55)
        }
    }

    @Test fun otherPackAndInterleavedIds() {
        val other = spawn(10, "Alex2", 0)
        val mine = spawn(100, "Alex", 2)
        assertNull(SvenSpawn.find(other, "Alex"))
        assertEquals(listOf(106,108,110,112), SvenSpawn.find((other + mine).reversed(), "Alex")?.chiefs)
        assertNull(SvenSpawn.find(other + mine.filterNot { it.id == 105 }, "Alex"))
        assertNull(SvenSpawn.find(other + mine.filterNot { it.id == 110 }, "Alex"))
    }

    @Test fun landingCanCorrectInitialDirection() {
        val tracker = SvenTracker()
        val pack = listOf(Vec3(8.0,0.0,0.0), Vec3(0.0,0.0,8.0), Vec3(-8.0,0.0,0.0), Vec3(0.0,0.0,-8.0))
        tracker.step(Vec3.ZERO, pack, 60.0)
        tracker.step(Vec3(0.0,3.0,0.0), pack, 60.0)
        assertNull(tracker.step(Vec3(0.2,2.9,0.2), pack, 60.0))
        assertEquals(0, tracker.step(Vec3(0.4,2.85,0.0), pack, 60.0))
        assertEquals(1, tracker.step(pack[1], pack, 60.0))
    }
}
