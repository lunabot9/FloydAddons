package gg.floyd.features.impl.render

import org.junit.jupiter.api.Test
import kotlin.test.*

class GemstoneSessionTest {
    @Test fun `HUD hides after five paused minutes and returns with preserved totals on each resume`() {
        val session = GemstoneSession()
        assertFalse(session.showHud(0))
        session.chat(pristine, emptyList(), 0, 90_000, true)
        assertTrue(session.showHud(0))
        session.expire(390_001, 90_000, true)
        assertTrue(session.showHud(390_000))
        assertFalse(session.showHud(390_001))
        assertEquals(90.0, session.elapsedSeconds(400_000))
        session.chat(pristine, emptyList(), 400_000, 90_000, true)
        assertTrue(session.showHud(400_000))
        assertEquals(3200L, session.roughCounts["Peridot"])
        session.expire(490_000, 90_000, true)
        assertTrue(session.showHud(790_000))
        assertFalse(session.showHud(790_001))
    }

    @Test fun `idle pause freezes at deadline and repeated resumes exclude every paused interval`() {
        val session = GemstoneSession()
        session.chat(pristine, emptyList(), 0, 5000, true)
        session.expire(12_000, 5000, true)
        assertTrue(session.paused)
        assertEquals(5.0, session.elapsedSeconds(100_000))
        assertEquals(1600L, session.roughCounts["Peridot"])
        session.expire(100_000, 5000, true)
        session.chat(pristine, emptyList(), 100_000, 5000, true)
        assertFalse(session.paused)
        assertEquals(3200L, session.roughCounts["Peridot"])
        assertEquals(7.0, session.elapsedSeconds(102_000))
        session.expire(110_000, 5000, true)
        assertEquals(10.0, session.elapsedSeconds(200_000))
        session.chat(pristine, emptyList(), 200_000, 5000, true)
        assertEquals(12.0, session.elapsedSeconds(202_000))
        assertEquals(4800L, session.roughCounts["Peridot"])
    }
    @Test fun `paused session ignores unrelated chat and switching pause off clears it`() {
        val session = GemstoneSession()
        session.chat(pristine, emptyList(), 0, 5000, true)
        session.chat("hello", emptyList(), 10_000, 5000, true)
        assertTrue(session.paused)
        session.chat(sack, listOf("+80 Rough Peridot Gemstone (Gemstone Sack)"), 10_001, 5000, true)
        assertEquals(1600L, session.roughCounts["Peridot"])
        session.expire(20_000, 5000, false)
        assertNull(session.startedMs)
        assertFalse(session.paused)
        session.chat(pristine, emptyList(), 30_000, 5000, true)
        assertEquals(1.0, session.elapsedSeconds(30_000))
        session.expire(35_000, 5000, true)
        session.reset()
        assertFalse(session.paused)
        assertTrue(session.roughCounts.isEmpty())
    }
    private val pristine = "§d§lPRISTINE! §r§fYou found §r§a☘ Flawed Peridot Gemstone §r§8x20§r§f!"
    private val sack = "[Sacks] +100 items. (Last 5s.)"
    @Test fun `Pristine and positive rough sack drops are counted once at eighty to one`() {
        val session = GemstoneSession()
        assertTrue(session.chat(pristine, emptyList(), 0, 60_000))
        val detail = "Added items:\n+80 Rough Peridot Gemstone (Gemstone Sack)\n+20 Flawed Peridot Gemstone (Gemstone Sack)\n-10 Rough Peridot Gemstone (Gemstone Sack)"
        assertTrue(session.chat(sack, listOf(detail, detail), 5_000, 60_000))
        assertEquals(1680L, session.roughCounts["Peridot"])
        assertFalse(session.chat(sack, listOf(detail), 5_100, 60_000))
        assertEquals(10080.0, session.coins(2) { _, _ -> 38400.0 })
        assertEquals(0.2625, session.gems(2))
    }
    @Test fun `unrelated messages withdrawals and sack transfers cannot start a session`() {
        val session = GemstoneSession()
        for (message in listOf("Hello PRISTINE! You found Flawed Peridot Gemstone x20!", "PRISTINE! You found Flawed Unknown Gemstone x20!", "PRISTINE! You found Flawed Peridot Gemstone x0!", sack)) {
            assertFalse(session.chat(message, listOf("+800 Rough Peridot Gemstone (Gemstone Sack)"), 0, 60_000))
        }
        assertNull(session.startedMs)
        session.chat(pristine, emptyList(), 0, 60_000)
        assertFalse(session.chat(sack, listOf("-800 Rough Peridot Gemstone (Gemstone Sack)"), 1, 60_000))
        assertEquals(1600L, session.roughCounts["Peridot"])
    }
    @Test fun `world absence preserves totals and elapsed time until idle boundary then next drop restarts`() {
        val session = GemstoneSession()
        session.chat(pristine, emptyList(), 0, 60_000)
        session.expire(30_000, 60_000)
        session.chat(pristine, emptyList(), 40_000, 60_000)
        assertEquals(3200L, session.roughCounts["Peridot"])
        assertEquals(0L, session.startedMs)
        assertEquals(40.0, session.elapsedSeconds(40_000))
        session.expire(99_999, 60_000)
        assertNotNull(session.startedMs)
        session.expire(100_000, 60_000)
        assertTrue(session.roughCounts.isEmpty())
        session.chat(pristine, emptyList(), 110_000, 60_000)
        assertEquals(110_000L, session.startedMs)
        assertEquals(1600L, session.roughCounts["Peridot"])
    }
    @Test fun `mixed gemstones and quality changes keep fractional drops and correct values`() {
        val session = GemstoneSession()
        session.chat(pristine, emptyList(), 0, 60_000)
        session.chat("PRISTINE! You found ❤ Flawed Ruby Gemstone x1!", emptyList(), 1, 60_000)
        for (q in 0..3) {
            assertEquals(9840.0, session.coins(q) { gem, quality -> GemstoneSession.npcRoughPrices.getValue(gem) * GemstoneSession.units(quality) })
        }
        assertEquals(1680.0, session.gems(0))
        assertEquals(21.0, session.gems(1))
    }
    @Test fun `stale sack messages are ignored and reset disarms pending sack`() {
        val session = GemstoneSession()
        session.chat(pristine, emptyList(), 0, 60_000)
        assertFalse(session.chat(sack, listOf("+80 Rough Peridot Gemstone (Gemstone Sack)"), 10_001, 60_000))
        session.reset()
        assertFalse(session.chat(sack, listOf("+80 Rough Peridot Gemstone (Gemstone Sack)"), 10_002, 60_000))
        assertEquals(0.0, session.elapsedSeconds(20_000))
    }
}
