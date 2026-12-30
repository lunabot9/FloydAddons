package gg.floyd.features.impl.cosmetic

/**
 * Remembers what one saved selection resolved to, and what a failed resolution fell back to, so that an
 * unreadable file is opened once per selection rather than on every read. The cache is dropped by [reload]
 * or when the selection changes.
 */
internal class SelectionResolutionCache<T : Any> {
    private var selection: String? = null
    private var value: T? = null

    /** The cached value for [selected]; otherwise [resolve]'s result, or [fallback] when it throws. */
    fun get(selected: String, fallback: T, resolve: () -> T): T {
        val cached = value
        if (cached != null && selection == selected) return cached
        val resolved = try {
            resolve()
        } catch (_: Exception) {
            fallback
        }
        selection = selected
        value = resolved
        return resolved
    }

    fun reload() {
        selection = null
        value = null
    }
}

/**
 * Width over height of the cape drawn on a player. [FALLBACK] stands in when the cape's own size is not known: another
 * player's cape, or a picked file that cannot be read.
 */
internal object CapeAspect {
    const val FALLBACK = 2.0f

    fun of(width: Int, height: Int): Float =
        if (width > 0 && height > 0) width.toFloat() / height.toFloat() else FALLBACK
}
