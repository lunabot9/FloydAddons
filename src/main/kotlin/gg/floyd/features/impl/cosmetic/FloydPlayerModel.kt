package gg.floyd.features.impl.cosmetic

import gg.floyd.FloydAddonsMod.mc
import gg.floyd.clickgui.settings.impl.ActionSetting
import gg.floyd.clickgui.settings.impl.BooleanSetting
import gg.floyd.clickgui.settings.impl.SelectorSetting
import gg.floyd.clickgui.settings.impl.StringSetting
import gg.floyd.features.Category
import gg.floyd.features.Module
import gg.floyd.utils.modMessage

internal object FloydPlayerModelSelection {
    private const val MINION_MODEL = "Minion"
    private const val LOW_POLY_TUNG_MODEL = "Low Poly Tung"
    private const val ORTHODOX_MAN_MODEL = "Orthodox Man"
    private val customModels = listOf("Tung Tung Sahur", LOW_POLY_TUNG_MODEL, "George Floyd", "Jenny", ORTHODOX_MAN_MODEL, MINION_MODEL)
    val models = customModels + VanillaMobCatalog.labels
    private val modelsByLowercase = models.associateBy { it.lowercase() }
    val modelDescriptions = mapOf(
        "Tung Tung Sahur" to "Tung Tung Sahur player model created by ImJoyler.",
        ORTHODOX_MAN_MODEL to "A bundled suit-and-hat player model inspired by a reference portrait.",
        MINION_MODEL to "Uses the Copper Golem's height and animations with a Floyd minion texture."
    ) + VanillaMobCatalog.labels.associateWith {
        "Uses Minecraft's built-in mob model, texture, and animations for your player."
    }

    fun selectedName(index: Int): String = models.getOrElse(index) { models.first() }

    fun canonicalModelName(value: String?): String? {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        modelsByLowercase[trimmed.lowercase()]?.let { return it }

        val normalizedId = trimmed
            .removePrefix("minecraft:")
            .lowercase()
            .replace(' ', '_')
        if (normalizedId == "low_poly_tung" || normalizedId == "low_poly_tung_tung_sahur") return LOW_POLY_TUNG_MODEL
        if (normalizedId == "minion") return MINION_MODEL

        VanillaMobCatalog.labelForId(normalizedId)?.let { return it }
        return null
    }

    fun vanillaMobId(model: String): String? =
        if (model == MINION_MODEL) "copper_golem"
        else VanillaMobCatalog.idForLabel(model)
}

/**
 * Replaces the local player's rendered body with a Floyd-owned model. Nothing is sent to the
 * server and no entity dimensions, hitboxes, movement, or gameplay state are changed.
 */
