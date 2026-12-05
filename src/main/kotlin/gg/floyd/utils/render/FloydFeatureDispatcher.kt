package gg.floyd.utils.render

//? if >=26.2 {
/*import gg.floyd.FloydAddonsMod.mc
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher

/** Immediate overlays must not re-enter the world's still-open PreparedFrame in 26.2. */
internal object FloydFeatureDispatcher {
    private var dispatcher: FeatureRenderDispatcher? = null
    private var buffers: net.minecraft.client.renderer.RenderBuffers? = null
    private var font: Font? = null

    init {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register {
            dispatcher?.close()
            buffers?.close()
            buffers = null
            dispatcher = null
            font = null
        }
    }

    fun get(): FeatureRenderDispatcher {
        if (font !== mc.font) {
            dispatcher?.close()
            buffers?.close()
            val ownBuffers = net.minecraft.client.renderer.RenderBuffers(0)
            buffers = ownBuffers
            dispatcher = FeatureRenderDispatcher(ownBuffers, mc.modelManager,
                mc.atlasManager, mc.font, mc.gameRenderer.gameRenderState())
            font = mc.font
        }
        return checkNotNull(dispatcher)
    }

    fun endFrame() { buffers?.endFrame() }
}
*///?}
