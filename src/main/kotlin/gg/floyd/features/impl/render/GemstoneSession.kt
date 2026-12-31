package gg.floyd.features.impl.render

/** Counts mined drops in rough equivalents. Server/world lifetime never owns this session. */
internal class GemstoneSession {
    companion object {
        private const val PAUSED_HUD_LIMIT_MS = 5 * 60_000L
        val npcRoughPrices = linkedMapOf("Ruby" to 3.0, "Amber" to 4.0, "Sapphire" to 4.0,
            "Jade" to 4.0, "Amethyst" to 4.0, "Topaz" to 5.0, "Jasper" to 6.0,
            "Opal" to 4.0, "Aquamarine" to 6.0, "Citrine" to 6.0, "Onyx" to 6.0, "Peridot" to 6.0)
        val qualities = listOf("Rough", "Flawed", "Fine", "Flawless")
        fun units(quality: Int): Double = when (quality) { 0 -> 1.0; 1 -> 80.0; 2 -> 6400.0; else -> 512000.0 }
        private val pristine = Regex("^PRISTINE! You found .*?Flawed (\\w+) Gemstone x([\\d,]+)!$")
        private val rough = Regex("^\\s*\\+([\\d,]+) (?:[^A-Za-z\\n]* )?Rough (\\w+) Gemstone \\([^()]+\\)\\s*$")
        private fun clean(text: String) = text.replace(Regex("§."), "")
    }

    val roughCounts = linkedMapOf<String, Long>()
    var startedMs: Long? = null; private set
    var lastMinedMs: Long? = null; private set
    var lastGemstone: String? = null; private set
    private var pendingSackMs: Long? = null
    private var pausedAtMs: Long? = null
    private var excludedMs = 0L
    val paused: Boolean get() = pausedAtMs != null

    fun showHud(now: Long): Boolean =
        startedMs != null && (pausedAtMs?.let { now - it <= PAUSED_HUD_LIMIT_MS } ?: true)

    fun reset() {
        roughCounts.clear(); startedMs = null; lastMinedMs = null; lastGemstone = null; pendingSackMs = null
        pausedAtMs = null; excludedMs = 0L
    }

    fun expire(now: Long, timeoutMs: Long, pauseWhenIdle: Boolean = false) {
        if (paused) {
            if (!pauseWhenIdle) reset()
            return
        }
        val last = lastMinedMs ?: return
        if (now - last < timeoutMs) return
        if (pauseWhenIdle) {
            pausedAtMs = last + timeoutMs
            pendingSackMs = null
        } else reset()
    }

    fun chat(text: String, sackDetails: Collection<String>, now: Long, timeoutMs: Long, pauseWhenIdle: Boolean = false): Boolean {
        expire(now, timeoutMs, pauseWhenIdle)
        val plain = clean(text)
        val match = pristine.matchEntire(plain)
        if (match != null) {
            val gem = match.groupValues[1]
            val amount = match.groupValues[2].replace(",", "").toLongOrNull() ?: return false
            if (gem !in npcRoughPrices || amount !in 1..1_000_000) return false
            if (startedMs == null) startedMs = now
            pausedAtMs?.let { excludedMs += now - it }
            pausedAtMs = null
            lastMinedMs = now; lastGemstone = gem; pendingSackMs = now
            roughCounts.merge(gem, amount * 80, Long::plus)
            return true
        }
        if (!plain.startsWith("[Sacks]")) return false
        val pending = pendingSackMs ?: return false
        pendingSackMs = null
        // One following sack update per Pristine burst, like SkyHanni. Never count withdrawals,
        // flawed deposits (already counted by Pristine), or unrelated inventory/sack snapshots.
        if (now - pending !in 0..10_000) return false
        var changed = false
        for (line in sackDetails.map(::clean).distinct().flatMap { it.lines() }) {
            val entry = rough.matchEntire(line) ?: continue
            val gem = entry.groupValues[2]
            val amount = entry.groupValues[1].replace(",", "").toLongOrNull() ?: continue
            if (gem !in npcRoughPrices || amount !in 1..1_000_000_000) continue
            roughCounts.merge(gem, amount, Long::plus); changed = true
        }
        return changed
    }

    fun elapsedSeconds(now: Long) = startedMs?.let { (((pausedAtMs ?: now) - it - excludedMs) / 1000.0).coerceAtLeast(1.0) } ?: 0.0
    fun gems(quality: Int) = roughCounts.values.sum() / units(quality)
    fun coins(quality: Int, price: (String, Int) -> Double) =
        roughCounts.entries.sumOf { (gem, count) -> count / units(quality) * price(gem, quality) }
}
