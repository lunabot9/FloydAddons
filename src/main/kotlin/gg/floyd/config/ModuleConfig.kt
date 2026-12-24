@file:Suppress("unused")

package gg.floyd.config

import com.google.gson.*
import gg.floyd.FloydAddonsMod
import gg.floyd.clickgui.settings.Saving
import gg.floyd.clickgui.settings.impl.MapSetting
import gg.floyd.features.Module
import org.apache.logging.log4j.LogManager
import java.io.File

/**
 * # ModuleConfig
 *
 * This class handles saving Modules, and their settings, into a JSON format.
 */
class ModuleConfig internal constructor(file: File) {
    private val logger = LogManager.getLogger("FloydAddons")
    private var loadFailed = false

    /**
     * Main constructor for Addons. (config/floyd/addons/{fileName})
     */
    constructor(fileName: String) : this(File(FloydAddonsMod.configFile, "addons/$fileName"))

    // key is module name in lowercase
    internal val modules: HashMap<String, Module> = hashMapOf()

    private val file: File = file.apply {
        try {
            parentFile.mkdirs()
            createNewFile()
        } catch (e: Exception) {
            logger.error("Error initializing module config", e)
        }
    }

    /**
     * Loads configuration from file, into [modules].
     */
    fun load() {
        loadFailed = false
        var originalContents: String? = null
        try {
            with(file.bufferedReader().use { it.readText() }) {
                originalContents = this
                if (isEmpty()) return

                val jsonArray = JsonParser.parseString(this).asJsonArray ?: return
                // Remap keys that moved between modules in the HUD/GUI reorg before reading them.
                // Persisted immediately so the on-disk config uses the new keys on subsequent loads.
                var migrated = migrateMovedKeys(jsonArray)
                migrated = migratePanelBlurTypeNames(jsonArray) || migrated
                migrated = migrateSparklingCritterEsp(jsonArray) || migrated
                migrated = migratePlayerModelAliases(jsonArray) || migrated
                migrated = migratePanelBorderFadeChroma(jsonArray) || migrated
                migrated = migrateCollapsedEnabledToggles(jsonArray) || migrated
                migrated = mergeRenamedModuleEntries(jsonArray) || migrated
                migrated = migrateIdHiderSwitches(jsonArray) || migrated
                if (migrated) {
                    file.bufferedWriter().use { it.write(gson.toJson(jsonArray)) }
                }
                for (modules in jsonArray) {
                    val moduleObj = modules?.asJsonObject ?: continue
                    val moduleName = moduleObj.get("name").asString
                    val canonicalModule = canonicalModuleName(moduleName)
                    val module = this@ModuleConfig.modules[canonicalModule] ?: continue
                    if (canonicalModule == "mob esp") {
                        moduleObj.getAsJsonObject("settings")?.let { settings ->
                            if (!settings.has("Highlight") && settings.get("Hitboxes")?.asBoolean == true) {
                                settings.addProperty("Highlight", "Box")
                            }
                        }
                    }
                    val enabledElement = moduleObj.get("enabled")
                    if (enabledElement != null && enabledElement.asBoolean != module.enabled) module.toggle(notify = false)
                    val settingObj = moduleObj.get("settings")?.takeIf { it.isJsonObject }?.asJsonObject?.entrySet() ?: continue
                    for ((key, value) in settingObj) {
                        val settingKey = canonicalSettingName(canonicalModule, key)
                        (module.settings[settingKey] as? Saving)?.apply { read(value ?: continue, gson) }
                    }
                }
            }
        } catch (e: Exception) {
            loadFailed = true
            originalContents?.let { contents ->
                runCatching { File(file.parentFile, "${file.name}.load-failed-${System.currentTimeMillis()}.bak").writeText(contents) }
            }
            logger.error("Error initializing module config; saving is blocked to preserve the existing file", e)
        }
    }

