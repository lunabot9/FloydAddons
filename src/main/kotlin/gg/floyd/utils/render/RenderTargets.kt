package gg.floyd.utils.render

//? if >=26.3 {
/*import com.mojang.blaze3d.systems.RenderSystem
import com.mojang.renderpearl.api.textures.GpuTextureView
import gg.floyd.FloydAddonsMod.mc
import net.minecraft.client.renderer.SubmitNodeStorage
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher
import java.util.Optional
import java.util.OptionalDouble

/** Explicit render attachments replace RenderSystem's removed output overrides in 26.3. */
internal object RenderTargets {
    var color: GpuTextureView? = null
    var depth: GpuTextureView? = null
}

internal fun FeatureRenderDispatcher.renderAllFeatures(storage: SubmitNodeStorage) {
    prepareFrame(storage).use { frame ->
        val encoder = RenderSystem.getDevice().createCommandEncoder()
        encoder.createRenderPass({ "Floyd overlays" },
            checkNotNull(RenderTargets.color ?: mc.gameRenderer.mainRenderTarget().colorTextureView),
            Optional.empty(), RenderTargets.depth ?: mc.gameRenderer.mainRenderTarget().depthTextureView,
            OptionalDouble.empty()).use { pass ->
            RenderSystem.bindDefaultUniforms(pass)
            FeatureRenderDispatcher.renderAllFeatures(pass, frame)
        }
        encoder.submit()
    }
}
*///?}
