package gg.floyd.features.impl.render.itemsearch

import gg.floyd.FloydAddonsMod
import gg.floyd.FloydAddonsMod.mc
import java.util.UUID
import gg.floyd.features.impl.render.FloydItemSearch
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.core.component.DataComponents
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.item.ItemStack
import java.math.BigDecimal
import java.math.RoundingMode
import gg.floyd.utils.modMessage
import gg.floyd.utils.handlers.schedule

internal object DropRates {
    private val format = Regex("[§\uFFFD].")
    private val stat = Regex("""^[^a-z0-9]*(?:your |total )?magic find\s*:?\s*\+?([0-9]+(?:\.[0-9]+)?)(?:\s.*)?$""")
    private val reversedStat = Regex("""^[^0-9a-z]*([0-9]+(?:\.\d+)?)\s*[^a-z0-9]*magic find$""")
    private val level = Regex("""^\[lv[\d,-]+]\s*""")
    private val ranked = Regex("""^(.+?)\s+(?:tier )?([ivx]+|\d{1,2})$""")
    private val ranks = "0 i ii iii iv v vi vii viii ix x xi xii xiii xiv xv xvi xvii xviii xix xx xxi xxii xxiii xxiv xxv".split(" ")
    private val armor = Regex("""\b(helmet|chestplate|leggings|boots|armor)\b""")
    private val weapon = Regex("""\b(sword|longsword|bow|shortbow|dagger|wand|weapon|gauntlet|battleaxe|cutlass)\b""")

    fun clean(line: String) = line.replace(format,"").trim().lowercase()
    fun magic(line: String): Double? {
        val text = clean(line)
        val match = stat.matchEntire(text) ?: reversedStat.matchEntire(text) ?: return null
        return match.groupValues[1].toDoubleOrNull()?.takeIf { it in 0.0..500.0 }
    }
    fun mob(line: String) = clean(line).replace(level,"")
    fun tier(line: String): Pair<String,Int>? {
        val match = ranked.matchEntire(mob(line)) ?: return null
        val rank = match.groupValues[2]
        val number = rank.toIntOrNull() ?: ranks.indexOf(rank)
        return number.takeIf { it in 0..25 }?.let { match.groupValues[1] to it }
    }
    fun category(lastLine: String) = when {
        armor.containsMatchIn(clean(lastLine)) -> "Armor"
        weapon.containsMatchIn(clean(lastLine)) -> "Weapon"
        else -> null
    }

    private val mythicPrefix = Regex("^(blessed|stalwart|venerable|exalted|empyrean) ")
    fun family(mob: String) = mob.replaceFirst(mythicPrefix, "")

    // Round the reciprocal once, keeping the original probability for the tooltip.
    fun odds(chance: ItemSearchFormatting.DropChance): String {
        if (chance.fraction == null) return chance.percentage
        val percent = chance.percentage.dropLast(1).toBigDecimal()
        if (percent.signum() == 0) return "0%"
        val denominator = 100.toBigDecimal().divide(percent, 0, RoundingMode.HALF_UP)
        val prefix = if (denominator == BigDecimal.ONE && percent < 100.toBigDecimal()) "≈" else ""
        return prefix + "1/" + ItemSearchFormatting.exact(denominator.toPlainString())
    }

    data class Estimate(val caption: String, val description: String)
    fun estimate(base: ItemSearchFormatting.DropChance, mf: Double): Estimate? {
        if (base.fraction == null || !mf.isFinite()) return null
        val percent = base.percentage.dropLast(1).toBigDecimal()
        val scaled = percent * (BigDecimal.ONE + mf.coerceIn(0.0,500.0).toBigDecimal().movePointLeft(2))
        val guaranteed = scaled.movePointLeft(2).toInt()
        val extra = scaled.remainder(100.toBigDecimal()).stripTrailingZeros()
        val chance = ItemSearchFormatting.dropChance(extra.toPlainString()+"%")
        if (guaranteed == 0) return Estimate(odds(chance), chance.tooltip)
        val bonus = if (extra.signum() == 0) "" else ", ${chance.tooltip} for +1×"
        return Estimate("${guaranteed}×"+if (bonus.isEmpty()) "" else "+", "${guaranteed}× guaranteed$bonus")
    }
}