    /**
     * A config can list a module under its current name and under a former one at once (Nick Hider
     * beside a stale Neck Hider entry). Each former-name entry is folded into the current one before
     * anything is applied, so entry order no longer decides the result: whatever the current entry
     * states wins, the former entry only fills in what it lacks, and a map setting (Name Mappings)
     * also gains the former entry's keys that do not conflict. Returns true if an entry was folded.
     */
    private fun mergeRenamedModuleEntries(jsonArray: JsonArray): Boolean {
        val currentEntries = hashMapOf<String, JsonObject>()
        for (element in jsonArray) {
            val entry = element as? JsonObject ?: continue
            val name = entry.get("name")?.asString?.lowercase() ?: continue
            if (name !in legacyModuleNames) currentEntries.putIfAbsent(name, entry)
        }
        var changed = false
        val iterator = jsonArray.iterator()
        while (iterator.hasNext()) {
            val former = iterator.next() as? JsonObject ?: continue
            val moduleName = former.get("name")?.asString?.lowercase()?.let(legacyModuleNames::get) ?: continue
            val current = currentEntries[moduleName] ?: continue
            if (!current.has("enabled")) former.get("enabled")?.let { current.add("enabled", it) }
            former.get("settings")?.takeIf { it.isJsonObject }?.asJsonObject?.let { formerSettings ->
                val currentSettings = current.get("settings")?.takeIf { it.isJsonObject }?.asJsonObject
                    ?: JsonObject().also { current.add("settings", it) }
                mergeSettings(moduleName, currentSettings, formerSettings)
            }
            iterator.remove()
            changed = true
            if (loggedMovedKeys.add("merge:$moduleName")) {
                migrationLogger.info("Merged a stale former-name entry into the '{}' module entry.", moduleName)
            }
        }
        return changed
    }

    private fun mergeSettings(moduleName: String, current: JsonObject, former: JsonObject) {
        for ((key, value) in former.entrySet()) {
            val settingName = canonicalSettingName(moduleName, key)
            val currentKey = current.keySet().firstOrNull { canonicalSettingName(moduleName, it).equals(settingName, ignoreCase = true) }
            if (currentKey == null) {
                current.add(key, value)
                continue
            }
            val currentValue = current.get(currentKey)
            if (modules[moduleName]?.settings?.get(settingName) is MapSetting<*, *, *> && currentValue.isJsonObject && value.isJsonObject) {
                val currentMap = currentValue.asJsonObject
                for ((mapKey, mapValue) in value.asJsonObject.entrySet()) {
                    if (currentMap.keySet().none { it.equals(mapKey, ignoreCase = true) }) currentMap.add(mapKey, mapValue)
                }
            }
        }
    }

    /**
     * Saves configuration to files, from [modules]. Returns whether the file now holds them: false when the write
     * fails, or after an incomplete load, which it refuses to overwrite.
     */
    fun save(): Boolean {
        if (loadFailed) {
            logger.warn("Refusing to overwrite {} after an incomplete configuration load", file)
            return false
        }
        return try {
            // reason doing this is better is that
            // using like a custom serializer leaves 'null' in settings that don't save
            // code looks hideous tho, but it fully works
            val jsonArray = JsonArray().apply {
                for ((_, module) in modules) {
                    add(JsonObject().apply {
                        add("name", JsonPrimitive(module.name))
                        add("enabled", JsonPrimitive(module.enabled))
                        add("settings", JsonObject().apply {
                            for ((name, setting) in module.settings) {
                                if (setting is Saving) add(name, setting.write(gson))
                            }
                        })
                    })
                }
            }
            file.bufferedWriter().use { it.write(gson.toJson(jsonArray)) }
            true
        } catch (e: Exception) {
            logger.error("Error saving module config.", e)
            false
        }
    }

    fun state(): Map<String, Any?> = mapOf(
        "file" to file.path,
        "exists" to file.exists(),
        "sizeBytes" to file.length(),
        "moduleCount" to modules.size,
        "loadFailed" to loadFailed
    )

