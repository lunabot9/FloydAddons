package gg.floyd.features

import gg.floyd.Branding
import java.io.File
import java.lang.reflect.Modifier
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Pins where every module lives. A module's config key is its lowercase name, so these names are
 * also the compatibility contract with saved configs.
 */
class ModuleCategoryLayoutTest {
    private val expectedLayout: Map<String, List<String>> = linkedMapOf(
        "Render" to listOf(
            "X-Ray", "Mob ESP", "Sven Solver", "Sparkling Critter ESP", "Floor Drop ESP", "Player ESP", "Block Search",
            "Custom Sky", "Time Changer", "Dark Mode", "Animations",
            "Crosshair Changer", "3rd Person Crosshair", "Custom Hub Map", "SkyBlock Pack Disabler",
        ),
        "HUD" to listOf(
            "HUD", "Inventory HUD", "Custom Scoreboard", "Day Tracker", "Music Overlay",
            "Notifier", "Fell Notification", "Mining Ability Ready", "Sack Tracker", "Gemstone Tracker",
            "SkyBlock LVL 7 Guide",
        ),
        "Theme" to listOf("UI Theme", "Panel Style", "Font", "Click GUI", Branding.LEGACY_GUI_NAME, "Custom Main Menu"),
        "Hiders" to listOf(
            "No Hurt Camera", "Remove Fire Overlay", "Disable Hunger Bar", "Hide Potion Effects", "Hide Entity Fire",
            "Disable Arrows", "Remove Falling Blocks", "No Explosion Particles", "Remove Tab Ping", "No Armor",
            "Hide Others Slayer Bosses",
            "Server ID Hider", "Profile ID Hider", "Nick Hider", "Spoof Client Brand", "Mod Hider", "Hide Watchdog Messages",
        ),
        "Cosmetic" to listOf(
            "Custom Skin", "Custom Cape", "Cone Hat", "China Hat", "Player Model", "Player Size", "Shared Cosmetics",
        ),
        "Camera" to listOf("Freecam", "Freelook", "F5 Customizer"),
        "PvP" to listOf("Auto Clicker", "Auto Totem", "Loadout Swapper"),
        "QoL" to listOf("Auto Experiments", "Sack Supercraft", "Item Search"),
        "Misc" to listOf(
            "Calculator", "Discord Presence", "Local Control", "Gameplay Capture", "Taskbar Icon",
            "Window", "Update Checker", "Focus Loss Prevention",
        ),
        "Agent" to listOf("Companion"),
    )

    private val catalog get() = ModuleCatalog.modules

    @Test
    fun `categories are declared in the order every menu lists them`() {
        assertEquals(expectedLayout.keys.toList(), Category.categories.keys.toList())
    }

    @Test
    fun `every module sits in its expected category`() {
        val actual = catalog.groupBy { it.category.name }.mapValues { (_, modules) -> modules.map { it.name } }

        assertEquals(expectedLayout, actual)
    }

    @Test
    fun `no category is empty and no module has an undeclared category`() {
        Category.categories.values.forEach { category ->
            assertTrue(catalog.any { it.category === category }, "${category.name} has no modules")
        }
        catalog.forEach { module ->
            assertEquals(module.category, Category.categories[module.category.name], "${module.name} uses an unregistered category")
        }
    }

    @Test
    fun `every category lists at least one module in the GUI`() {
        assertEquals(Category.categories.values.toList(), Category.active(catalog))
    }

    @Test
    fun `hidden modules are the ones with their own editor or page`() {
        val hidden = catalog.filterNot { it.visibleInGui }.map { it.name }

        assertEquals(listOf("UI Theme", Branding.LEGACY_GUI_NAME, "Taskbar Icon"), hidden)
    }

    @Test
    fun `module names are unique config keys`() {
        val keys = catalog.map { it.name.lowercase() }

        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `the dead Player category is gone and PvP and QoL are separate panels`() {
        assertEquals(null, Category.categories["Player"])
        assertNotNull(Category.categories["PvP"])
        assertNotNull(Category.categories["QoL"])
        assertTrue(Category.PVP !== Category.QOL)
    }

    @Test
    fun `renamed Nick Hider keeps its Hiders home and no module still uses the Neck Hider name`() {
        val nickHider = catalog.single { it.name == "Nick Hider" }

        assertEquals(Category.HIDERS, nickHider.category)
        assertTrue(catalog.none { it.name.equals("Neck Hider", ignoreCase = true) })
    }

    @Test
    fun `every module class in the mod is registered in the catalog`() {
        val registered = catalog.mapTo(sortedSetOf()) { it::class.java.name }

        assertEquals(registered, concreteModuleClasses().toSortedSet())
    }

    /** Production `Module` singletons found on the test classpath, loaded without running their initializers. */
    private fun concreteModuleClasses(): List<String> {
        val loader = Thread.currentThread().contextClassLoader
        return System.getProperty("java.class.path").split(File.pathSeparator)
            .map(::File)
            .filter { it.isDirectory && "main" in it.path.split(File.separatorChar) }
            .flatMap { root ->
                root.walkTopDown().filter { it.isFile && it.extension == "class" }.map { it.relativeTo(root).path }.toList()
            }
            .filter { it.startsWith("gg${File.separatorChar}floyd") && '$' !in it }
            .map { it.removeSuffix(".class").replace(File.separatorChar, '.') }
            .filter { name ->
                runCatching {
                    val type = Class.forName(name, false, loader)
                    Module::class.java.isAssignableFrom(type) && type != Module::class.java && !Modifier.isAbstract(type.modifiers)
                }.getOrDefault(false)
            }
    }
}
