package gg.floyd.features.impl.render.itemsearch

/** Only the stat block contributes to general MF. Ability totals below it are conditional. */
internal data class GearFind(
    val held: Double = 0.0,
    val armor: Double = 0.0,
    val looting: Int = 0,
    val bonuses: List<Bonus> = emptyList(),
) {
    val regular get() = held + armor
    data class Piece(val id: String, val name: String, val lore: List<String>, val enchant: Int = 0)
    data class Bonus(val source: String, val target: Target, val amount: Double) {
        val description get() = "$source +${ItemSearchFormatting.exact(amount.toString())} MF on ${target.label}"
    }

    enum class Target(val label: String) {
        MYTH("Mythological mobs"), GHOST("Ghosts"), LAVA("Lava Sea Creatures"), SHARK("Sharks");

        fun matches(id: String, types: String): Boolean = when(this) {
            MYTH -> "mythological" in types
            GHOST -> id == "GHOST_MONSTER"
            LAVA -> id.endsWith("_SC") && "magmatic" in types
            SHARK -> id.endsWith("_SHARK_SC")
        }
    }

    fun matching(id: String, types: String) = bonuses.filter { it.target.matches(id,types) }

    companion object {
        private val stat = Regex("""^[^a-z0-9]*magic find\s*:""")
        private val lootingLine = Regex("""\blooting\s+([iv]+|[1-7])\b""")
        private val levels = listOf("","i","ii","iii","iv","v","vi","vii")
        private val amounts = listOf(0.0,2.5,5.0,7.5,10.0,15.0,20.0,25.0)
        private val total = Regex("""^\+([\d.]+)[^a-z0-9]*magic find[^a-z0-9]*$""")
        private val mythicTiers = Regex("""mythological bestiary tiers:\s*([\d,]+)""")
        private val amount = Regex("""\+([\d.]+)[^a-z0-9]*magic find\b""")
        private val lavaTier = Regex("""lord's blessing\s*\(([1-5])/5\)""")

        private fun regular(lines: List<String>) =
            lines.firstOrNull { stat.containsMatchIn(it) }?.let(DropRates::magic)

        fun read(hand: Piece, worn: List<Piece>): GearFind {
            val lines = hand.lore.map(DropRates::clean)
            val token = lootingLine.find(lines.joinToString(" "))?.groupValues?.get(1)
            val level = hand.enchant.takeIf { it in 1..7 } ?: token?.toIntOrNull()
                ?: levels.indexOf(token).coerceAtLeast(0)
            // Looting is already represented by the weapon's Magic Find stat.
            val held = regular(lines) ?: amounts[level]
            val bonuses = mutableListOf<Bonus>()
            var armor = 0.0
            var sorrow = 0
            var lava = 0.0
            fun add(name: String, target: Target, value: Double?) {
                if (value != null && value > 0 && value <= 500) bonuses += Bonus(name,target,value)
            }
            for (piece in worn + hand) {
                val lore = if (piece === hand) lines else piece.lore.map(DropRates::clean)
                if (piece !== hand) armor += regular(lore) ?: 0.0
                val name = DropRates.clean(piece.name)
                val text = lore.joinToString(" ")
                val computed = lore.conditionalTotal()
                val flat = amount.find(text)?.groupValues?.get(1)?.toDoubleOrNull()
                when {
                    piece.id.startsWith("SORROW_") || "tiered bonus: gravekeeper" in text -> sorrow++
                    "lord's blessing" in text && lavaTier.containsMatchIn(text) ->
                        lava = maxOf(lava,flat ?: 0.0)
                    "daedalus" in name || piece.id.endsWith("DAEDALUS_AXE") -> {
                        val blade = "blade" in name || piece.id == "STARRED_DAEDALUS_AXE"
                        val count = mythicTiers.find(text)?.groupValues?.get(1)?.replace(",","")?.toIntOrNull()
                        val calculated = count?.let { it * (if (blade) 2 else 1) / 10.0 }
                        add(if (blade) "Daedalus Blade" else "Daedalus Axe",Target.MYTH,computed ?: calculated)
                    }
                    piece.id.startsWith("CROWN_OF_AVARICE") || "crown of avarice" in name ->
                        add("Crown of Avarice",Target.MYTH,computed)
                    piece.id == "CROWN_OF_GREED" || "crown of greed" in name ->
                        add("Crown of Greed",Target.MYTH,flat ?: 5.0)
                    piece.id == "SWORD_OF_REVELATIONS" || "sword of revelations" in name ->
                        add("Sword of Revelations",Target.MYTH,flat ?: 5.0)
                    "magic find on sharks" in text -> add("Shark bonus",Target.SHARK,flat)
                }
            }
            add("Gravekeeper",Target.GHOST,if (sorrow in 2..4) sorrow * 2.5 else null)
            add("Lord's Blessing",Target.LAVA,lava)
            return GearFind(held,armor,level,bonuses)
        }

        private fun List<String>.conditionalTotal() = asReversed().firstNotNullOfOrNull {
            total.matchEntire(it)?.groupValues?.get(1)?.toDoubleOrNull()
        }
    }
}