    private companion object {
        private val gson: Gson = GsonBuilder().setPrettyPrinting().create()

        // Resolved directly (not via FloydAddonsMod.logger) so migration logging does not force
        // Minecraft client initialization, keeping the load/migrate path unit-testable.
        private val migrationLogger = LogManager.getLogger("FloydAddons")

        private val legacyModuleNames = mapOf(
            // Display-name renames: the module's lowercase config key changed, so old keys remap forward.
            // The Nick Hider module was saved as "Neck Hider" (a typo) before it was renamed; configs
            // written by those builds keep loading into it.
            "neck hider" to "nick hider",
            "render" to "general",
            "skin" to "custom skin",
            "cape" to "custom cape"
        )

        private val legacySettingNames = mapOf(
            "custom scoreboard" to mapOf(
                "scoreboard larp" to "Scoreboard Name"
            ),
            "camera" to mapOf(
                "freecam speed" to "Speed",
                "freelook distance" to "Distance",
                "disable front camera" to "Disable Front Cam",
                "disable back camera" to "Disable Back Cam",
                "scroll f5 distance" to "Scrolling Changes Distance",
                "reset f5 distance" to "Reset F5 Scrolling",
                "f5 distance" to "Camera Distance"
            ),
            "animations" to mapOf(
                "position x" to "Pos X",
                "position y" to "Pos Y",
                "position z" to "Pos Z",
                "rotation x" to "Rot X",
                "rotation y" to "Rot Y",
                "rotation z" to "Rot Z",
                "hide empty hand" to "Hide Hand"
            ),
            "general" to mapOf(
                "custom time" to "Time Changer",
                "custom time value" to "Time",
                "borderless windowed" to "Borderless Window",
                "window title" to "Instance Title"
            ),
            "mob esp" to mapOf(
                "default color" to "Default ESP Color",
                "stalk color" to "Tracer Color",
                "stalk tracer color" to "Tracer Color"
            ),
            "hiders" to mapOf(
                "third person crosshair" to "3rd Person Crosshair",
                "remove explosion particles" to "No Explosion Particles",
                "no armor mode" to "Target"
            ),
            "nick hider" to mapOf(
                "nickname" to "Default Nick"
            ),
            "custom skin" to mapOf(
                "selected skin" to "Skin"
            ),
            "custom cape" to mapOf(
                "selected cape" to "Image"
            ),
            "player size" to mapOf(
                "scale x" to "X",
                "scale y" to "Y",
                "scale z" to "Z",
                "size target" to "Target"
            ),
            "cone hat" to mapOf(
                "selected image" to "Image",
                "rotation speed" to "Spin Speed"
            ),
            "calculator" to mapOf(
                "keep calc on screen" to "Calculator HUD"
            )
        )

        private fun canonicalModuleName(name: String): String =
            legacyModuleNames[name.lowercase()] ?: name.lowercase()

        private fun canonicalSettingName(moduleName: String, settingName: String): String =
            legacySettingNames[moduleName]?.get(settingName.lowercase()) ?: settingName

        // Modules (canonical names) that once held the ID hiders as inner switches, and the module
        // each switch became. "hiders" is the single Hiders module every hider was a switch of before
        // the hiders became modules of their own; it is no longer registered, so its entry is read here
        // or not at all.
        private val idHiderSwitchOwners = setOf("hiders", "nick hider", "general")
        private val idHiderModules = mapOf(
            "server id hider" to "Server ID Hider",
            "profile id hider" to "Profile ID Hider"
        )

        /**
         * Server ID Hider and Profile ID Hider used to be switches inside the Hiders, Nick Hider or
         * General module; they are modules now. A saved switch becomes the module's own on/off, unless
         * the config already records that module's state. Returns true if a switch was found.
         */
        private fun migrateIdHiderSwitches(jsonArray: JsonArray): Boolean {
            val moduleObjects = hashMapOf<String, JsonObject>()
            for (element in jsonArray) {
                val entry = element as? JsonObject ?: continue
                val name = entry.get("name")?.asString ?: continue
                moduleObjects.putIfAbsent(canonicalModuleName(name), entry)
            }
            var changed = false
            for (element in jsonArray.toList()) {
                val source = element as? JsonObject ?: continue
                if (canonicalModuleName(source.get("name")?.asString ?: continue) !in idHiderSwitchOwners) continue
                val settings = source.get("settings")?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                for (key in settings.keySet().toList()) {
                    val targetName = idHiderModules[key.lowercase()] ?: continue
                    val value = settings.remove(key)
                    changed = true
                    if (!value.isJsonPrimitive || !value.asJsonPrimitive.isBoolean) continue
                    val target = moduleObjects.getOrPut(targetName.lowercase()) {
                        JsonObject().apply {
                            addProperty("name", targetName)
                            jsonArray.add(this)
                        }
                    }
                    if (!target.has("enabled")) target.add("enabled", value)
                    if (loggedMovedKeys.add("id-hider:$targetName")) {
                        migrationLogger.info("Moved the '{}' switch onto the '{}' module.", key, targetName)
                    }
                }
            }
            return changed
        }

        private val legacyPlayerModelNames = mapOf(
            "jew" to "Orthodox Man"
        )

        /**
         * Older Panel Style configs stored the blur kernel selector under the same key as the blur
         * toggle. Move string values to the new `... Blur Type` keys so the boolean toggle can be
         * registered and loaded independently. Boolean values from still older configs stay put.
         */
        private fun migratePanelBlurTypeNames(jsonArray: JsonArray): Boolean {
            val panelStyle = jsonArray.asSequence()
                .mapNotNull { it as? JsonObject }
                .firstOrNull { canonicalModuleName(it.get("name")?.asString ?: return@firstOrNull false) == "panel style" }
                ?: return false
            val settings = panelStyle.get("settings")
                ?.takeIf { it.isJsonObject }
                ?.asJsonObject
                ?: return false

            var changed = false
            for (prefix in panelBlurSettingPrefixes) {
                val oldKey = "$prefix Blur"
                val oldValue = settings.get(oldKey)
                    ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }
                    ?: continue
                val typeKey = "$prefix Blur Type"
                if (!settings.has(typeKey)) settings.add(typeKey, oldValue.deepCopy())
                settings.remove(oldKey)
                changed = true
            }
            return changed
        }

