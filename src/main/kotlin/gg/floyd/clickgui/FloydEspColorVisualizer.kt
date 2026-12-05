@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package gg.floyd.clickgui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gg.floyd.FloydAddonsMod.mc
import org.polyfrost.oneconfig.api.config.v1.Property
import org.polyfrost.oneconfig.api.config.v1.Visualizer
import org.polyfrost.oneconfig.internal.ui.components.Text
import org.polyfrost.oneconfig.internal.ui.themes.LocalTheme

/** Inline picker keeps the actual native player preview beside the dragged controls. */
class FloydEspColorVisualizer(private val mob: Boolean = false) : Visualizer {
    companion object {
        private val areas = linkedMapOf<String, Map<String, Float>>()
        private var expanded = false
        private var animationFrames = 0
        private var animatedWidth = 220f
        fun state(): Map<String, Any?> = mapOf("expanded" to expanded, "areas" to areas.toMap(), "animationMillis" to 240, "animationFrames" to animationFrames, "animatedWidthDp" to animatedWidth)
    }

    @Composable override fun visualize(prop: Property<*>) {
        @Suppress("UNCHECKED_CAST") val colorProperty = prop as Property<Int>
        var open by remember(prop) { mutableStateOf(false) }
        val initial = remember(prop) { colorProperty.get() ?: -1 }
        val hsv = remember(prop) { java.awt.Color.RGBtoHSB(initial shr 16 and 255, initial shr 8 and 255, initial and 255, null) }
        var hue by remember(prop) { mutableFloatStateOf(hsv[0]) }
        var saturation by remember(prop) { mutableFloatStateOf(hsv[1]) }
        var brightness by remember(prop) { mutableFloatStateOf(hsv[2]) }
        var opacity by remember(prop) { mutableFloatStateOf((initial ushr 24) / 255f) }
        var argb by remember(prop) { mutableIntStateOf(initial) }
        fun publish() {
            argb = (java.awt.Color.HSBtoRGB(hue, saturation, brightness) and 0xFFFFFF) or ((opacity * 255f).toInt().coerceIn(0,255) shl 24)
            colorProperty.set(argb)
        }
        val theme = LocalTheme.current
        SideEffect { expanded = open }
        DisposableEffect(prop) { onDispose { expanded = false; areas.clear() } }
        val pickerWidth by animateDpAsState(if (open) 510.dp else 220.dp, tween(240))
        SideEffect {
            if (pickerWidth.value != animatedWidth && pickerWidth.value > 220f && pickerWidth.value < 510f) animationFrames++
            animatedWidth = pickerWidth.value
        }
        Column(Modifier.width(pickerWidth), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth().height(34.dp).background(theme.componentBackground, theme.sideBarNavigationEntryShape)
                .border(1.dp, theme.borderColor, theme.sideBarNavigationEntryShape)
                .onGloballyPositioned { val r=it.boundsInWindow(); areas["button"]=mapOf("x" to r.left,"y" to r.top,"w" to r.width,"h" to r.height) }
                .clickable { open = !open }.padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Box(Modifier.size(20.dp).background(Color(argb), RoundedCornerShape(5.dp)))
                Text("#%08X".format(argb), color=theme.textColor, fontSize=13.sp)
                Text(if(open) "▴" else "▾", color=theme.textColorSecondary, fontSize=14.sp)
            }
            AnimatedVisibility(open, enter=expandVertically(tween(240))+fadeIn(tween(180)),
                exit=shrinkVertically(tween(240))+fadeOut(tween(120))) {
            Row(Modifier.width(510.dp), horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                Column(Modifier.width(300.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("Color", color=theme.textColorSecondary, fontSize=12.sp)
                    Surface("sv", Modifier.fillMaxWidth().height(155.dp), { p -> saturation=p.x; brightness=1f-p.y; publish() }) {
                        drawRect(Color(java.awt.Color.HSBtoRGB(hue,1f,1f)))
                        drawRect(Brush.horizontalGradient(listOf(Color.White,Color.Transparent)))
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent,Color.Black)))
                        drawCircle(Color.White, 5f, Offset(saturation*size.width,(1f-brightness)*size.height), style=androidx.compose.ui.graphics.drawscope.Stroke(2f))
                    }
                    Text("Hue", color=theme.textColorSecondary, fontSize=12.sp)
                    Surface("hue", Modifier.fillMaxWidth().height(18.dp), { p -> hue=p.x; publish() }) {
                        drawRect(Brush.horizontalGradient((0..6).map { Color(java.awt.Color.HSBtoRGB(it/6f,1f,1f)) }))
                        drawLine(Color.White,Offset(hue*size.width,0f),Offset(hue*size.width,size.height),3f)
                    }
                    Text("Opacity", color=theme.textColorSecondary, fontSize=12.sp)
                    Surface("opacity", Modifier.fillMaxWidth().height(18.dp), { p -> opacity=p.x; publish() }) {
                        drawRect(Brush.horizontalGradient(listOf(Color.Transparent,Color(argb or (0xFF shl 24)))))
                        drawLine(Color.White,Offset(opacity*size.width,0f),Offset(opacity*size.width,size.height),3f)
                    }
                }
                Column(Modifier.width(180.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                    Text(if (mob) "Live mob preview" else "Live player preview", color=theme.textColorSecondary, fontSize=12.sp)
                    if (mc.level != null) {
                        if (mob) FloydMobEspModelPreview(Modifier.width(180.dp).height(250.dp))
                        else FloydEspModelPreview(Modifier.width(180.dp).height(250.dp))
                    }
                    else Text("Join a world to preview", color=theme.textColorSecondary, fontSize=12.sp)
                }
            }
        }
        }
    }

    @Composable private fun Surface(id:String, modifier:Modifier, change:(Offset)->Unit, draw:DrawScope.()->Unit) {
        val current by rememberUpdatedState(change)
        Canvas(modifier.clip(RoundedCornerShape(6.dp)).onGloballyPositioned { val r=it.boundsInWindow(); areas[id]=mapOf("x" to r.left,"y" to r.top,"w" to r.width,"h" to r.height) }
            .pointerInput(id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed=false)
                    fun update(p:Offset) { current(Offset((p.x/size.width).coerceIn(0f,1f),(p.y/size.height).coerceIn(0f,1f))) }
                    update(down.position); down.consume()
                    do {
                        val event=awaitPointerEvent(); val pointer=event.changes.firstOrNull { it.id==down.id } ?: break
                        update(pointer.position); pointer.consume()
                    } while(pointer.pressed)
                }
            }, onDraw=draw)
    }
}
