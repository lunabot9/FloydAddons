package gg.floyd.features.impl.cosmetic

import gg.floyd.clickgui.ClickGUI
import gg.floyd.clickgui.settings.Setting.Companion.withDependency
import gg.floyd.clickgui.settings.impl.BooleanSetting
import gg.floyd.clickgui.settings.impl.NumberSetting
import gg.floyd.clickgui.settings.impl.SelectorSetting
import gg.floyd.events.RenderEvent
import gg.floyd.events.core.on
import gg.floyd.features.Category
import gg.floyd.features.Module
import gg.floyd.features.impl.render.FloydXray
import gg.floyd.utils.Color
import gg.floyd.utils.render.ColoredTriangleData
import gg.floyd.utils.render.drawLine
import gg.floyd.utils.renderPos
import java.awt.Color as AwtColor
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Local and shared hats use the same deferred geometry pass. */
object FloydChinaHat : Module("China Hat", category = Category.COSMETIC,
    description = "Translucent rotating hat with rainbow, gradient, single, and theme colors.") {
    private val radius by NumberSetting("Radius", .7f, .5f, 1f, .01f, desc = "Hat brim radius.")
    private val height by NumberSetting("Height", .3f, .1f, .7f, .01f, desc = "Height above the brim.")
    private val firstPerson by BooleanSetting("Show in first person", false, desc = "Also renders the hat in first person.")
    private val rotation by NumberSetting("Rotation", 5f, 0f, 5f, .1f, desc = "Rotation speed in degrees per tick.")
    private val position by NumberSetting("Position", .1f, -.5f, .5f, .01f, desc = "Vertical offset above your head.")
    private val angles by NumberSetting("Angles", 8, 4, 90, 1, desc = "Number of sides around the brim.")
    private val shade by BooleanSetting("Shade", true, desc = "Smoothly blends the tip and brim colors.")
    private val colorMode by SelectorSetting("Color mode", "Rainbow", listOf("Rainbow", "Gradient", "Single", "Theme"), desc = "Hat color style.")
    private val red by NumberSetting("Red", 0, 0, 255, 1, desc = "Single color red.").withDependency { colorMode == 2 }
    private val green by NumberSetting("Green", 80, 0, 255, 1, desc = "Single color green.").withDependency { colorMode == 2 }
    private val blue by NumberSetting("Blue", 255, 0, 255, 1, desc = "Single color blue.").withDependency { colorMode == 2 }
    private val red1 by NumberSetting("Red 1", 255, 0, 255, 1, desc = "Tip red.").withDependency { colorMode == 1 }
    private val green1 by NumberSetting("Green 1", 0, 0, 255, 1, desc = "Tip green.").withDependency { colorMode == 1 }
    private val blue1 by NumberSetting("Blue 1", 255, 0, 255, 1, desc = "Tip blue.").withDependency { colorMode == 1 }
    private val red2 by NumberSetting("Red 2", 90, 0, 255, 1, desc = "Brim red.").withDependency { colorMode == 1 }
    private val green2 by NumberSetting("Green 2", 10, 0, 255, 1, desc = "Brim green.").withDependency { colorMode == 1 }
    private val blue2 by NumberSetting("Blue 2", 255, 0, 255, 1, desc = "Brim blue.").withDependency { colorMode == 1 }

    internal fun appearance() = SharedChinaHat(
        enabled, radius, height, position, rotation, angles.coerceIn(4, 90), firstPerson, shade, colorMode,
        AwtColor(red, green, blue).rgb and 0xffffff,
        AwtColor(red1, green1, blue1).rgb and 0xffffff,
        AwtColor(red2, green2, blue2).rgb and 0xffffff,
        if (colorMode == 3) ClickGUI.accent() and 0xffffff else 0xffffff
    )

    private fun SharedChinaHat.color(index: Int, tip: Boolean, alpha: Int): Int {
        val rgb = when (colorMode) {
            0 -> AwtColor.HSBtoRGB(index.toFloat() / angles, .65f, 1f)
            1 -> if (tip) this.tip else brim
            3 -> {
                val base = AwtColor(theme)
                val wave = 1f - .3f * (sin(index.toDouble() / angles * PI)).toFloat()
                AwtColor((base.red * wave).toInt(), (base.green * wave).toInt(), (base.blue * wave).toInt()).rgb
            }
            else -> AwtColor(single).let { if (tip) it.darker().darker() else it }.rgb
        }
        return (rgb and 0xFFFFFF) or (alpha shl 24)
    }

    private val rings = Array(91) { count ->
        lazy {
            DoubleArray((count + 1) * 2) { index ->
                val angle = (index / 2) * 2.0 * PI / count
                if (index % 2 == 0) cos(angle) else sin(angle)
            }
        }
    }

    private inline fun SharedChinaHat.faces(center: net.minecraft.world.phys.Vec3, yaw: Float,
        emit: (ColoredTriangleData, Int, Int) -> Unit) {
        val tip = center.add(0.0, height.toDouble(), 0.0)
        val ticks = (mc.player?.tickCount ?: 0) + mc.deltaTracker.getGameTimeDeltaPartialTick(false)
        val phase = Math.toRadians(ticks * rotation.toDouble() - 90.0 - yaw)
        // Share unit circles across local, preview and remote hats. Only the phase
        // changes each frame, so rotate with one sine/cosine pair per hat.
        val ring = rings[angles].value
        val x = cos(phase) * radius
        val z = sin(phase) * radius
        val first = center.add(x, 0.0, z)
        var prev = first
        var colorA = color(0, false, 77)
        val tipColor = if (shade) color(0, true, 204) else 0
        for (i in 1..angles) {
            val u = ring[i * 2]
            val v = ring[i * 2 + 1]
            val next = if (i == angles) first else center.add(u * x - v * z, 0.0, u * z + v * x)
            val colorB = color(i, false, 77)
            emit(ColoredTriangleData(tip, prev, next, if (shade) tipColor else colorA,
                colorA, if (shade) colorB else colorA),
                (colorA and 0xffffff) or Int.MIN_VALUE, (colorB and 0xffffff) or Int.MIN_VALUE)
            prev = next
            colorA = colorB
        }
    }

    @JvmStatic
    fun preview(stack: com.mojang.blaze3d.vertex.PoseStack, collector: net.minecraft.client.renderer.SubmitNodeCollector,
                bodyHeight: Float, yaw: Float) {
        val hat = appearance()
        collector.submitCustomGeometry(stack, gg.floyd.utils.render.CustomRenderType.CHINA_HAT) { pose, out ->
            fun vertex(v: net.minecraft.world.phys.Vec3, argb: Int, dy: Float = 0f) {
                out.addVertex(pose, v.x.toFloat(), v.y.toFloat() + dy, v.z.toFloat()).setColor(argb)
            }
            hat.faces(net.minecraft.world.phys.Vec3(0.0, bodyHeight.toDouble() + hat.position, 0.0), yaw) { tri, start, end ->
                vertex(tri.a, tri.ca); vertex(tri.b, tri.cb); vertex(tri.c, tri.cc); vertex(tri.a, tri.ca)
                vertex(tri.b, start); vertex(tri.c, end); vertex(tri.c, end, -.012f); vertex(tri.b, start, -.012f)
            }
        }
    }

    internal fun draw(event: RenderEvent.Extract, player: net.minecraft.world.entity.player.Player, hat: SharedChinaHat) {
        if (!hat.enabled || player.isInvisible || player.isSpectator) return
        val depth = !FloydXray.isActive()
        val center = player.renderPos.add(0.0, player.bbHeight.toDouble() + hat.position, 0.0)
        hat.faces(center, player.yBodyRot) { tri, start, end ->
            event.consumer.coloredTriangles.add(if (depth) tri else tri.copy(depth = false))
            event.drawLine(listOf(tri.b, tri.c), Color(start), Color(end), depth = depth, thickness = 2f)
        }
    }

    init {
        on<RenderEvent.Extract> {
            if (!enabled || (mc.options.cameraType.isFirstPerson && !firstPerson)) return@on
            draw(this, mc.player ?: return@on, appearance())
        }
    }
}