        private val panelBlurSettingPrefixes = listOf(
            "Panel",
            "Scoreboard",
            "Inventory HUD",
            "Day Tracker",
            "Calculator",
            "Music Overlay",
            "ESP Overhead",
        )

        /**
         * Destination of a relocated setting key: the canonical (lowercased) name of the module that
         * now owns it, and the setting key it is serialized under there ([toKey], same as the source
         * key unless the setting was also renamed).
         */
        private data class MovedKey(val toModule: String, val toKey: String)

        /**
         * Setting-name keys (as serialized under their owning module) that were relocated to a
         * different module during the HUD/GUI reorg, paired with the module that now owns them and
         * the key they are stored under there.
         *
         * Every Floyd panel cosmetic now lives on the unified "Panel Style" module ([FloydPanelStyle]):
         * background, border color/chroma/fade, padding, corner radius, border width, blur, and the
         * chat-wide chroma toggle. So beyond the original HUD→per-module reorg, all of those keys also
         * funnel into "panel style":
         *  - legacy "HUD" / per-panel scoreboard color+fade+padding -> Panel Style border color/fade/padding,
         *  - the General (a.k.a. "Render") panel and Full Chat Chroma keys -> Panel Style,
         *  - Player ESP's removed Overhead padding/fade -> Panel Style.
         *
         * Order matters: "hud" is migrated DIRECTLY to its final Panel Style destinations (one hop) so
         * legacy configs never depend on a second pass; the per-module entries below catch configs that
         * already adopted the intermediate dedicated modules. The inventory HUD keys are NOT panel
         * cosmetics, so they still land on the Inventory HUD module.
         */
        private val movedKeysByModule: Map<String, Map<String, MovedKey>> = mapOf(
            "hud" to mapOf(
                // Legacy scoreboard cosmetics -> unified Panel Style.
                "Scoreboard Color" to MovedKey("panel style", "Panel Border Color"),
                "Scoreboard Fade" to MovedKey("panel style", "Border Fade"),
                "Scoreboard Fade Color" to MovedKey("panel style", "Border Fade Color"),
                "Padding" to MovedKey("panel style", "Panel Padding"),
                "Scoreboard HUD" to MovedKey("custom scoreboard", "Scoreboard HUD"),
                // inventory* -> Inventory HUD (not a panel cosmetic).
                "Inventory HUD Scale" to MovedKey("inventory hud", "Inventory HUD Scale"),
                "Inventory HUD" to MovedKey("inventory hud", "Inventory HUD"),
                // hudCornerRadius -> Panel Style "Panel Corner Radius" (setting deleted, value folded in).
                "HUD Corner Radius" to MovedKey("panel style", "Panel Corner Radius")
            ),
            // Intermediate configs that already moved the corner radius onto the (now renamed) Render
            // module still hold the deleted "HUD Corner Radius" key; fold it into the shared radius.
            "render" to mapOf(
                "HUD Corner Radius" to MovedKey("panel style", "Panel Corner Radius"),
                "Panel Corner Radius" to MovedKey("panel style", "Panel Corner Radius"),
                "Panel Border Width" to MovedKey("panel style", "Panel Border Width"),
                "Panel Blur" to MovedKey("panel style", "Panel Blur"),
                "Panel Blur Strength" to MovedKey("panel style", "Panel Blur Strength"),
                "Full Chat Chroma" to MovedKey("panel style", "Full Chat Chroma"),
                // Global custom font split off onto its own Font module; the raw-path "Custom Font File"
                // becomes the picker's selected-file "Font" key.
                "Global Custom Font" to MovedKey("font", "Global Custom Font"),
                "Custom Font File" to MovedKey("font", "Font"),
                // Window styling (borderless + instance title) un-nested onto the Misc "Window" module
                // when the Render/General module was dissolved. Both the recent display-name keys and the
                // oldest raw lowercase keys are caught so no saved value is lost.
                "Borderless Window" to MovedKey("window", "Borderless Window"),
                "Instance Title" to MovedKey("window", "Instance Title"),
                "Borderless Windowed" to MovedKey("window", "Borderless Window"),
                "Window Title" to MovedKey("window", "Instance Title")
            ),
            // General is the renamed Render module; the panel*/Full Chat Chroma settings moved off it
            // onto Panel Style, the global-font settings moved onto the Font module, and the window
            // styling toggles moved onto the Misc Window module when the module was dissolved.
            "general" to mapOf(
                "Panel Corner Radius" to MovedKey("panel style", "Panel Corner Radius"),
                "Panel Border Width" to MovedKey("panel style", "Panel Border Width"),
                "Panel Blur" to MovedKey("panel style", "Panel Blur"),
                "Panel Blur Strength" to MovedKey("panel style", "Panel Blur Strength"),
                "Full Chat Chroma" to MovedKey("panel style", "Full Chat Chroma"),
                "Global Custom Font" to MovedKey("font", "Global Custom Font"),
                "Custom Font File" to MovedKey("font", "Font"),
                "Borderless Window" to MovedKey("window", "Borderless Window"),
                "Instance Title" to MovedKey("window", "Instance Title"),
                "Borderless Windowed" to MovedKey("window", "Borderless Window"),
                "Window Title" to MovedKey("window", "Instance Title")
            ),
            // Custom Scoreboard owned per-panel scoreboard cosmetics before they were unified.
            "custom scoreboard" to mapOf(
                "Scoreboard Color" to MovedKey("panel style", "Panel Border Color"),
                "Scoreboard Fade" to MovedKey("panel style", "Border Fade"),
                "Scoreboard Fade Color" to MovedKey("panel style", "Border Fade Color"),
                "Padding" to MovedKey("panel style", "Panel Padding")
            ),
            // Player ESP owned per-panel overhead cosmetics before they were unified.
            "player esp" to mapOf(
                "Overhead Padding" to MovedKey("panel style", "Panel Padding"),
                "Overhead Fade" to MovedKey("panel style", "Border Fade"),
                "Overhead Fade Color" to MovedKey("panel style", "Border Fade Color")
            )
            // LEGACY-CLICKGUI-SPLIT HOOK: once LegacyClickGUIModule lands (UX cleanup item 4), add a
            // "clickgui" entry here remapping the legacy styling keys (Button Text*, Button Border*,
            // GUI Border*, Chat notifications) to "legacy click gui". Absent that module the keys
            // stay on ClickGUIModule and must NOT be moved, so leave this commented until it exists.
        )

