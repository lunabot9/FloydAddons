@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE", "UNCHECKED_CAST")
@file:OptIn(org.polyfrost.design.ui.ExperimentalDesignUiApi::class)
package gg.floyd.clickgui.controls

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.blur
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalFocusManager
import java.util.Locale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.mojang.blaze3d.platform.InputConstants
import org.polyfrost.design.ui.components.Switch
import org.polyfrost.design.ui.components.Slider
import org.polyfrost.design.ui.components.ColorSwatchButton
import org.polyfrost.design.ui.internal.themes.LocalTheme

val LocalOptionWidth = staticCompositionLocalOf { 300.dp }
val LocalCloseRequest = staticCompositionLocalOf<() -> Unit> { {} }
private val resets = mutableStateMapOf<Property<*>, Int>()
fun bumpResetEpoch(prop: Property<*>) { resets[prop] = (resets[prop] ?: 0) + 1 }

object SettingsControlDiagnostics {
    internal val visible = linkedMapOf<String, Map<String, Any?>>()
    fun state(): Map<String, Any?> = visible.toMap()
}

// Floyd has no global keybind listener to suppress while a text field has focus.
fun Modifier.trackTextInputFocus(): Modifier = this

@Composable
fun Text(text: String, modifier: Modifier = Modifier, color: Color = LocalTheme.current.textColor,
    fontSize: TextUnit = 14.sp, fontWeight: FontWeight? = null, lineHeight: TextUnit = TextUnit.Unspecified,
    maxLines: Int = Int.MAX_VALUE, overflow: TextOverflow = TextOverflow.Clip) {
    org.polyfrost.design.ui.components.Text(text, modifier, color, style = TextStyle(color = color, fontSize = fontSize,
        fontFamily = LocalTheme.current.typography.family, fontWeight = fontWeight, lineHeight = lineHeight),
        maxLines = maxLines, overflow = overflow)
}

