@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
package gg.floyd.clickgui

import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gg.floyd.clickgui.controls.Text
import gg.floyd.clickgui.controls.ConfigListRow
import gg.floyd.clickgui.controls.ConfigListEntry
import gg.floyd.clickgui.controls.SettingNode
import org.polyfrost.design.ui.internal.themes.LocalTheme
import gg.floyd.clickgui.controls.Property
import gg.floyd.clickgui.controls.Visualizer
import gg.floyd.clickgui.controls.BooleanOptionData
import gg.floyd.clickgui.controls.BooleanOption
import gg.floyd.clickgui.controls.LocalOptionWidth

private data class ModuleExpansionControl(val activate:()->Unit,val appearance:Boolean,val rotation:Float,val placed:(androidx.compose.ui.geometry.Rect)->Unit)
private val LocalModuleExpansionControl=staticCompositionLocalOf<ModuleExpansionControl?> { null }

/** Uses the native switch binding inside the native full-width option card. */
object FloydModuleEnableVisualizer:Visualizer {
    @Composable override fun visualize(prop:Property<*>) {
        val control=LocalModuleExpansionControl.current
        val option=remember(prop) { BooleanOptionData(prop,BooleanOptionData.Style.Switch) }
        if(control==null) { BooleanOption(option);return }
        val optionWidth=LocalOptionWidth.current
        val color=LocalTheme.current.textColorSecondary
        Row(Modifier.width(optionWidth),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp,Alignment.End)) {
            if (control.appearance) {
                CompositionLocalProvider(LocalOptionWidth provides (optionWidth - 88.dp)) { BooleanOption(option) }
                Box(Modifier.onGloballyPositioned { control.placed(it.boundsInWindow()) }) {
                    gg.floyd.clickgui.controls.ControlButton("Open", primary = true, action = control.activate)
                }
                return@Row
            }
            CompositionLocalProvider(LocalOptionWidth provides (optionWidth-56.dp)) { BooleanOption(option) }
            Box(Modifier.size(48.dp, 40.dp).onGloballyPositioned { control.placed(it.boundsInWindow()) }
                .semantics { contentDescription="${if(control.rotation>90)"Collapse" else "Expand"} module settings" }
                .clickable(interactionSource=remember { MutableInteractionSource() },indication=null) {
                    control.activate()
                },contentAlignment=Alignment.Center) {
                Canvas(Modifier.size(20.dp).rotate(control.rotation)) {
                    drawLine(color,Offset(size.width*.2f,size.height*.35f),Offset(size.width*.5f,size.height*.65f),2.dp.toPx(),androidx.compose.ui.graphics.StrokeCap.Round)
                    drawLine(color,Offset(size.width*.5f,size.height*.65f),Offset(size.width*.8f,size.height*.35f),2.dp.toPx(),androidx.compose.ui.graphics.StrokeCap.Round)
                }
            }
        }
    }
}

internal data class FloydModuleSection(val name:String,val toggle:ConfigListEntry.Item?,val settings:List<ConfigListEntry.Item>)

internal fun moduleSections(entries:List<ConfigListEntry>):List<FloydModuleSection> =
    entries.filterIsInstance<ConfigListEntry.Item>().groupBy { entry ->
        val node=entry.node
        (if(node is SettingNode.Leaf)node.prop else (node as SettingNode.Accordion).tree).getMetadata<String>("subcategory") ?: "Settings"
    }.map { (name,rows) ->
        val prop=FloydOneConfig.moduleEnableProperty(name)
        val toggle=prop?.let { ConfigListEntry.Item(SettingNode.Leaf(it)) }
        FloydModuleSection(name,toggle,rows.filterNot { (it.node as? SettingNode.Leaf)?.prop===prop })
    }

/** Expansion is view state only; toggling a module never changes whether its settings are open. */
object FloydModuleExpansion {
    private val expanded=mutableStateMapOf<String,Boolean>()
    private val diagnostics=linkedMapOf<String,Map<String,Any?>>()
    private var animationFrames=0
    internal fun isExpanded(key:String,search:Boolean)=expanded[key] ?: search
    internal fun toggle(key:String,search:Boolean) { expanded[key]=!isExpanded(key,search) }
    internal fun record(key:String,value:Map<String,Any?>) {
        diagnostics[key]?.let { if(it["rotation"]!=value["rotation"])animationFrames++ }
        diagnostics[key]=value
    }
    internal fun remove(key:String) { diagnostics.remove(key) }
    fun state():Map<String,Any?> = mapOf("collapsedByDefault" to true,"animationMillis" to 220,"animationFrames" to animationFrames,"visible" to diagnostics.toMap())
}

@Composable internal fun FloydModuleSection(section:FloydModuleSection,search:Boolean,page:String) {
    val theme=LocalTheme.current
    if(section.toggle==null) {
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(section.name,color=theme.textColor,fontSize=20.sp)
            section.settings.forEach { ConfigListRow(it) }
        }
        return
    }
    val key="${if(search)"search:$page" else "category:$page"}:${section.name}"
    val appearance = AppearanceEditor.supports(section.name)
    val expandable = section.settings.isNotEmpty()
    val expanded=expandable && !appearance && FloydModuleExpansion.isExpanded(key,search)
    val rotation by animateFloatAsState(if(expanded)180f else 0f,tween(220))
    var bounds by remember(key) { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val arrowBounds=bounds
    DisposableEffect(key) { onDispose { FloydModuleExpansion.remove(key) } }
    SideEffect { FloydModuleExpansion.record(key,mapOf("name" to section.name,"expanded" to expanded,"rotation" to rotation,
        "openButton" to appearance,"settingsCount" to section.settings.size,"arrowX" to arrowBounds.center.x,"arrowY" to arrowBounds.center.y,
        "arrowWidth" to arrowBounds.width,"arrowBackground" to false,"fullWidthCard" to true)) }
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
        Text(section.name,color=theme.textColor,fontSize=20.sp)
        if (!appearance && !expandable) {
            ConfigListRow(section.toggle)
            return@Column
        }
        CompositionLocalProvider(LocalModuleExpansionControl provides ModuleExpansionControl({
            if (appearance) AppearanceEditor.open(section.name) else FloydModuleExpansion.toggle(key,search)
        }, appearance, rotation) { bounds=it }) {
            ConfigListRow(section.toggle)
        }
        AnimatedVisibility(expanded,enter=expandVertically(tween(220), expandFrom = Alignment.Top),exit=shrinkVertically(tween(220), shrinkTowards = Alignment.Top)) {
            Column(Modifier.fillMaxWidth().padding(start=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                section.settings.forEach { ConfigListRow(it) }
            }
        }
    }
}