        // Tracks which (source module -> setting) remaps have already been logged so each is noted once.
        private val loggedMovedKeys: MutableSet<String> = hashSetOf()

        /**
         * Moves any persisted [movedKeysByModule] entries from their old owning module's settings
         * object into the settings object of the module that now owns them (under the new key,
         * creating the destination module entry if the config predates it). A move is skipped when
         * the destination already has an explicit value for the key, so a deliberately-set value is
         * never clobbered. Returns true if anything was remapped.
         */
        private fun migrateMovedKeys(jsonArray: JsonArray): Boolean {
            var changed = false
            val moduleObjects: MutableMap<String, JsonObject> = jsonArray.asSequence()
                .mapNotNull { it as? JsonObject }
                .filter { it.get("name")?.asString != null }
                .associateByTo(hashMapOf()) { it.get("name").asString.lowercase() }

            for ((sourceModule, moves) in movedKeysByModule) {
                val sourceObj = moduleObjects[sourceModule] ?: continue
                val sourceSettings = sourceObj.get("settings")?.takeIf { it.isJsonObject }?.asJsonObject ?: continue

                for ((settingKey, target) in moves) {
                    if (!sourceSettings.has(settingKey)) continue
                    val value = sourceSettings.get(settingKey)
                    sourceSettings.remove(settingKey)
                    changed = true

                    val targetSettings = settingsObjectFor(jsonArray, moduleObjects, target.toModule)
                    if (!targetSettings.has(target.toKey)) targetSettings.add(target.toKey, value)

                    val logKey = "$sourceModule:$settingKey"
                    if (loggedMovedKeys.add(logKey)) {
                        migrationLogger.info(
                            "Migrated config key '{}' from '{}' to '{}' as '{}'.",
                            settingKey, sourceModule, target.toModule, target.toKey
                        )
                    }
                }
            }
            return changed
        }