interface Visualizer {
    @Composable fun visualize(prop: Property<*>)
    class SwitchVisualizer : Visualizer {
        @Composable override fun visualize(prop: Property<*>) = BooleanOption(BooleanOptionData(prop))
    }
    class TextVisualizer : Visualizer {
        @Composable override fun visualize(prop: Property<*>) = TextOption(TextOptionData(prop))
    }
    class SliderVisualizer : Visualizer {
        @Composable override fun visualize(prop: Property<*>) {
            val property = prop as Property<Number>
            var value by remember(prop, resets[prop]) { mutableFloatStateOf(property.get().toFloat()) }
            val min = prop.getMetadata<Number>("min")?.toFloat() ?: 0f
            val max = prop.getMetadata<Number>("max")?.toFloat() ?: 1f
            val formatter = prop.getMetadata<ValueFormatter>("formatter")
            val step = prop.getMetadata<Number>("step")?.toFloat() ?: 0f
            val theme = LocalTheme.current
            val focus = LocalFocusManager.current
            fun formatted(v: Float): String = formatter?.format(v) ?: if (property.get() is Int || property.get() is Long)
                v.toLong().toString() else String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
            var draft by remember(prop, resets[prop]) { mutableStateOf(formatted(value)) }
            var focused by remember(prop) { mutableStateOf(false) }
            val update: (Float) -> Unit = { property.set(it.coerceIn(min, max)); value = property.get().toFloat() }
            fun commit() {
                val parts = draft.split(':')
                val parsed = if (formatter != null && parts.size == 2) {
                    val minutes = parts[0].toIntOrNull()
                    val seconds = parts[1].toIntOrNull()
                    if (minutes != null && minutes >= 0 && seconds != null && seconds in 0..59)
                        minutes * 60f + seconds else null
                } else draft.toFloatOrNull()?.takeIf { it.isFinite() }
                parsed?.let(update)
                draft = formatted(value)
            }
            LaunchedEffect(value, focused) { if (!focused) draft = formatted(value) }
            Row(Modifier.width(LocalOptionWidth.current), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Slider(value, update, Modifier.weight(1f), range = min..max, step = step,
                    valueDescription = { formatted(it) }, sound = null)
                Row(Modifier.width(80.dp).heightIn(min = 30.dp).clip(theme.buttonShape)
                    .background(theme.componentBackground).border(1.dp, theme.borderColor, theme.buttonShape)
                    .padding(start = 9.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(draft, { draft = it }, singleLine = true,
                        textStyle = TextStyle(color = theme.textColor, fontSize = 13.sp, fontFamily = theme.typography.family),
                        cursorBrush = SolidColor(theme.textColor),
                        modifier = Modifier.weight(1f).onFocusChanged {
                            if (focused && !it.isFocused) commit()
                            focused = it.isFocused
                        }.onPreviewKeyEvent {
                            if (it.type == KeyEventType.KeyDown && it.key == Key.Enter) {
                                commit(); focus.clearFocus(); true
                            } else false
                        })
                    Column {
                        for (direction in listOf(1, -1)) Canvas(Modifier.size(14.dp).clickable {
                            update(value + (if (step > 0) step else 1f) * direction)
                            draft = formatted(value)
                        }) {
                            val y = if (direction > 0) .65f else .35f
                            drawLine(theme.textColorSecondary, Offset(size.width * .25f, size.height * y),
                                Offset(size.width * .5f, size.height * (1f - y)), 1.dp.toPx(), StrokeCap.Round)
                            drawLine(theme.textColorSecondary, Offset(size.width * .5f, size.height * (1f - y)),
                                Offset(size.width * .75f, size.height * y), 1.dp.toPx(), StrokeCap.Round)
                        }
                    }
                }
            }
        }
    }
    class DropdownVisualizer : Visualizer {
        @Composable override fun visualize(prop: Property<*>) {
            val property = prop as Property<Int>
            var selected by remember(prop, resets[prop]) { mutableIntStateOf(property.get()) }
            var expanded by remember(prop) { mutableStateOf(false) }
            val choices = prop.getMetadata<Array<String>>("options")?.toList().orEmpty()
            Column(Modifier.width(LocalOptionWidth.current), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                ControlButton(choices.getOrNull(selected) ?: "Select", dropdown = true) { expanded = !expanded }
                if (expanded && prop.id == "player_model_model") {
                    ModelSearch(choices, selected) { index ->
                        property.set(index)
                        selected = property.get()
                        expanded = false
                    }
                } else if (expanded) Popup(alignment = Alignment.TopEnd, onDismissRequest = { expanded = false }) {
                    val theme = LocalTheme.current
                    LazyColumn(Modifier.width(LocalOptionWidth.current).heightIn(max = 230.dp)
                        .clip(theme.buttonShape).background(theme.popupBackground)
                        .border(1.dp, theme.borderColor, theme.buttonShape).padding(4.dp)) {
                        itemsIndexed(choices) { index, label ->
                            Box(Modifier.fillMaxWidth().clip(theme.buttonShape)
                                .background(if (index == selected) theme.chipBackground else Color.Transparent)
                                .clickable { selected = index; property.set(index); expanded = false }
                                .padding(horizontal = 12.dp, vertical = 7.dp)) {
                                Text(label, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        }
    }
    class ColorVisualizer : Visualizer {
        @Composable override fun visualize(prop: Property<*>) {
            val property = prop as Property<Int>
            var color by remember(prop, resets[prop]) { mutableStateOf(Color(property.get())) }
            ColorSwatchButton(color, { color = it; property.set(it.toArgb()) }, Modifier.width(48.dp))
        }
    }
    class ButtonVisualizer : Visualizer {
        @Composable override fun visualize(prop: Property<*>) {
            ControlButton(prop.getMetadata<String>("text") ?: "Run", primary = true) { (prop.get() as Runnable).run() }
        }
    }
    class KeybindVisualizer : Visualizer {
        @Composable override fun visualize(prop: Property<*>) {
            val property = prop as Property<FloydKeybind>
            var bind by remember(prop, resets[prop]) { mutableStateOf(property.get()) }
            val capturing = FloydKeyCapture.owner === prop
            DisposableEffect(prop) { onDispose { FloydKeyCapture.cancel(prop) } }
            val label = when {
                capturing -> "Press a key or mouse button (Esc clears)"
                bind.mouseBtns?.isNotEmpty() == true -> "Mouse ${bind.mouseBtns!!.first() + 1}"
                bind.keyCodes?.isNotEmpty() == true -> InputConstants.Type.KEYSYM.getOrCreate(bind.keyCodes!!.first()).displayName.string
                else -> "Unbound"
            }
            ControlButton(label, keybind = true) { FloydKeyCapture.start(prop) { bind = it; property.set(it) } }
        }
    }
    // Searchable lists supply their FloydSearchableListVisualizer explicitly.
    class MultiSelectDropdownVisualizer : Visualizer {
        @Composable override fun visualize(prop: Property<*>) { Text("Choose entries using the list selector") }
    }
}

object FloydKeyCapture {
    var owner: Property<*>? by mutableStateOf(null)
        private set
    private var accept: ((FloydKeybind) -> Unit)? = null
    fun start(property: Property<*>, action: (FloydKeybind) -> Unit) { owner = property; accept = action }
    fun cancelAll() { owner = null; accept = null }
    fun cancel(property: Property<*>) { if (owner === property) { owner = null; accept = null } }
    private fun complete(bind: FloydKeybind): Boolean {
        val action = accept ?: return false
        owner = null; accept = null; action(bind); return true
    }
    fun key(key: Int) = complete(if (key == InputConstants.KEY_ESCAPE) FloydKeybind() else FloydKeybind(keyCodes = intArrayOf(key)))
    fun mouse(button: Int) = complete(FloydKeybind(mouseBtns = intArrayOf(button)))
}

@Composable
private fun ModelSearch(choices: List<String>, selected: Int, select: (Int) -> Unit) {
    val theme = LocalTheme.current
    val focus = remember { FocusRequester() }
    var query by remember { mutableStateOf("") }
    val matches by remember(choices) {
        derivedStateOf {
            val filter = query.trim().replace('_', ' ')
            choices.indices.filter { choices[it].contains(filter, ignoreCase = true) }
        }
    }
    BasicTextField(query, { query = it }, singleLine = true,
        textStyle = TextStyle(color = theme.textColor, fontSize = 14.sp, fontFamily = theme.typography.family),
        cursorBrush = SolidColor(theme.textColor),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && it.key == Key.Enter && matches.isNotEmpty()) {
                select(matches.first())
                true
            } else false
        }.background(theme.componentBackground, theme.buttonShape)
            .border(1.dp, theme.borderColor, theme.buttonShape).padding(10.dp),
        decorationBox = { input ->
            Box {
                if (query.isEmpty()) Text("Search models...", color = theme.textColorSecondary)
                input()
            }
        })
    LaunchedEffect(Unit) { focus.requestFocus() }
    if (matches.isEmpty()) Text("No matching models", color = theme.textColorSecondary)
    else key(query) {
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 215.dp)
            .clip(theme.buttonShape).background(theme.popupBackground).padding(4.dp)) {
            itemsIndexed(matches) { _, index ->
                Text(choices[index], Modifier.fillMaxWidth().clip(theme.buttonShape)
                    .background(if (index == selected) theme.chipBackground else Color.Transparent)
                    .clickable { select(index) }.padding(horizontal = 12.dp, vertical = 7.dp), fontSize = 13.sp)
            }
        }
    }
}

class BooleanOptionData(val prop: Property<*>, val style: Style = Style.Switch) { enum class Style { Switch } }
class TextOptionData(val prop: Property<*>)

@Composable fun BooleanOption(option: BooleanOptionData) {
    val prop = option.prop as Property<Boolean>
    var value by remember(prop, resets[prop]) { mutableStateOf(prop.get()) }
    Box(Modifier.width(LocalOptionWidth.current), contentAlignment = Alignment.CenterEnd) {
        val pulse = remember(prop) { Animatable(1f) }
        val scope = rememberCoroutineScope()
        Switch(value, { requested ->
            prop.set(requested)
            val actual = prop.get()
            if (value != actual) scope.launch {
                pulse.animateTo(1.075f, tween(65))
                pulse.animateTo(1f, tween(110))
            }
            value = actual
        }, modifier = Modifier.graphicsLayer {
            scaleX = pulse.value
            scaleY = pulse.value
        }.heightIn(min = 36.dp))
    }
}

@Composable fun TextOption(option: TextOptionData) {
    val prop = option.prop as Property<String>
    var value by remember(prop, resets[prop]) { mutableStateOf(prop.get()) }
    val theme = LocalTheme.current
    BasicTextField(value, { prop.set(it); value = prop.get() }, singleLine = true,
        textStyle = TextStyle(color = theme.textColor, fontSize = 14.sp, fontFamily = theme.typography.family),
        cursorBrush = SolidColor(theme.textColor), modifier = Modifier.width(LocalOptionWidth.current)
            .background(theme.modCardBackground, theme.sideBarNavigationEntryShape)
            .border(1.dp, theme.borderColor, theme.sideBarNavigationEntryShape).padding(horizontal = 12.dp, vertical = 7.dp))
}

@Composable internal fun ControlButton(label: String, dropdown: Boolean = false, primary: Boolean = false, keybind: Boolean = false, action: () -> Unit) {
    val theme = LocalTheme.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val background = if (primary) gg.floyd.clickgui.FloydOneConfigTheme.accent else theme.componentBackground
    val width = if (dropdown) Modifier.width(LocalOptionWidth.current) else Modifier.widthIn(max = LocalOptionWidth.current)
    Box(width.heightIn(min = 34.dp).widthIn(min = 34.dp).clip(theme.buttonShape)
        .background(if (hovered) background.copy(alpha = .75f) else background)
        .then(if (dropdown || keybind) Modifier.border(1.dp, theme.borderColor, theme.buttonShape) else Modifier)
        .clickable(interactionSource = interaction, indication = null, onClick = action)
        .padding(horizontal = if (primary) 16.dp else 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (keybind) Canvas(Modifier.size(16.dp, 12.dp)) {
                val color = theme.textColorSecondary
                drawRoundRect(color, cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                for (row in 0..1) for (col in 0..3) drawCircle(color, .6.dp.toPx(),
                    Offset(size.width * (.2f + col * .2f), size.height * (.3f + row * .23f)))
                drawLine(color, Offset(size.width * .3f, size.height * .8f), Offset(size.width * .7f, size.height * .8f), 1.dp.toPx())
            }
            Text(label, fontSize = 13.sp, color = if (primary) theme.accentTextColor else theme.textColor,
                modifier = if (dropdown) Modifier.fillMaxWidth().padding(end = 18.dp) else Modifier)
        }
        if (dropdown) Canvas(Modifier.align(Alignment.CenterEnd).size(10.dp)) {
            drawLine(theme.textColorSecondary, Offset(0f, size.height * .3f),
                Offset(size.width * .5f, size.height * .7f), 1.5.dp.toPx(), StrokeCap.Round)
            drawLine(theme.textColorSecondary, Offset(size.width * .5f, size.height * .7f),
                Offset(size.width, size.height * .3f), 1.5.dp.toPx(), StrokeCap.Round)
        }
    }
}

@Composable fun ConfigListRow(entry: ConfigListEntry) {
    val prop = (entry as? ConfigListEntry.Item)?.node.let { (it as? SettingNode.Leaf)?.prop } ?: return
    val theme = LocalTheme.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var resetMenuOpen by remember(prop) { mutableStateOf(false) }
    DisposableEffect(prop) { onDispose { SettingsControlDiagnostics.visible.remove(prop.id) } }
    val visualizer = remember(prop) {
        when (val configured = prop.getMetadata<Any>("visualizer")) {
            is Visualizer -> configured
            is Class<*> -> configured.getDeclaredConstructor().newInstance() as Visualizer
            else -> error("Missing control for ${prop.id}")
        }
    }
    Row(Modifier.fillMaxWidth().clip(theme.modCardShape).background(theme.modCardBackground, theme.modCardShape)
        .border(1.dp, Brush.verticalGradient(listOf(theme.borderColor, theme.borderColor.copy(alpha = 0f))), theme.modCardShape)
        .hoverable(interaction).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(prop.title.orEmpty(), fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (!prop.description.isNullOrBlank()) Text(prop.description, color = theme.textColorSecondary, fontSize = 13.sp)
        }
        val default = prop.getMetadata<Any>("default")
        if (default != null) {
            Box {
                val opacity by animateFloatAsState(if (hovered || resetMenuOpen) 1f else 0f, tween(90))
                val morph by animateFloatAsState(if (resetMenuOpen) 1f else 0f, tween(145))
                Canvas(Modifier.size(32.dp).alpha(opacity)
                    .semantics { contentDescription = "Actions for ${prop.title}" }
                    .clickable(enabled = hovered || resetMenuOpen) { resetMenuOpen = !resetMenuOpen }
                    .blur((1.5f * (1f - kotlin.math.abs(2f * morph - 1f))).dp)) {
                    val radius = 5.dp.toPx()
                    val delta = Offset(radius, radius)
                    val cross = theme.textColor.copy(alpha = morph)
                    drawLine(cross, center - delta, center + delta, 1.6.dp.toPx(), StrokeCap.Round)
                    drawLine(cross, center + Offset(-radius, radius), center + Offset(radius, -radius), 1.6.dp.toPx(), StrokeCap.Round)
                    for (i in -1..1) drawCircle(theme.textColorSecondary.copy(alpha = 1f - morph), 1.5.dp.toPx(),
                        Offset(size.width / 2, size.height / 2 + i * 5.dp.toPx()))
                }
            }
        }
        Box(Modifier.onGloballyPositioned {
            val bounds = it.boundsInWindow()
            SettingsControlDiagnostics.visible[prop.id] = mapOf("x" to bounds.center.x, "y" to bounds.center.y,
                "width" to bounds.width, "height" to bounds.height, "control" to visualizer.javaClass.simpleName,
                "compactActions" to true, "resetVisible" to (hovered || resetMenuOpen), "resetMenuOpen" to resetMenuOpen)
        }, contentAlignment = Alignment.CenterEnd) {
            if (resetMenuOpen && default != null) {
                Box(Modifier.width(LocalOptionWidth.current), contentAlignment = Alignment.CenterStart) {
                    ControlButton("Reset to default") {
                        resetMenuOpen = false
                        (prop as Property<Any>).set(default)
                        gg.floyd.clickgui.FloydOneConfig.refreshSettings()
                    }
                }
            } else key(resets[prop]) { visualizer.visualize(prop) }
        }
    }
}
