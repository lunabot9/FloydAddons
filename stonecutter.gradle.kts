plugins {
    id("dev.kikugie.stonecutter")
}

stonecutter active "26.1.2"

stonecutter parameters {
    replacements.string(current.parsed >= "26.3") {
        replace("com.mojang.blaze3d.opengl.", "com.mojang.renderpearl.backend.opengl.")
        replace("com/mojang/blaze3d/opengl/", "com/mojang/renderpearl/backend/opengl/")
        replace("com.mojang.blaze3d.textures.", "com.mojang.renderpearl.api.textures.")
        replace("com/mojang/blaze3d/textures/", "com/mojang/renderpearl/api/textures/")
        replace("com.mojang.blaze3d.buffers.Gpu", "com.mojang.renderpearl.api.buffers.Gpu")
        replace("com/mojang/blaze3d/buffers/Gpu", "com/mojang/renderpearl/api/buffers/Gpu")
        replace("com.mojang.blaze3d.pipeline.RenderPipeline", "com.mojang.renderpearl.api.pipeline.RenderPipeline")
        replace("com/mojang/blaze3d/pipeline/RenderPipeline", "com/mojang/renderpearl/api/pipeline/RenderPipeline")
        replace("com.mojang.blaze3d.pipeline.BlendFunction", "com.mojang.renderpearl.api.pipeline.BlendFunction")
        replace("com.mojang.blaze3d.pipeline.ColorTargetState", "com.mojang.renderpearl.api.pipeline.ColorTargetState")
        replace("com.mojang.blaze3d.pipeline.DepthStencilState", "com.mojang.renderpearl.api.pipeline.DepthStencilState")
        replace("com.mojang.blaze3d.pipeline.BindGroupLayout", "com.mojang.renderpearl.api.pipeline.BindGroupLayout")
        replace("com.mojang.blaze3d.vertex.VertexFormat", "com.mojang.renderpearl.api.vertex.VertexFormat")
        replace("com.mojang.blaze3d.GpuFormat", "com.mojang.renderpearl.api.GpuFormat")
        replace("com.mojang.blaze3d.PrimitiveTopology", "com.mojang.renderpearl.api.pipeline.PrimitiveTopology")
        replace("com.mojang.blaze3d.platform.CompareOp", "com.mojang.renderpearl.api.pipeline.CompareOp")
        replace("com.mojang.blaze3d.shaders.UniformType", "com.mojang.renderpearl.api.pipeline.UniformType")
        replace("net.minecraft.client.renderer.DynamicUniformStorage", "gg.floyd.utils.render.DynamicUniformStorage")
        replace("net.minecraft.client.renderer.ItemInHandRenderer", "net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer")
        replace("ItemInHandRenderer.class", "FirstPersonHandsAndItemsRenderer.class")
        replace("Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V", "Lnet/minecraft/client/renderer/item/ItemStackRenderState;submit(Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;III)V")
        replace("state.attackTime", "state.swingAnimation")
        replace("\"getCurrentSwingDuration\"", "\"getModifiedSwingDuration\"")
        replace("\"renderLevel(Lnet/minecraft/client/DeltaTracker;)V\"", "\"renderLevel()V\"")
        replace("org.lwjgl.glfw.GLFW", "gg.floyd.utils.platform.GLFW")
        replace("InputConstants.Type.KEYSYM", "InputConstants.Type.KEYBOARD")
        replace("window.isFullscreen", "window.isExclusiveFullscreen")
        replace("window.toggleFullScreen()", "window.setFullscreen(!mc.window.isExclusiveFullscreen)")
        replace("net.minecraft.util.Util.getPlatform().openUri(url)", "org.lwjgl.sdl.SDLMisc.SDL_OpenURL(url.toString())")
        replace("OptionsScreen(parent, FloydAddonsMod.mc.options, false)", "OptionsScreen(parent, FloydAddonsMod.mc.options)")
        replace("MouseButtonInfo(button, modifiers)", "MouseButtonInfo(gg.floyd.utils.platform.MouseButtons.native(button), modifiers)")
    }
    replacements.regex(current.parsed >= "26.3") {
        replace("\\.mulPose\\(Axis\\.", ".rotate(Axis.", "(?!x)x", "\$0")
        replace("\\.mulPose\\(new Quaternionf\\(", ".rotate(new Quaternionf(", "(?!x)x", "\$0")
        replace("InputConstants\\.isKeyDown\\((?:mc\\.)?window, value\\)", "InputConstants.isKeyDown(value)", "(?!x)x", "\$0")
        replace("(?:com\\.mojang\\.blaze3d\\.systems\\.)?RenderSystem\\.outputColorTextureOverride", "gg.floyd.utils.render.RenderTargets.color", "(?!x)x", "\$0")
        replace("(?:com\\.mojang\\.blaze3d\\.systems\\.)?RenderSystem\\.outputDepthTextureOverride", "gg.floyd.utils.render.RenderTargets.depth", "(?!x)x", "\$0")
        replace("\\b([A-Za-z_][A-Za-z_0-9.]*)\\.button\\(\\)", "gg.floyd.utils.platform.MouseButtons.legacy($1.button())", "(?!x)x", "\$0")
    }
    replacements.string(current.parsed >= "26.2") {
        val pipeline = if (current.parsed >= "26.3") "com.mojang.renderpearl.api.pipeline" else "com.mojang.blaze3d.pipeline"
        val primitive = if (current.parsed >= "26.3") "$pipeline.PrimitiveTopology" else "com.mojang.blaze3d.PrimitiveTopology"
        val sampler0 = if (current.parsed >= "26.3") ".withUniform(\"Sampler0\", $pipeline.UniformType.COMBINED_IMAGE_SAMPLER)" else ".withSampler(\"Sampler0\")"
        val sampler2 = if (current.parsed >= "26.3") ".withUniform(\"Sampler2\", $pipeline.UniformType.COMBINED_IMAGE_SAMPLER)" else ".withSampler(\"Sampler2\")"
        replace(".setScreen(", ".gui.setScreen(")
        replace("\"renderArmWithItem\"", "\"submitArmWithItem\"")
        replace("\"renderFire\"", "\"submitFire\"")
        replace(".options.hideGui", ".gui.hud.isHidden()")
        replace(".gui.chat", ".gui.hud.getChat()")
        replace(".isSingleplayer", ".hasSingleplayerServer()")
        replace(".gameRenderer.lighting", ".gameRenderer.lighting()")
        replace(".gameRenderer.mainCamera", ".gameRenderer.mainCamera()")
        replace(".gameRenderer.renderBuffers", ".gameRenderer.renderBuffers()")
        replace(".gameRenderer.featureRenderDispatcher", ".gameRenderer.featureRenderDispatcher()")
        replace("com.mojang.blaze3d.textures.TextureFormat", "com.mojang.blaze3d.GpuFormat")
        replace("TextureFormat.RGBA8", "GpuFormat.RGBA8_UNORM")
        replace("TextureFormat.DEPTH32", "GpuFormat.D32_FLOAT")
        replace("RenderPipeline.builder(RenderPipelines.TEXT_SNIPPET, RenderPipelines.FOG_SNIPPET)", "RenderPipeline.builder(RenderPipelines.TEXT_SNIPPET)")
        replace("RenderPipeline.builder(RenderPipelines.GUI_TEXT_SNIPPET, RenderPipelines.FOG_SNIPPET)", "RenderPipeline.builder(RenderPipelines.GUI_TEXT_SNIPPET)")
        replace("RenderPipelines.FOG_SNIPPET", "RenderPipelines.MATRICES_FOG_SNIPPET")
        replace(".withSampler(\"Sampler0\")", ".withBindGroupLayout($pipeline.BindGroupLayout.builder()$sampler0.build())")
        replace(".withSampler(\"Sampler2\")", ".withBindGroupLayout($pipeline.BindGroupLayout.builder()$sampler2.build())")
        replace(".withVertexFormat(DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS)", ".withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR).withPrimitiveTopology($primitive.QUADS)")
        replace(".bufferSize(786432)", "/* buffer sizing is automatic in 26.2 */")
        replace(".withUniform(\"u\", UniformType.UNIFORM_BUFFER)", ".withBindGroupLayout($pipeline.BindGroupLayout.builder().withUniform(\"u\", UniformType.UNIFORM_BUFFER).build())")
    }

    replacements.regex(current.parsed >= "26.2") {
        replace("\\bMultiBufferSource\\.BufferSource\\b", "SubmitNodeCollector /* buffer-source */", "(?!x)x", "\$0")
        replace("\\bMultiBufferSource\\b(?!\\.BufferSource)", "SubmitNodeCollector", "(?!x)x", "\$0")
        replace("(?<!\\.)\\b(mc|client|minecraft)\\.screen\\b", "$1.gui.screen()", "(?<!\\.)\\b(mc|client|minecraft)\\.gui\\.screen\\(\\)", "$1.screen")
        replace("FloydAddonsMod\\.mc\\.screen\\b", "FloydAddonsMod.mc.gui.screen()", "FloydAddonsMod\\.mc\\.gui\\.screen\\(\\)", "FloydAddonsMod.mc.screen")
        replace("Minecraft\\.getInstance\\(\\)\\.screen\\b", "Minecraft.getInstance().gui.screen()", "Minecraft\\.getInstance\\(\\)\\.gui\\.screen\\(\\)", "Minecraft.getInstance().screen")
        replace("(?<!\\.)\\b(mc|client)\\.mainRenderTarget\\b", "$1.gameRenderer.mainRenderTarget()", "(?<!\\.)\\b(mc|client)\\.gameRenderer\\.mainRenderTarget\\(\\)", "$1.mainRenderTarget")
        replace("Minecraft\\.getInstance\\(\\)\\.mainRenderTarget\\b", "Minecraft.getInstance().gameRenderer.mainRenderTarget()", "Minecraft\\.getInstance\\(\\)\\.gameRenderer\\.mainRenderTarget\\(\\)", "Minecraft.getInstance().mainRenderTarget")
    }
}