        /**
         * Promotes Mob ESP's former inner Sparkling Critters toggle into its own module while
         * preserving the old effective state and visual settings. The new module stays disabled
         * unless both the old Mob ESP module and its inner toggle were enabled.
         */
        private fun migrateSparklingCritterEsp(jsonArray: JsonArray): Boolean {
            val moduleObjects = jsonArray.asSequence()
                .mapNotNull { it as? JsonObject }
                .filter { it.get("name")?.asString != null }
                .associateByTo(hashMapOf()) { canonicalModuleName(it.get("name").asString) }
            val source = moduleObjects["mob esp"] ?: return false
            val sourceSettings = source.get("settings")
                ?.takeIf { it.isJsonObject }
                ?.asJsonObject
                ?: return false
            val legacyToggle = sourceSettings.get(SPARKLING_CRITTER_LEGACY_KEY) ?: return false
            val wasEnabled = runCatching { source.get("enabled")?.asBoolean }.getOrNull() == true &&
                runCatching { legacyToggle.asBoolean }.getOrDefault(false)
            sourceSettings.remove(SPARKLING_CRITTER_LEGACY_KEY)

            val destination = moduleObjects[SPARKLING_CRITTER_MODULE] ?: JsonObject().apply {
                addProperty("name", "Sparkling Critter ESP")
                add("settings", JsonObject())
                jsonArray.add(this)
                moduleObjects[SPARKLING_CRITTER_MODULE] = this
            }
            if (!destination.has("enabled")) destination.addProperty("enabled", wasEnabled)
            val destinationSettings = destination.get("settings")
                ?.takeIf { it.isJsonObject }
                ?.asJsonObject
                ?: JsonObject().also { destination.add("settings", it) }
            for ((sourceKey, destinationKey) in sparklingCritterCopiedSettings) {
                if (!destinationSettings.has(destinationKey) && sourceSettings.has(sourceKey)) {
                    destinationSettings.add(destinationKey, sourceSettings.get(sourceKey).deepCopy())
                }
            }

            if (loggedMovedKeys.add("mob esp:$SPARKLING_CRITTER_LEGACY_KEY")) {
                migrationLogger.info(
                    "Promoted Mob ESP setting '{}' into the standalone Sparkling Critter ESP module.",
                    SPARKLING_CRITTER_LEGACY_KEY
                )
            }
            return true
        }

