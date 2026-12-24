package gg.floyd.features

import gg.floyd.features.Category.Companion.categories

@ConsistentCopyVisibility
data class Category private constructor(val name: String) {
    companion object {

        /**
         * Map containing all the categories, with the key being the name.
         *
         * Declaration order is UI order: every Floyd surface (panel Click GUI, settings sidebar,
         * legacy module browser, `/state`) lists categories the way they are declared here.
         * Category names double as keys in saved panel positions, so renames need a migration.
         */
        val categories: LinkedHashMap<String, Category> = linkedMapOf()

        /** In-world visuals: X-Ray, every ESP, sky/time/crosshair changers and world overlays. */
        @JvmField
        val RENDER = custom(name = "Render")
        /** Movable on-screen overlays and notifications. */
        @JvmField
        val HUD = custom(name = "HUD")
        /** How Floyd's own menus look: palette, panel style, font, main menu. */
        @JvmField
        val THEME = custom(name = "Theme")
        /** Visual hiders plus the privacy hiders (IDs, nick, brand, mods, watchdog). */
        @JvmField
        val HIDERS = custom(name = "Hiders")
        @JvmField
        val COSMETIC = custom(name = "Cosmetic")
        @JvmField
        val CAMERA = custom(name = "Camera")
        @JvmField
        val PVP = custom(name = "PvP")
        /** SkyBlock helpers and other quality-of-life tools. */
        @JvmField
        val QOL = custom(name = "QoL")
        @JvmField
        val MISC = custom(name = "Misc")
        @JvmField
        val AGENT = custom(name = "Agent")

        /**
         * Returns a category with name provided.
         *
         * If a category with the same name has already been made, it won't reallocate.
         * Otherwise, it will be added to [categories].
         */
        fun custom(name: String): Category {
            return categories.getOrPut(name) { Category(name) }
        }

        /** Categories that list at least one GUI-visible module of [modules], in declaration order. */
        fun active(modules: Iterable<Module>): List<Category> {
            val listed = modules.filter { it.visibleInGui }.mapTo(hashSetOf()) { it.category }
            return categories.values.filter { it in listed }
        }
    }
}