/** Tab and Stats already include equipped stats. Persist the baseline and recalculate equipment live. */
internal object PlayerDropStats {
    private val levelUp = Regex("""^bestiary (?:level up|family unlocked)!?\s+(.+?)(?:\s+[ivx]+\s+➜)?\s+([ivx]+)$""")
    fun observeChat(line: String) {
        syncConnection()
        val text = DropRates.clean(line)
        MagicFindProfile.announced(text)?.let {
            if (hypixel() || mc.singleplayerServer != null) bind(it)
            return
        }
        if (text.startsWith("you switched to profile:") || text.startsWith("you are playing on profile:")) {
            val name = text.substringAfter(':').trim().substringBefore(' ')
            if (profile != name && (profile != null || text.startsWith("you switched to profile:"))) clear()
            connection = mc.connection
            profile = name
        }
        val match = levelUp.matchEntire(text) ?: return
        DropRates.tier(match.groupValues[1]+" "+match.groupValues[2])?.let { (mob, rank) -> rememberTier(mob, rank); save() }
    }

    private var connection: Any? = null
    private var profile: String? = null
    private val tiers = mutableMapOf<String,Int>()
    private val categoryStats = mutableMapOf<String,Double>()
    private var profileId: UUID? = null
    private var store: MagicFindStore? = null
    private var dirty = false
    private var base: Double? = null
    private var sourceLabel = "Saved MF + gear"
    private var lastTabSample: Pair<Double,Double>? = null
    private var tabTotal: Double? = null
    private var gear = GearFind()
    private val slots = listOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)
    private fun lore(stack: ItemStack) = stack.get(DataComponents.LORE)?.lines().orEmpty().map { it.string }

    private fun piece(stack: ItemStack): GearFind.Piece {
        val tag = stack.get(DataComponents.CUSTOM_DATA)?.copyTag()
        val looting = tag?.getCompound("enchantments")?.orElse(null)?.getInt("looting")?.orElse(0) ?: 0
        return GearFind.Piece(tag?.getString("id")?.orElse("").orEmpty(),stack.hoverName.string,lore(stack),looting)
    }

    private fun current() = when {
            tabTotal != null -> "Tab total" to tabTotal!!
            base != null -> sourceLabel to (base!! + gear.regular).coerceAtMost(500.0)
            FloydItemSearch.baseFind > 0 -> "Base + gear" to (FloydItemSearch.baseFind + gear.regular)
            else -> "Gear only" to gear.regular
        }

    private fun hypixel(): Boolean {
        val host = mc.currentServer?.ip?.substringBefore(':')?.lowercase()
        return host == "hypixel.net" || host?.endsWith(".hypixel.net") == true
    }

    private fun syncConnection() {
        if (connection !== mc.connection) {
            clear()
            connection = mc.connection
        }
    }

    private fun bind(id: UUID) {
        if (profileId == id) return
        if (profileId != null) clear()
        connection = mc.connection
        profileId = id
        val folder = if (mc.singleplayerServer != null) "offline" else "hypixel"
        val directory = FloydAddonsMod.configFile.toPath().resolve("cache/magic-find/$folder")
        val storage = MagicFindStore(directory,mc.user.profileId,id)
        store = storage
        val saved = storage.read()
        if (saved != null) {
            if (base == null) base = saved.base
            saved.families.forEach { (name,rank) -> tiers.putIfAbsent(name,rank) }
            saved.categories.forEach { (kind,value) -> categoryStats.putIfAbsent(kind,value) }
            if (lookup == "Idle") lookup = "Saved profile"
            cache.clear()
        }
        save()
    }

    private fun rememberTier(name: String, rank: Int) {
        if (tiers.put(name,rank) != rank) dirty = true
    }

    private fun rememberTotal(total: Double, label: String) {
        val baseline = SavedMagicFind.baseline(total,gear.regular) ?: return
        if (base != baseline) dirty = true
        base = baseline
        sourceLabel = label
    }

    private fun save() {
        val storage = store ?: return
        if (!dirty) return
        dirty = false
        runCatching { storage.write(SavedMagicFind(base,tiers,categoryStats)) }
            .onFailure { FloydAddonsMod.logger.warn("Could not save Magic Find cache",it) }
    }

    private var generation = 0
    private var scans = 0
    private var pendingStats = false
    private var lookup = "Idle"

    fun status() = mapOf("profileBound" to (store != null), "scans" to scans, "source" to current().first, "mf" to current().second,
        "held" to gear.held, "armor" to gear.armor, "looting" to gear.looting,
        "conditional" to gear.bonuses.map { it.description }, "families" to tiers.size, "lookup" to lookup, "waitingForStats" to pendingStats)

    private fun heldLabel(): String {
        val enchant = if (gear.looting > 0) " (Looting ${gear.looting})" else ""
        return "Held +${ItemSearchFormatting.exact(gear.held.toString())}$enchant"
    }

    private fun report() {
        val (label,value) = current()
        val armor = categoryStats["Armor"] ?: FloydItemSearch.armorBonus
        val weapon = categoryStats["Weapon"] ?: FloydItemSearch.weaponBonus
        fun fmt(n: Double) = ItemSearchFormatting.exact(n.toString())
        modMessage("§b${fmt(value.coerceAtMost(500.0))} general MF §7($label)")
        modMessage("§7Gear in total: ${heldLabel()} · Armor +${fmt(gear.armor)}")
        gear.bonuses.forEach { modMessage("§b${it.description}") }
        if (armor > 0 || weapon > 0) modMessage("§7Drop bonuses: Armor +${fmt(armor)} · Weapons +${fmt(weapon)}")
        modMessage("§7Bestiary: ${tiers.size} families · $lookup. Mob bonuses appear in Item Search.")
    }

    fun scan() {
        if (mc.player == null) return modMessage("Join SkyBlock to scan Magic Find.")
        tick(force = true)
        val online = hypixel()
        if (lookup == "Loading" || pendingStats) return report()
        val token = ++generation
        scans++
        if (!online) {
            lookup = "Local data only"
            report()
            return
        }
        lookup = "Loading"
        pendingStats = true
        val session = mc.connection ?: return clear()
        modMessage("§bScanning Magic Find and Bestiary… §7Open Miscellaneous Stats if needed.")
        session.sendCommand("stats")
        BestiaryLookup.load(mc.user.profileId).whenComplete { result, error ->
            mc.execute {
                if (token == generation && mc.connection === session) {
                    if (error == null) {
                        result.forEach { (name, rank) -> rememberTier(name,maxOf(tiers[name] ?: 0,rank)) }
                        save()
                        lookup = "SkyBlockPv"
                    } else {
                        lookup = "Profile unavailable, open /bestiary"
                    }
                    if (!pendingStats) report()
                }
            }
        }
        schedule(200) {
            if (token == generation && mc.connection === session && pendingStats) {
                pendingStats = false
                if (tabTotal == null) modMessage("§eNo Stats total found. Show Magic Find in Tab or open Miscellaneous Stats.")
                report()
            }
        }
    }

    fun clear() {
        save()
        store = null
        profileId = null
        dirty = false
        sourceLabel = "Saved MF + gear"
        generation++
        pendingStats = false
        lookup = "Idle"
        connection = null
        profile = null
        tiers.clear()
        categoryStats.clear()
        cache.clear()
        base = null
        tabTotal = null
        lastTabSample = null
        gear = GearFind()
    }

    fun tick(force: Boolean = false) {
        syncConnection()
        val player = mc.player ?: return
        if (!force && player.tickCount % 5 != 0) return
        val lines = mc.connection?.listedOnlinePlayers.orEmpty().mapNotNull { it.tabListDisplayName?.string }
        val current = lines.map(DropRates::clean).firstOrNull { it.startsWith("profile:") }
            ?.substringAfter(':')?.trim()?.substringBefore(' ')?.takeIf { it.isNotBlank() }
        if (current != null && current != profile) {
            if (profile != null) clear()
            connection = mc.connection
            profile = current
        }
        if (profileId == null && hypixel()) MagicFindProfile.active()?.let(::bind)
        tabTotal = lines.firstNotNullOfOrNull(DropRates::magic)
        val equipped = GearFind.read(piece(player.mainHandItem), slots.map { piece(player.getItemBySlot(it)) })
        if (equipped != gear) {
            gear = equipped
            cache.clear()
        }
        // Gear and tab packets can land on different ticks during a swap.
        val sample = tabTotal?.let { it to gear.regular }
        if (sample != null && sample == lastTabSample) rememberTotal(sample.first,"Last Tab + gear")
        lastTabSample = sample
        if (pendingStats && tabTotal != null) {
            pendingStats = false
            if (lookup != "Loading") report()
        }
        val screen = mc.screen as? AbstractContainerScreen<*> ?: return save()
        var freshStats = false
        val title = DropRates.clean(screen.title.string)
        val stats = "stats" in title || "skyblock menu" in title || "your profile" in title
        for (slot in screen.menu.slots) {
            if (slot.container === player.inventory || !slot.hasItem()) continue
            val stack = slot.item
            val name = stack.hoverName.string
            val info = lore(stack)
            if (stats) {
                for (line in info + name) {
                    val cleaned = DropRates.clean(line).trimStart { !it.isLetter() }
                    for (kind in listOf("Armor", "Weapon")) {
                        val prefix = kind.lowercase() + " "
                        if (cleaned.startsWith(prefix)) {
                            DropRates.magic(cleaned.removePrefix(prefix).removePrefix("drop "))?.let { if (categoryStats.put(kind,it) != it) dirty = true }
                        }
                    }
                }
                (DropRates.magic(name) ?: info.firstNotNullOfOrNull(DropRates::magic))?.let {
                    rememberTotal(it,"Stats + gear changes")
                    freshStats = true
                }
            }
            if ("bestiary" in title || info.any { "bestiary" in it.lowercase() || "kills:" in it.lowercase() }) {
                DropRates.tier(name)?.let { (mob, rank) -> rememberTier(mob,rank) }
            }
        }
        save()
        if (pendingStats && freshStats) {
            pendingStats = false
            if (lookup != "Loading") report()
        }
    }

    data class Display(val caption: String, val notes: List<String>, val magicFind: Double?)
    private data class Key(val owner: String, val mob: String, val id: String, val raw: String, val rank: Int?, val label: String, val value: Double, val bonus: Double)
    private val cache = mutableMapOf<Key,Display>()

    fun display(source: ItemSource, id: String, raw: String, useMagicFind: Boolean): Display {
        if (!useMagicFind) {
            val base = ItemSearchFormatting.dropChance(raw)
            val caption = DropRates.odds(base) + if (base.conditions.isBlank()) "" else "*"
            return Display(caption, listOf("§7Base chance: ${base.tooltip}"), null)
        }
        val mob = DropRates.mob(source.text("name", source.owner.name))
        val rank = tiers[mob] ?: tiers[DropRates.family(mob)]
        val category = DropRates.category(ItemSearchCatalog.byId[id]?.lore?.lastOrNull().orEmpty())
        val bonus = categoryStats[category] ?: when (category) {
            "Armor" -> FloydItemSearch.armorBonus
            "Weapon" -> FloydItemSearch.weaponBonus
            else -> 0.0
        }
        val (label, value) = current()
        val key = Key(source.owner.id,mob,id,raw,rank,label,value,bonus)
        cache[key]?.let { return it }
        if (cache.size >= 128) cache.clear()
        val base = ItemSearchFormatting.dropChance(raw)
        val notes = mutableListOf("§7Base chance: ${base.tooltip}")
        val types = source.owner.searchLore.lineSequence().firstOrNull { it.startsWith("mob type") }.orEmpty()
        val conditional = gear.matching(source.owner.id,types)
        val total = (value + (rank ?: 0)*3 + bonus + conditional.sumOf { it.amount }).coerceAtMost(500.0)
        val estimate = if (total > 0) DropRates.estimate(base, total) else null
        fun number(n: Double) = ItemSearchFormatting.exact(n.toString())
        if (base.fraction != null) {
            if (estimate != null) {
                notes += "§bEstimated: ${estimate.description}"
                notes += "§7$label: ${number(value)} MF"
                if (gear.held > 0) notes += "§8Included: ${heldLabel()} MF"
                conditional.forEach { notes += "§a${it.description}" }
                if (bonus > 0) notes += "§7$category drop bonus: +${number(bonus)} MF"
            }
            if (label == "Gear only") notes += "§eShow Magic Find in Tab or set Base MF"
            notes += if (rank == null) "§eOpen this mob's Bestiary to add its bonus" else "§7Bestiary $rank: +${rank*3} MF"
            if (estimate != null) notes += "§bTotal: ${number(total)} MF"
        }
        val caption = estimate?.caption ?: DropRates.odds(base)
        return Display(caption + if (base.conditions.isBlank()) "" else "*", notes, estimate?.let { total }).also { cache[key] = it }
    }
}
