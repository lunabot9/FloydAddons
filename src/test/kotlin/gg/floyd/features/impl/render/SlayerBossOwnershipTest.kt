package gg.floyd.features.impl.render

import kotlin.test.*
import org.junit.jupiter.api.Test

class SlayerBossOwnershipTest {
    private fun mob(id:Int,x:Double=0.0,z:Double=0.0)=SlayerBossOwnership.Point(id,x,0.0,z)
    private fun label(id:Int,owner:String,x:Double=0.0,z:Double=0.0)=SlayerBossOwnership.Label(SlayerBossOwnership.Point(id,x,2.5,z),owner)
    @Test fun `owner marker strips colors and matches the complete username`() {
        assertEquals("Koluszki",SlayerBossOwnership.owner("§bKoluszki's §4§lSLAYER BOSS"))
        assertEquals("My_Name",SlayerBossOwnership.owner("My_Name’s SLAYER BOSS"))
        for (text in listOf("SLAYER BOSS", "Koluszki's pet", "Someone says My_Name's SLAYER BOSS", "Slay the boss!")) assertNull(SlayerBossOwnership.owner(text))
    }
    @Test fun `own and other bosses resolve separately while nearby ordinary mobs stay unmatched`() {
        val result=SlayerBossOwnership.match(listOf(label(11,"Me",-2.0),label(12,"Someone",2.0)),listOf(mob(1,-2.0),mob(2,2.0),mob(3,5.0)))
        assertEquals(mapOf(1 to "Me",2 to "Someone"),result.mapValues { it.value.owner })
    }
    @Test fun `overlapping own and other labels are ambiguous and cannot hide either boss`() {
        assertTrue(SlayerBossOwnership.match(listOf(label(11,"Me"),label(12,"Other")),listOf(mob(1),mob(2))).isEmpty())
    }
    @Test fun `unrelated and vertically distant labels do not identify a boss`() {
        assertTrue(SlayerBossOwnership.match(listOf(label(11,"Other",2.0)),listOf(mob(1))).isEmpty())
        val above=SlayerBossOwnership.Label(SlayerBossOwnership.Point(11,0.0,7.0,0.0),"Other")
        assertTrue(SlayerBossOwnership.match(listOf(above),listOf(mob(1))).isEmpty())
    }
    @Test fun `owner changes and despawns are reflected in fresh matches`() {
        assertEquals("Other",SlayerBossOwnership.match(listOf(label(11,"Other")),listOf(mob(1)))[1]?.owner)
        assertEquals("Me",SlayerBossOwnership.match(listOf(label(11,"Me")),listOf(mob(1)))[1]?.owner)
        assertTrue(SlayerBossOwnership.match(emptyList(),listOf(mob(1))).isEmpty())
        assertTrue(SlayerBossOwnership.match(listOf(label(11,"Other")),emptyList()).isEmpty())
    }
}