        /**
         * Rewrites legacy Player Model option labels to their current selector entry names before the
         * settings are read. SelectorSetting falls back to the first option when a saved string is no
         * longer present, so these aliases must be normalized first to avoid silently selecting the
         * default Tung Tung Sahur entry.
         */
        private fun migratePlayerModelAliases(jsonArray: JsonArray): Boolean {
            var changed = false
            for (element in jsonArray) {
                val moduleObj = element as? JsonObject ?: continue
                val moduleName = moduleObj.get("name")?.asString ?: continue
                if (canonicalModuleName(moduleName) != "player model") continue
                val settings = moduleObj.get("settings")?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                val model = settings.get("Model")?.takeIf { it.isJsonPrimitive }?.asString ?: continue
                val migratedModel = legacyPlayerModelNames[model.lowercase()] ?: continue
                settings.addProperty("Model", migratedModel)
                changed = true
                if (loggedMovedKeys.add("player model:model:$model")) {
                    migrationLogger.info("Migrated Player Model selection '{}' to '{}'.", model, migratedModel)
                }
            }
            return changed
        }

        // Modules whose redundant inner "Enabled" BooleanSetting was collapsed into the module's own
        // on/off switch (canonical lowercase names). Nick Hider joined once the server-ID tracker's
        // lifecycle moved to the Server ID Hider module — its toggle now gates only nick replacement.
        private val collapsedEnabledModules =
            setOf("custom cape", "cone hat", "x-ray", "discord presence", "local control", "nick hider")

        private const val SPARKLING_CRITTER_LEGACY_KEY = "Sparkling Critters"
        private const val SPARKLING_CRITTER_MODULE = "sparkling critter esp"
        private val sparklingCritterCopiedSettings = mapOf(
            "Tracers" to "Tracers",
            "Hitboxes" to "Hitboxes",
            "Default ESP Color" to "Color"
        )

        /**
         * Collapses the removed inner "Enabled" toggle into the module's own on/off, preserving each
         * existing user's effective state: new module enabled = (saved module enabled) AND (saved
         * "Enabled"). Runs once on load and is persisted, so the orphaned key disappears afterward.
         */
        private fun migrateCollapsedEnabledToggles(jsonArray: JsonArray): Boolean {
            var changed = false
            for (element in jsonArray) {
                val moduleObj = element as? JsonObject ?: continue
                val name = moduleObj.get("name")?.asString ?: continue
                if (canonicalModuleName(name) !in collapsedEnabledModules) continue
                val settings = moduleObj.get("settings")?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                if (!settings.has("Enabled")) continue
                val innerEnabled = runCatching { settings.get("Enabled").asBoolean }.getOrDefault(false)
                val moduleEnabled = runCatching { moduleObj.get("enabled").asBoolean }.getOrDefault(false)
                settings.remove("Enabled")
                moduleObj.add("enabled", JsonPrimitive(moduleEnabled && innerEnabled))
                changed = true
                if (loggedMovedKeys.add("$name:Enabled")) {
                    migrationLogger.info("Collapsed inner 'Enabled' toggle into the module on/off for '{}'.", name)
                }
            }
            return changed
        }