object FloydPlayerModel : Module(
    name = "Player Model",
    category = Category.COSMETIC,
    description = "Client-side-only custom model for your player. Tung Tung Sahur model by ImJoyler.",
    toggled = false,
) {
    private val model by SelectorSetting(
        "Model",
        FloydPlayerModelSelection.models.first(),
        FloydPlayerModelSelection.models,
        desc = "The custom model shown for your local player.",
        optionDescriptions = FloydPlayerModelSelection.modelDescriptions
    )

    private val showHeads by BooleanSetting(
        "Show Heads",
        false,
        desc = "Shows equipped player and mob heads while the custom player model is active."
    )

    var selectedModelFile by StringSetting(
        "Model File",
        "",
        96,
        desc = "OBJ or GLB file in config/floydaddons/models, rendered for yourself. Blank uses the bundled model above."
    )

    private val openModelFolder by ActionSetting("Open Model Folder", desc = "Opens config/floydaddons/models.") {
        FloydModelFiles.ensureSeeded()
        modMessage(
            if (FloydModelFiles.openFolder()) "Opened model folder: ${FloydModelFiles.modelDir}"
            else "Could not open model folder: ${FloydModelFiles.modelDir}"
        )
    }

    private val listModelFiles by ActionSetting("List Model Files", desc = "Prints model files found in config/floydaddons/models.") {
        val files = FloydModelFiles.availableFiles()
        modMessage(
            if (files.isEmpty()) "No model files found in ${FloydModelFiles.modelDir}"
            else "Model files:\n" + files.joinToString("\n") { "${it.fileName} (${it.format})" }
        )
    }

    private val reloadModelFiles by ActionSetting("Reload Model Files", desc = "Re-reads model files from config/floydaddons/models.") {
        FloydModelFiles.reload()
        modMessage("Reloaded model files: ${FloydModelFiles.availableFiles().size} available")
    }

    /** Model file rendered for the local body, or null when the bundled selection applies. */
    @JvmStatic
    fun customModelFor(id: Int): ImportedFileModel? {
        if (!enabled || !FloydSelfPlayer.isSelf(id)) return null
        val name = selectedModelFile
        if (name.isBlank()) return null
        return FloydModelFiles.modelFor(name)
    }

    @JvmStatic
    fun isActiveFor(id: Int): Boolean =
        if (gg.floyd.clickgui.FloydSettingsModelPreviews.editingBasePlayer(id)) false
        else if (FloydSelfPlayer.isSelf(id)) enabled else FloydSharedCosmetics.appearanceForEntity(id)?.model?.enabled == true

    @JvmStatic
    fun selectedModel(): String = FloydPlayerModelSelection.selectedName(model)

    @JvmStatic
    fun selectedModelFor(id: Int): String =
        if (FloydSelfPlayer.isSelf(id)) selectedModel()
        else FloydPlayerModelSelection.canonicalModelName(FloydSharedCosmetics.appearanceForEntity(id)?.model?.id)
            ?: FloydPlayerModelSelection.models.first()

    @JvmStatic
    fun selectedVanillaMobIdFor(id: Int): String? = FloydPlayerModelSelection.vanillaMobId(selectedModelFor(id))

    @JvmStatic
    fun isGeorgeFloydModel(): Boolean = selectedModel() == "George Floyd"

    @JvmStatic
    fun isJennyModel(): Boolean = selectedModel() == "Jenny"

    @JvmStatic
    fun shouldShowHeads(): Boolean = showHeads

    @JvmStatic
    fun shouldShowHeadsFor(id: Int): Boolean =
        if (FloydSelfPlayer.isSelf(id)) showHeads
        else FloydSharedCosmetics.appearanceForEntity(id)?.model?.showHeads ?: false

    @JvmStatic
    fun shouldHideHead(customModelActive: Boolean, hasWornHead: Boolean, showHeads: Boolean): Boolean =
        customModelActive && hasWornHead && !showHeads

    @JvmStatic
    fun shouldHideHeldItemFor(id: Int): Boolean =
        shouldHideHeldItem(isActiveFor(id), selectedModelFor(id))

    @JvmStatic
    fun shouldHideHeldItem(customModelActive: Boolean, selectedModel: String): Boolean =
        customModelActive && (selectedModel == "Tung Tung Sahur" || selectedModel == "Low Poly Tung")

    @JvmStatic
    fun shouldOffsetHeldItemFor(id: Int): Boolean =
        isActiveFor(id) && selectedModelFor(id) == "Low Poly Tung"

    @JvmStatic
    fun shouldUseLowPolyTungFirstPerson(): Boolean =
        mc.player?.id?.let(::shouldOffsetHeldItemFor) == true

    @JvmStatic
    fun usesBundledLayerFor(id: Int): Boolean = isActiveFor(id) && selectedVanillaMobIdFor(id) == null

    @JvmStatic
    fun state(): Map<String, Any?> = mapOf(
        "enabled" to enabled,
        "model" to selectedModel(),
        "modelFile" to selectedModelFile,
        "modelFileActive" to (customModelFor(mc.player?.id ?: -1) != null),
        "modelFileError" to FloydModelFiles.failureFor(selectedModelFile),
        "modelFilesAvailable" to FloydModelFiles.availableFiles().map { it.fileName },
        "vanillaMobId" to FloydPlayerModelSelection.vanillaMobId(selectedModel()),
        "vanillaMobRenderer" to VanillaMobPlayerModel.state(),
        "showHeads" to showHeads,
        "jennyJiggle" to (mc.player?.id?.let(JennyJiggleMotion::stateFor) ?: mapOf("x" to 0f, "y" to 0f, "z" to 0f)),
        "localOnly" to true
    )
}
