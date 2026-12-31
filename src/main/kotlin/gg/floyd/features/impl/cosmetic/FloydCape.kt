package gg.floyd.features.impl.cosmetic

import com.mojang.blaze3d.platform.NativeImage
import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.blaze3d.textures.FilterMode
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import gg.floyd.FloydAddonsMod
import gg.floyd.clickgui.settings.impl.ActionSetting
import gg.floyd.clickgui.settings.impl.BooleanSetting
import gg.floyd.clickgui.settings.impl.StringSetting
import gg.floyd.features.Category
import gg.floyd.features.Module
import gg.floyd.features.ModuleManager
import gg.floyd.utils.modMessage
import gg.floyd.utils.openDirectory
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import org.w3c.dom.NamedNodeMap
import org.w3c.dom.Node
import java.awt.image.BufferedImage
import javax.imageio.ImageIO
import javax.imageio.metadata.IIOMetadata
import java.nio.file.Path
import kotlin.io.path.inputStream

object FloydCape : Module(
    name = "Custom Cape",
    category = Category.COSMETIC,
    description = "Floyd cape rendering and selected cape asset.",
    toggled = false,
) {
    var selectedCape by StringSetting("Image", "", 512, desc = "Cape PNG or GIF file in config/floydaddons/images.")
    private val listCapes by ActionSetting("List Capes", desc = "Prints available cape PNG/GIF files in chat.") {
        val capes = availableCapes()
        modMessage(if (capes.isEmpty()) "No cape PNG/GIF files found." else "Available capes:\n${capes.joinToString("\n")}")
    }
    private val previousCape by ActionSetting("Previous Cape", desc = "Selects the previous available cape image.") {
        cycleCape(-1)
    }
    private val nextCape by ActionSetting("Next Cape", desc = "Selects the next available cape image.") {
        cycleCape(1)
    }
    private val openCapeFolder by ActionSetting("Open Cape Folder", desc = "Opens config/floydaddons/images.") {
        modMessage(if (openDirectory(capeDir)) "Opened cape folder." else "Could not open cape folder: $capeDir")
    }
    private val reloadCape by ActionSetting("Reload Cape", desc = "Reloads the selected cape texture.") {
        reload()
        ModuleManager.saveConfigurations()
        modMessage("Reloaded selected cape: $selectedCape")
    }

    private val capeDir: Path get() = CosmeticImages.dir
    private val builtinCape = Identifier.fromNamespaceAndPath(FloydAddonsMod.MOD_ID, "textures/cape/default_cape.png")
    // Alternate two slots so switching files cannot reuse the previous draw's texture binding.
    private val slots = listOf("cape/custom", "cape/custom_alt").map {
        Identifier.fromNamespaceAndPath(FloydAddonsMod.MOD_ID, it)
    }
    private var slot = 1
    private val dynamicCape get() = slots[slot]
    private var previousGif: GifTexture? = null
    private var loadIssue by androidx.compose.runtime.mutableStateOf<String?>(null)
    internal fun issue() = loadIssue
    private val resolution = SelectionResolutionCache<LoadedCape>()
    private val fallback = LoadedCape(builtinCape, CapeAspect.FALLBACK, null)

    @JvmStatic
    fun isActive(): Boolean = enabled

    @JvmStatic
    fun isActiveFor(id: Int): Boolean = isActive() && FloydSelfPlayer.isSelf(id)

    @JvmStatic
    fun isSharedActiveFor(id: Int): Boolean =
        if (FloydSelfPlayer.isSelf(id)) isActive()
        else FloydSharedCosmetics.appearanceForEntity(id)?.cape?.enabled == true

    @JvmStatic
    fun textureFor(id: Int): Identifier =
        if (FloydSelfPlayer.isSelf(id)) texture() else remote(id)?.let {
            it.gif?.tick()
            it.texture
        } ?: builtinCape

    @JvmStatic
    fun aspectRatioFor(id: Int): Float =
        if (FloydSelfPlayer.isSelf(id)) aspectRatio() else remote(id)?.aspect ?: CapeAspect.FALLBACK

    @JvmStatic
    fun texture(): Identifier {
        val loaded = current()
        loaded.gif?.tick()
        return loaded.texture
    }

    @JvmStatic
    fun aspectRatio(): Float = current().aspect

    @JvmStatic
    fun state(): Map<String, Any?> {
        val loaded = current()
        return mapOf(
            "enabled" to enabled,
            "active" to isActive(),
            "selectedCape" to selectedCape,
            "loadIssue" to loadIssue,
            "loadedFile" to loaded.source,
            "availableCapes" to availableCapes(),
            "texture" to loaded.texture.toString(),
            "loadedType" to if (loaded.gif != null) "gif" else "image",
            "aspect" to loaded.aspect,
            "gif" to loaded.gif?.state()
        )
    }

    /**
     * What the saved selection displays. The outcome is cached per selection, including a failed one (an unreadable
     * file shows the built-in cape at [CapeAspect.FALLBACK]), so a broken file is opened once until the selection
     * changes or Reload clears the cache. The saved selection itself is never rewritten here.
     */
    private fun current(): LoadedCape = resolution.get(selectedCape, fallback) { load(selectedCape) }

    private fun load(selected: String): LoadedCape {
        previousGif?.close()
        previousGif = null
        slot = 1 - slot
        return try {
            val files = availableCapes()
            val match = CapeSource.match(selected, files)
            loadIssue = if (selected.isNotBlank() && match == null) "Cape not found. Check the name and reload." else null
            val loaded = CapeSource.show(selected, files, ::loadFile) { show(readBundledImage()) }
            loaded.source = match ?: files.firstOrNull()
            previousGif = loaded.gif
            loaded
        } catch (failure: Exception) {
            loadIssue = "Could not load this cape. Check the image and reload."
            FloydAddonsMod.logger.warn("Could not load selected cape", failure)
            fallback
        }
    }

    private fun loadFile(name: String): LoadedCape {
        val path = capeDir.resolve(name)
        if (name.lowercase().endsWith(".gif")) {
            val gif = checkNotNull(readGif(path)) { "Unreadable GIF" }
            return LoadedCape(dynamicCape, gif.aspect, gif)
        }
        val image = try {
            path.inputStream().use(NativeImage::read)
        } catch (failure: java.io.IOException) {
            val decoded = path.inputStream().use { ImageIO.read(it) } ?: throw failure
            NativeImage(decoded.width, decoded.height, false).also { rgba ->
                for (y in 0 until decoded.height) for (x in 0 until decoded.width)
                    rgba.setPixel(x, y, decoded.getRGB(x, y))
            }
        }
        return show(image)
    }

    private fun show(image: NativeImage): LoadedCape {
        FloydAddonsMod.mc.textureManager.register(dynamicCape, LinearCapeTexture({ "floydaddons_cape" }, image))
        return LoadedCape(dynamicCape, CapeAspect.of(image.width, image.height), null, image)
    }

    private fun readBundledImage(): NativeImage =
        FloydAddonsMod.mc.resourceManager.getResource(builtinCape).orElseThrow().open().use(NativeImage::read)

    private class LoadedCape(val texture: Identifier, val aspect: Float, val gif: GifTexture?, val image: NativeImage? = null) {
        var source: String? = null
        val pixels by lazy {
            gif?.encode() ?: image?.let {
                CapePixels.encode(it.width, it.height, intArrayOf(100)) { _, x, y -> it.getPixel(x, y) }
            }
        }
    }

    internal fun sharePixels(): String? {
        if (!enabled || selectedCape.isBlank()) return null
        // Missing selections can display a local fallback. Never publish a different file.
        val file = CapeSource.match(selectedCape, availableCapes()) ?: return null
        if (java.nio.file.Files.isSymbolicLink(capeDir.resolve(file))) return null
        val loaded = current()
        return if (loadIssue == null && loaded.source == file) loaded.pixels else null
    }

    private val shared = linkedMapOf<String, LoadedCape>()
    private fun remote(entity: Int): LoadedCape? {
        val cape = FloydSharedCosmetics.appearanceForEntity(entity)?.cape ?: return null
        if (!cape.enabled || cape.id == "default") return null
        shared[cape.id]?.let { return it }
        val uuid = mc.level?.getEntity(entity)?.uuid ?: return null
        FloydSharedCosmetics.requestCape(uuid, cape.id)
        return null
    }

    internal fun installShared(id: String, data: CapePixels.Frames) {
        if (id in shared || shared.size >= 32) return
        val key = Identifier.fromNamespaceAndPath(FloydAddonsMod.MOD_ID, "cape/shared/$id")
        val frames = data.pixels.map { pixels ->
            NativeImage(data.width, data.height, false).also { image ->
                pixels.forEachIndexed { i, argb -> image.setPixel(i % data.width, i / data.width, argb) }
            }
        }
        val working = NativeImage(data.width, data.height, false)
        working.copyFrom(frames.first())
        val texture = LinearCapeTexture({ "floydaddons_shared_cape" }, working)
        mc.textureManager.register(key, texture)
        val aspect = CapeAspect.of(data.width, data.height)
        shared[id] = LoadedCape(key, aspect, GifTexture(texture, frames, data.delays, aspect))
    }

    internal fun retainShared(ids: Set<String>) {
        for (id in shared.keys.toList()) {
            if (id in ids) continue
            val old = shared.remove(id) ?: continue
            mc.textureManager.release(old.texture)
            old.gif?.close()
        }
    }

    internal fun sharedCount() = shared.size

    @JvmStatic
    fun reload() {
        resolution.reload()
    }

    fun availableCapeFiles(): List<String> = availableCapes()

    fun selectCape(name: String): Boolean {
        val cape = CapeSource.match(name, availableCapes()) ?: return false
        selectedCape = cape
        reload()
        ModuleManager.saveConfigurations()
        modMessage("Selected cape: $selectedCape")
        return true
    }

    fun cycleCapeFile(direction: Int): Boolean {
        val capes = availableCapes()
        if (capes.isEmpty()) {
            modMessage("No cape PNG/GIF files found.")
            return false
        }
        val current = capes.indexOf(CapeSource.match(selectedCape, capes)).coerceAtLeast(0)
        return selectCape(capes[(current + direction).floorMod(capes.size)])
    }

    private fun cycleCape(direction: Int) {
        cycleCapeFile(direction)
    }

    private fun ensureExternalDir() {
        CosmeticImages.ensureSeeded()
    }

    private fun availableCapes(): List<String> {
        ensureExternalDir()
        return CapeSource.files(capeDir)
    }

    private fun Int.floorMod(modulus: Int): Int = ((this % modulus) + modulus) % modulus

    private fun readGif(path: Path): GifTexture? {
        path.inputStream().use { input ->
            ImageIO.createImageInputStream(input).use { imageStream ->
                if (imageStream == null) return null
                val reader = ImageIO.getImageReadersByFormatName("gif").asSequence().firstOrNull() ?: return null
                try {
                    reader.input = imageStream
                    val frameCount = reader.getNumImages(true)
                    if (frameCount <= 0) return null

                    val canvasWidth = reader.getWidth(0)
                    val canvasHeight = reader.getHeight(0)
                    val composite = NativeImage(canvasWidth, canvasHeight, false)
                    val frames = mutableListOf<NativeImage>()
                    val delays = mutableListOf<Int>()

                    for (index in 0 until frameCount) {
                        val metadata = reader.getImageMetadata(index)
                        val raw = reader.read(index) ?: continue
                        val frameX = metadata.intAttribute("imageLeftPosition", 0)
                        val frameY = metadata.intAttribute("imageTopPosition", 0)
                        val disposal = metadata.disposalMethod()
                        val before = if (disposal == "restoreToPrevious") NativeImage(canvasWidth, canvasHeight, false).also { it.copyFrom(composite) } else null

                        composite.drawFrame(raw, frameX, frameY, canvasWidth, canvasHeight)
                        frames.add(NativeImage(canvasWidth, canvasHeight, false).also { it.copyFrom(composite) })
                        delays.add(metadata.delayMs())

                        if (disposal == "restoreToBackgroundColor") {
                            composite.fillRect(frameX, frameY, raw.width, raw.height, 0)
                        } else if (before != null) {
                            composite.copyFrom(before)
                            before.close()
                        }
                    }

                    composite.close()
                    if (frames.isEmpty()) return null

                    val working = NativeImage(canvasWidth, canvasHeight, false)
                    working.copyFrom(frames.first())
                    val texture = LinearCapeTexture({ "floydaddons_cape_gif" }, working)
                    FloydAddonsMod.mc.textureManager.register(dynamicCape, texture)
                    return GifTexture(texture, frames, delays.toIntArray(), canvasWidth.toFloat() / canvasHeight.toFloat())
                } finally {
                    reader.dispose()
                }
            }
        }
    }

    private fun NativeImage.drawFrame(raw: BufferedImage, frameX: Int, frameY: Int, canvasWidth: Int, canvasHeight: Int) {
        for (y in 0 until raw.height) {
            val destY = frameY + y
            if (destY !in 0 until canvasHeight) continue
            for (x in 0 until raw.width) {
                val destX = canvasWidth - 1 - (frameX + x)
                if (destX !in 0 until canvasWidth) continue
                val argb = raw.getRGB(x, y)
                if ((argb ushr 24) == 0) continue
                setPixel(destX, destY, argb)
            }
        }
    }

    private fun IIOMetadata.delayMs(): Int {
        val delay = graphicControlAttribute("delayTime")?.toIntOrNull()?.times(10)
        return delay?.takeIf { it > 0 } ?: 100
    }

    private fun IIOMetadata.disposalMethod(): String =
        graphicControlAttribute("disposalMethod") ?: "none"

    private fun IIOMetadata.intAttribute(name: String, defaultValue: Int): Int =
        treeNode("ImageDescriptor")?.attributes?.named(name)?.nodeValue?.toIntOrNull() ?: defaultValue

    private fun IIOMetadata.graphicControlAttribute(name: String): String? =
        treeNode("GraphicControlExtension")?.attributes?.named(name)?.nodeValue

    private fun IIOMetadata.treeNode(name: String): Node? {
        val format = nativeMetadataFormatName ?: return null
        return getAsTree(format).findNode(name)
    }

    private fun Node.findNode(name: String): Node? {
        if (nodeName == name) return this
        var child = firstChild
        while (child != null) {
            val found = child.findNode(name)
            if (found != null) return found
            child = child.nextSibling
        }
        return null
    }

    private fun NamedNodeMap.named(name: String): Node? = getNamedItem(name)

    private class GifTexture(
        private val texture: DynamicTexture,
        private val frames: List<NativeImage>,
        private val delaysMs: IntArray,
        val aspect: Float
    ) {
        private var frameIndex = 0
        private var lastSwitchMs = System.currentTimeMillis()

        fun encode() = CapePixels.encode(frames.first().width, frames.first().height, delaysMs) { i, x, y ->
            frames[i].getPixel(x, y)
        }

        fun close() = frames.forEach { it.close() }

        fun tick() {
            if (frames.size <= 1) return
            val delay = delaysMs.getOrElse(frameIndex) { 100 }.takeIf { it > 0 } ?: 100
            val now = System.currentTimeMillis()
            if (now - lastSwitchMs < delay) return
            frameIndex = (frameIndex + 1) % frames.size
            texture.pixels?.copyFrom(frames[frameIndex])
            texture.upload()
            lastSwitchMs = now
        }

        fun state(): Map<String, Any?> = mapOf(
            "frameCount" to frames.size,
            "frameIndex" to frameIndex,
            "currentDelayMs" to delaysMs.getOrElse(frameIndex) { 100 },
            "aspect" to aspect
        )
    }

    private class LinearCapeTexture(label: () -> String, image: NativeImage) : DynamicTexture(label, image) {
        init {
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR)
        }
    }
}
