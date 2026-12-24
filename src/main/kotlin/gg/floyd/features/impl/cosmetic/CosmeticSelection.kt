package gg.floyd.features.impl.cosmetic

/** Display-only resolution of a saved cosmetic file name against the files currently on disk. */
object CosmeticSelection {
    /**
     * File to display for the saved [selected] name: the matching entry of [available] (exact, then
     * case-insensitive), else the first one, else null. Callers must NOT write the result back to
     * the saved setting; a missing selection stays as saved and only the shown texture falls back.
     */
    fun displayFile(selected: String, available: List<String>): String? =
        available.firstOrNull { it == selected }
            ?: available.firstOrNull { it.equals(selected, ignoreCase = true) }
            ?: available.firstOrNull()
}
