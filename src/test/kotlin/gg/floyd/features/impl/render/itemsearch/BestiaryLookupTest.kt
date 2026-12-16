package gg.floyd.features.impl.render.itemsearch

import com.mojang.datafixers.util.Either
import kotlin.test.*

class BestiaryLookupTest {
    class Mob(val name: String, val mobs: List<String>, val bracketType: String? = null) {
        val bracket = 1
        val cap = 45
    }
    class Category(val mobs: List<Mob>)
    class Region(val subcategories: Map<String,Category>)
    class Repo {
        val brackets = mapOf(1 to listOf(10,20,30,40,50))
        val bracketSets = mapOf("CRITTERS" to mapOf(1 to listOf(1,5,10)))
        val categories = mapOf(
            "hub" to Either.left<Category,Region>(Category(listOf(Mob("§aMinos Champion",listOf("minos_1","minos_2"))))),
            "park" to Either.right<Category,Region>(Region(mapOf("forest" to Category(listOf(Mob("Moth",listOf("moth"),"CRITTER"))))))
        )
    }

    @Test fun groupedAndCapped() {
        val ranks = BestiaryLookup.resolve(Repo(),mapOf("minos_1" to 4L,"minos_2" to 16L,"moth" to 5L))
        assertEquals(2,ranks["minos champion"])
        assertEquals(2,ranks["moth"])
        assertEquals(5,BestiaryLookup.resolve(Repo(),mapOf("minos_2" to 45L))["minos champion"])
        assertFails { BestiaryLookup.resolve(Repo(),mapOf("unmapped" to 10L)) }
    }
}
