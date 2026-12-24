package gg.floyd.features.impl.render

import net.minecraft.world.phys.Vec3
import kotlin.test.*

class SvenSolverTest {
    @Test fun ownershipAndHealth() {
        assertTrue(SvenTracker.ownedBy("§cAlex’s SLAYER BOSS", "alex"))
        assertFalse(SvenTracker.ownedBy("Alex2's SLAYER BOSS", "Alex"))
        assertFalse(SvenTracker.ownedBy(null, "Alex"))
        assertEquals(19.8, SvenTracker.health("[Lv512] ☠ Packmaster Soul §a19.8M§f/60M❤"))
        assertEquals(39.6, SvenTracker.health("Packmaster Soul 39.6M/60M❤"))
        assertNull(SvenTracker.health("Warrior Wolf 8M/8M❤"))
    }

    @Test fun sameEntitiesAcrossTwoPossessions() {
        val t = SvenTracker()
        val pack = listOf(Vec3(8.0,0.0,0.0), Vec3(0.0,0.0,8.0), Vec3(-8.0,0.0,0.0), Vec3(0.0,0.0,-8.0))
        val top = Vec3(0.0,3.0,0.0)
        assertNull(t.step(Vec3.ZERO, pack, 60.0))
        assertNull(t.step(pack[1], pack, 60.0))
        assertNull(t.step(top, pack, 60.0))
        assertEquals(0, t.step(Vec3(0.25,2.90,0.0), pack, 60.0))
        assertEquals("Soul flight", t.cue)
        assertEquals(0, t.step(pack[0], pack, 60.0))
        assertEquals("Soul landing", t.cue)
        assertNull(t.step(pack[0], pack, 54.0))
        assertNull(t.step(top, pack, 39.6))
        assertEquals(3, t.step(pack[3], pack, 39.6))
        assertNull(t.step(pack[3], pack, 19.8))
    }

    @Test fun ambiguousLanding() {
        val t = SvenTracker()
        val pack = List(4) { Vec3.ZERO }
        assertNull(t.step(Vec3.ZERO, pack, 60.0))
        assertNull(t.step(Vec3(0.0,3.0,0.0), pack, 60.0))
        assertNull(t.step(Vec3.ZERO, pack, 60.0))
    }

    @Test fun rangerThenWarriorOnUnevenGround() {
        // Relative coordinates sampled during two consecutive landings.
        val tracker = SvenTracker()
        fun frame(hp: Double, vararg positions: Double): Int? {
            val points = positions.toList().chunked(3).map { Vec3(it[0], it[1], it[2]) }
            return tracker.step(points.first(), points.drop(1), hp)
        }
        assertNull(frame(60.0, -0.03, -0.06, -0.25, 5.5, 1.0, -0.5, -0.5, 0.0, 5.5, -6.5, -1.0, -0.5, -0.5, -1.0, -6.5))
        assertNull(frame(60.0, -0.02, 2.94, -0.23, 4.62, 0.5, -0.59, 2.39, 1.0, 5.41, -0.96, -0.5, -0.5, 1.66, 0.0, -2.44))
        assertEquals(1, frame(60.0, 2.97, 1.01, 5.96, 7.0, 0.0, -0.53, 3.14, 1.0, 5.89, -5.38, -1.0, -1.0, 1.1, -1.0, -6.46))
        assertEquals(1, frame(60.0, 0.19, 0.53, 3.02, 3.91, -0.06, -0.5, -0.01, 0.29, 2.95, -5.28, -1.0, -1.0, 0.55, -0.5, -1.97))
        assertNull(frame(40.3, 1.36, 0.0, 1.93, 5.5, 0.94, 2.68, -0.3, 0.0, 2.84, -1.85, -1.06, -1.45, -0.19, 0.0, 1.94))
        assertNull(frame(39.6, 1.7, 3.0, 2.12, 5.09, 1.0, 3.59, -0.39, 0.0, 2.81, -0.94, -0.5, -1.5, -0.25, 0.0, 1.62))
        assertEquals(0, frame(39.6, 10.5, 1.0, 2.5, 10.5, 1.0, 2.5, 3.5, 0.94, 10.5, -4.5, -1.0, 2.5, 3.5, -1.0, -4.5))
    }
}
