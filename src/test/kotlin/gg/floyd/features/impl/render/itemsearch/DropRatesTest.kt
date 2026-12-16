package gg.floyd.features.impl.render.itemsearch

import kotlin.test.*

class DropRatesTest {
    private fun estimate(raw: String, mf: Double) = DropRates.estimate(ItemSearchFormatting.dropChance(raw), mf)

    @Test fun odds() {
        assertEquals("1/20", estimate("2.5%",100.0)?.caption)
        assertEquals("1/493,827", estimate("0.0001% during event",102.5)?.caption)
        assertEquals("1/17", estimate("1%",600.0)?.caption)
        assertEquals("2× guaranteed, 50% (1/2) for +1×",estimate("100%",150.0)?.description)
        assertEquals("1× guaranteed",estimate("50%",100.0)?.description)
        assertNull(estimate("Unknown",200.0))
    }

    @Test fun roundedReciprocals() {
        assertEquals("1/2", estimate("50%",25.0)?.caption)
        assertEquals("1/800", estimate("0.1%",25.0)?.caption)
        assertEquals("1/200,000", estimate("0.0004%",25.0)?.caption)
    }

    @Test fun exampleDrops() {
        assertEquals("1/27",estimate("3.75%",0.0)?.caption)
        assertEquals("1/9",estimate("11.25%",0.0)?.caption)
        assertEquals("1/6,667",estimate("0.015%",0.0)?.caption)
        assertEquals("≈1/1",estimate("75%",0.0)?.caption)
        assertEquals("0%",estimate("0%",0.0)?.caption)
        assertEquals("3.75% (3/80)",estimate("3.75%",0.0)?.description)
        assertEquals("minos champion",DropRates.family("exalted minos champion"))
    }

    @Test fun observations() {
        assertEquals("lapis zombie" to 12, DropRates.tier("§bLapis Zombie XII"))
        assertEquals("zombie" to 25, DropRates.tier("Zombie XXV"))
        assertNull(DropRates.tier("Zombie XXVI"))
        assertEquals(103.5,DropRates.magic("✯ Magic Find: §a+103.5"))
        assertEquals(20.0,DropRates.magic("+20 ✯ Magic Find"))
        assertNull(DropRates.magic("Grants +10 Magic Find on Ghosts"))
        assertEquals("Armor", DropRates.category("§a§lUNCOMMON HELMET"))
        assertEquals("Weapon", DropRates.category("LEGENDARY SHORTBOW"))
        assertNull(DropRates.category("COMMON MATERIAL"))
    }
}
