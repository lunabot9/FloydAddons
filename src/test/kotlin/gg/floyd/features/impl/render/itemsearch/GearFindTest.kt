package gg.floyd.features.impl.render.itemsearch

import kotlin.test.*

class GearFindTest {
    private val blade = GearFind.Piece("STARRED_DAEDALUS_AXE","⚔ Withered Daedalus Blade",listOf(
        "§7Magic Find: §b+25", "Life Steal IV, Lethality V, Looting VII",
        "Grants +1.5% Damage and +0.2✯","Magic Find on  Mythological mobs",
        "per Bestiary tier you have across","all of them.", " Mythological Bestiary Tiers: 230",
        "+345% Damage","  +46✯ Magic Find"
    ))
    private val empty = GearFind.Piece("","",emptyList())
    private fun GearFind.forMob(id: String): Double {
        val mob = ItemSearchCatalog.byId.getValue(id)
        return matching(id,mob.searchLore.lineSequence().first { it.startsWith("mob type") }).sumOf { it.amount }
    }

    @Test fun screenshotBlade() {
        val gear = GearFind.read(blade,emptyList())
        assertEquals(25.0,gear.regular)
        assertEquals(7,gear.looting)
        assertEquals(46.0,gear.forMob("MINOS_CHAMPION_MONSTER"))
        assertEquals(46.0,gear.forMob("GAIA_CONSTRUCT_MONSTER"))
        assertEquals(0.0,gear.forMob("GHOST_MONSTER"))
        assertEquals(0.0,gear.forMob("LAPIS_ZOMBIE_MONSTER"))
        val noTotal = GearFind.read(blade.copy(lore=blade.lore.dropLast(1)),emptyList())
        assertEquals(gear,noTotal)
        val noStat = GearFind.read(blade.copy(lore=blade.lore.drop(1)),emptyList())
        assertEquals(gear,noStat)
        val noLooting = GearFind.read(blade.copy(lore=blade.lore.drop(2)),emptyList())
        assertEquals(0.0,noLooting.held)
        assertEquals(46.0,noLooting.forMob("MINOS_CHAMPION_MONSTER"))
    }

    @Test fun sorrowSetIsCountedOnce() {
        val piece = GearFind.Piece("SORROW_HELMET","Sorrow Helmet",listOf("Tiered Bonus: Gravekeeper (4/4)","gain +10✯ Magic Find on them."))
        for ((count,amount) in listOf(0.0,0.0,5.0,7.5,10.0).withIndex()) {
            val gear = GearFind.read(blade,List(count) { piece })
            assertEquals(amount,gear.forMob("GHOST_MONSTER"))
            assertEquals(46.0,gear.forMob("MINOS_INQUISITOR_MONSTER"))
            assertEquals(25.0,gear.regular)
        }
    }

    @Test fun stackedAndSwapped() {
        val crown = GearFind.Piece("CROWN_OF_GREED","Crown of Greed",listOf("and +5✯ Magic Find on Mythological mobs"))
        assertEquals(51.0,GearFind.read(blade,listOf(crown)).forMob("MINOTAUR_MONSTER"))
        assertEquals(5.0,GearFind.read(empty,listOf(crown)).forMob("MINOTAUR_MONSTER"))
        assertEquals(25.0,GearFind.read(empty.copy(enchant=7),emptyList()).held)
    }
}
