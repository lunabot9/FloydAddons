package gg.floyd.utils.render

/** Validate before narrowing to Int or asking the driver to allocate an offscreen HUD target. */
internal object PipTextureBounds {
    var rejected = 0L
        private set

    fun dimensions(x0: Int, y0: Int, x1: Int, y1: Int, scale: Int, hardwareLimit: Int): Pair<Int, Int>? {
        val width = (x1.toLong() - x0) * scale
        val height = (y1.toLong() - y0) * scale
        val limit = minOf(hardwareLimit, 8192).toLong()
        if (scale <= 0 || width <= 0 || height <= 0 || width > limit || height > limit || width * height > 8L * 1024 * 1024) {
            rejected++
            return null
        }
        return width.toInt() to height.toInt()
    }
}
