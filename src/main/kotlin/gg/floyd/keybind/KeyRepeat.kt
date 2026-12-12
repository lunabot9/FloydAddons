package gg.floyd.keybind

/**
 * Whether the key event vanilla is dispatching to `KeyMapping.click` is the platform's auto-repeat of a held key.
 * Only action 1 is a physical press on every target: GLFW passes repeats as 2 (26.1.2, 26.2) and SDL's repeat flag
 * arrives as -1 (26.3). Mouse buttons never repeat.
 */
object KeyRepeat {
    private const val PRESS = 1

    @JvmStatic
    var active = false
        private set

    /** Runs [click], vanilla's click for a key event with [action], with [active] set for its duration. */
    @JvmStatic
    fun during(action: Int, click: Runnable) {
        active = action != PRESS
        try {
            click.run()
        } finally {
            active = false
        }
    }
}
