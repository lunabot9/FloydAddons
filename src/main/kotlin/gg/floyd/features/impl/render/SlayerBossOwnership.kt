package gg.floyd.features.impl.render

import kotlin.math.abs

/** Pure spatial matching for the separate owner hologram sent above a Slayer boss. */
internal object SlayerBossOwnership {
    data class Point(val id: Int, val x: Double, val y: Double, val z: Double)
    data class Label(val point: Point, val owner: String)
    private val ownerPattern = Regex("^([A-Za-z0-9_]{1,16})['’]s\\s+SLAYER BOSS$", RegexOption.IGNORE_CASE)
    fun owner(text: String): String? = ownerPattern.matchEntire(text.replace(Regex("§."), "").trim())?.groupValues?.get(1)

    fun horizontal(a: Point, b: Point): Double = (a.x-b.x)*(a.x-b.x)+(a.z-b.z)*(a.z-b.z)
    private fun score(label: Label, mob: Point): Double? {
        val horizontal = horizontal(label.point, mob)
        val height = label.point.y-mob.y
        if (horizontal > 1.0 || height !in 0.0..4.5) return null
        return horizontal * 16 + abs(height-2.5)
    }

    /** Mutual nearest matches; conflicting/overlapping owner labels stay visible. */
    fun match(labels: List<Label>, mobs: List<Point>): Map<Int, Label> {
        fun <T> uniqueNearest(values: List<Pair<T, Double>>): T? {
            val sorted = values.sortedBy { it.second }
            if (sorted.isEmpty() || sorted.size > 1 && abs(sorted[0].second-sorted[1].second) < .05) return null
            return sorted.first().first
        }
        val bestMob = labels.associate { label -> label.point.id to uniqueNearest(mobs.mapNotNull { mob -> score(label,mob)?.let { mob.id to it } }) }
        return mobs.mapNotNull { mob ->
            val label = uniqueNearest(labels.mapNotNull { label -> score(label,mob)?.let { label to it } })
            label?.takeIf { bestMob[it.point.id] == mob.id }?.let { mob.id to it }
        }.toMap()
    }
}
