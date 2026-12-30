package gg.floyd.utils.render

import net.minecraft.client.renderer.rendertype.LayeringTransform
//? if <26.3 {
import net.minecraft.client.renderer.rendertype.OutputTarget
//?}
import net.minecraft.client.renderer.rendertype.RenderSetup
import net.minecraft.client.renderer.rendertype.RenderType

object CustomRenderType {
    val CHINA_HAT: RenderType = RenderType.create("china-hat",
        RenderSetup.builder(CustomRenderPipelines.CHINA_HAT).sortOnUpload().createRenderSetup())
    val CHINA_HAT_XRAY: RenderType = RenderType.create("china-hat-xray",
        RenderSetup.builder(CustomRenderPipelines.CHINA_HAT_XRAY).sortOnUpload().createRenderSetup())


    //? if >=26.2 {
    /*val ROUNDED_FAN_ESP: RenderType = RenderType.create("rounded-fan-esp",
        RenderSetup.builder(CustomRenderPipelines.ROUNDED_FAN_ESP).createRenderSetup())
    *///?}

    // RenderTypes.LINES, RenderTypes.LINES_TRANSLUCENT || LINES_ESP, LINES_TRANSLUCENT_ESP

    val LINES_ESP: RenderType = RenderType.create(
        "lines-esp",
        RenderSetup.builder(CustomRenderPipelines.LINES_ESP)
            .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
            //? if <26.3 {
            .setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET)
            //?}
            .createRenderSetup()
    )

    val LINES_TRANSLUCENT_ESP: RenderType = RenderType.create(
        "lines-translucent-esp",
        RenderSetup.builder(CustomRenderPipelines.LINES_TRANSLUCENT_ESP)
            //? if <26.3 {
            .setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET)
            //?}
            .createRenderSetup()
    )

    // Antialiased no-depth ESP lines (tracers + wireframes) — smooth, soft-edged strokes.
    val LINES_AA_ESP: RenderType = RenderType.create(
        "lines-aa-esp",
        RenderSetup.builder(CustomRenderPipelines.LINES_AA_ESP)
            //? if <26.3 {
            .setOutputTarget(OutputTarget.ITEM_ENTITY_TARGET)
            //?}
            .createRenderSetup()
    )

    // RenderTypes.DEBUG_FILLED_BOX || QUADS_ESP

    val QUADS_ESP: RenderType = RenderType.create(
        "quads-esp",
        RenderSetup.builder(CustomRenderPipelines.QUADS_ESP)
            .sortOnUpload()
            .setLayeringTransform(LayeringTransform.VIEW_OFFSET_Z_LAYERING)
            .createRenderSetup()
    )
}