        /**
         * Folds Panel Style's former sibling border toggles — "Border Chroma", "Border Fade" and the
         * "Border Fade Color" picker — into the unified "Panel Border Color"'s own chroma/fade/fadeColor
         * fields (the [gg.floyd.utils.Color] now carries them, configured inside the picker). Runs AFTER
         * [migrateMovedKeys] so legacy scoreboard/overhead fade keys have already landed on "Border Fade" /
         * "Border Fade Color". Chroma wins over fade, matching the old effectiveBorderColor precedence.
         * Persisted once on load, so the orphaned sibling keys disappear afterward.
         */
        private fun migratePanelBorderFadeChroma(jsonArray: JsonArray): Boolean {
            val panel = jsonArray.asSequence()
                .mapNotNull { it as? JsonObject }
                .firstOrNull { it.get("name")?.asString?.lowercase() == "panel style" } ?: return false
            val settings = panel.get("settings")?.takeIf { it.isJsonObject }?.asJsonObject ?: return false

            val hasChroma = settings.has("Border Chroma")
            val hasFade = settings.has("Border Fade")
            val hasFadeColor = settings.has("Border Fade Color")
            if (!hasChroma && !hasFade && !hasFadeColor) return false

            // Locate or build the Panel Border Color object (legacy string form -> object). When absent
            // we leave chroma unset (defaults false) so an explicitly-set fade is honored.
            val borderEl = settings.get("Panel Border Color")
            val border: JsonObject = when {
                borderEl != null && borderEl.isJsonObject -> borderEl.asJsonObject
                borderEl != null && borderEl.isJsonPrimitive ->
                    JsonObject().apply { addProperty("hex", borderEl.asString) }
                        .also { settings.add("Panel Border Color", it) }
                else ->
                    JsonObject().apply { addProperty("hex", "#FFFFFFFF") }
                        .also { settings.add("Panel Border Color", it) }
            }

            val existingChroma = runCatching { border.get("chroma")?.asBoolean }.getOrNull() ?: false
            val borderChroma = hasChroma && runCatching { settings.get("Border Chroma").asBoolean }.getOrDefault(false)
            val borderFade = hasFade && runCatching { settings.get("Border Fade").asBoolean }.getOrDefault(false)

            val chroma = existingChroma || borderChroma
            border.addProperty("chroma", chroma)
            border.addProperty("fade", borderFade && !chroma)

            if (hasFadeColor) {
                val fadeEl = settings.get("Border Fade Color")
                val hex = when {
                    fadeEl.isJsonObject -> fadeEl.asJsonObject.get("hex")?.asString
                    fadeEl.isJsonPrimitive -> fadeEl.asString
                    else -> null
                }
                if (!hex.isNullOrBlank()) border.addProperty("fadeColor", if (hex.startsWith("#")) hex else "#$hex")
            }

            settings.remove("Border Chroma")
            settings.remove("Border Fade")
            settings.remove("Border Fade Color")

            if (loggedMovedKeys.add("panel style:border-fade-chroma")) {
                migrationLogger.info("Folded Panel Style border chroma/fade toggles into the Panel Border Color picker.")
            }
            return true
        }

        /**
         * Returns the settings [JsonObject] for [targetModule], creating and appending a module
         * entry (and its empty settings object) to [jsonArray] if the config has none yet.
         */
        private fun settingsObjectFor(
            jsonArray: JsonArray,
            moduleObjects: MutableMap<String, JsonObject>,
            targetModule: String
        ): JsonObject {
            moduleObjects[targetModule]?.let { obj ->
                obj.get("settings")?.takeIf { it.isJsonObject }?.let { return it.asJsonObject }
                return JsonObject().also { obj.add("settings", it) }
            }
            // Config predates the destination module: append a fresh entry. The post-load save()
            // re-normalizes the "name" casing from the in-memory module, and load() lowercases names.
            val moduleObj = JsonObject().apply {
                addProperty("name", targetModule)
            }
            val settings = JsonObject()
            moduleObj.add("settings", settings)
            jsonArray.add(moduleObj)
            moduleObjects[targetModule] = moduleObj
            return settings
        }
    }

    override fun toString(): String {
        return "ModuleConfig(file=$file)"
    }
}

/**
 * Writes every one of [configs], then the sidecar files with [saveSidecars], and returns whether all of them were
 * written. A file that cannot be written does not stop the others.
 */
internal fun saveConfigFiles(configs: Iterable<ModuleConfig>, saveSidecars: () -> Boolean): Boolean {
    var saved = true
    for (config in configs) {
        if (!config.save()) saved = false
    }
    return saveSidecars() && saved
}
