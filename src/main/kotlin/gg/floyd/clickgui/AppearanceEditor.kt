@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE", "UNCHECKED_CAST")
package gg.floyd.clickgui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gg.floyd.FloydAddonsMod.mc
import gg.floyd.clickgui.controls.*
import gg.floyd.features.impl.cosmetic.FloydChinaHat
import org.polyfrost.design.ui.internal.themes.LocalTheme
import org.polyfrost.design.ui.components.Switch


internal object AppearanceEditor {
    private val modules = setOf("Player Model", "Player Size", "China Hat", "Cone Hat", "Custom Cape", "Custom Skin")
    fun supports(name: String) = name in modules
    var module by mutableStateOf<String?>(null)
        private set
    var active by mutableStateOf(false)
        private set
    var returnRow = 0
    var returnOffset = 0
    var zoom by mutableFloatStateOf(1f)
    var showArmor by mutableStateOf(true)
    var spinning by mutableStateOf(true)
    private const val DEFAULT_ELEVATION = 20f
    private val homeYaw get() = if (module == "Custom Cape") 160f else -20f
    var yaw = 0f
    var elevation = DEFAULT_ELEVATION
    private var returning = false
    private var elapsed = 0f
    private var yawDelta = 0f
    private var elevationDelta = 0f

    fun beginGesture(): Boolean {
        val moving = spinning || returning
        spinning = false
        returning = false
        return moving
    }

    fun returnHome() {
        // Take the short arc even after dragging across the 360-degree seam.
        yawDelta = (yaw - homeYaw + 180f).mod(360f) - 180f
        elevationDelta = (elevation - DEFAULT_ELEVATION + 180f).mod(360f) - 180f
        elapsed = 0f
        returning = true
    }

    fun advance(seconds: Float) {
        if (returning) {
            elapsed += seconds
            val t = (elapsed / .4f).coerceAtMost(1f)
            val remaining = 1f - t * t * (3f - 2f * t)
            yaw = homeYaw + yawDelta * remaining
            elevation = DEFAULT_ELEVATION + elevationDelta * remaining
            if (t == 1f) {
                returning = false
                spinning = true
            }
        } else if (spinning) yaw = (yaw + seconds * 20f) % 360f
    }
    var progress = 0f
    fun open(name: String) {
        returnRow = FloydSettingsNavigation.firstVisibleRow
        returnOffset = FloydSettingsNavigation.scrollOffset
        module = name
        zoom = 1f
        yaw = homeYaw
        elevation = DEFAULT_ELEVATION
        returning = false
        spinning = true
        active = true
    }
    fun clearReturnPosition() { returnRow = 0; returnOffset = 0 }
    fun back() { active = false }
    fun reset() { active = false; module = null; clearReturnPosition() }
    fun state() = mapOf("module" to module.takeIf { active }, "showArmor" to showArmor, "yaw" to yaw, "returning" to returning, "spinning" to spinning, "progress" to progress)
}

@OptIn(org.polyfrost.design.ui.ExperimentalDesignUiApi::class)
@Composable
internal fun AppearanceStage(modifier: Modifier, progress: Float, module: String) {
    val theme = LocalTheme.current
    val editor = AppearanceEditor
    SideEffect { editor.progress = progress }
    DisposableEffect(Unit) { onDispose { editor.progress = 0f } }
    LaunchedEffect(module) {
        var last = withFrameNanos { it }
        while (true) withFrameNanos {
            editor.advance((it - last).coerceAtMost(100_000_000) / 1_000_000_000f)
            last = it
        }
    }
    Box(modifier.alpha(progress), contentAlignment = Alignment.Center) {
        if (mc.player == null) {
            Text("Join a world to preview your player", Modifier.background(theme.pageBackground, theme.buttonShape).padding(16.dp))
            return@Box
        }
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(
            FloydOneConfigTheme.accent.copy(alpha = .16f), Color.Transparent))))
        Box(Modifier.fillMaxWidth(.94f).fillMaxHeight(.82f).pointerInput(module) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val wasMoving = editor.beginGesture()
                val startYaw = editor.yaw
                val startElevation = editor.elevation
                var dragging = false
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    val delta = change.position - down.position
                    if (delta.getDistance() > viewConfiguration.touchSlop) dragging = true
                    if (dragging) {
                        editor.yaw = (startYaw - delta.x * 360f / size.width) % 360f
                        editor.elevation = (startElevation - delta.y * 360f / size.height) % 360f
                    }
                    change.consume()
                    if (!change.pressed) break
                }
                if (dragging) editor.returnHome() else editor.spinning = !wasMoving
            }
        }, contentAlignment = Alignment.Center) {
            if (progress > .05f) NativePreview("appearance", module, Modifier.fillMaxSize(progress))
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp)
            .background(theme.pageBackground, theme.buttonShape).padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(if (editor.spinning) "Click to pause   /   Drag to rotate" else "Click to resume   /   Drag to rotate")
            Spacer(Modifier.width(1.dp).height(20.dp).background(theme.borderColor))
            Text("Show armor")
            Switch(editor.showArmor, { editor.showArmor = it })
        }
    }
}

@Composable
internal fun AppearanceSettings(module: String, progress: Float) {
    val theme = LocalTheme.current
    val tree = FloydOneConfig.categoryTree("Cosmetic")
    val visible = visibleEntries(tree, false)
    val props = remember(module, visible) {
        val shown = visible.map { ((it as ConfigListEntry.Item).node as SettingNode.Leaf).prop }.toSet()
        buildCategories(tree).filter { it.getMetadata<String>("subcategory") == module &&
            (it in shown || module == "China Hat" && it.title?.matches(Regex("(Red|Green|Blue)( [12])?")) == true) }
    }
    Column(Modifier.fillMaxSize().padding(vertical = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Text("‹  Back", Modifier.clip(theme.buttonShape).background(theme.componentBackground)
                .clickable { AppearanceEditor.back() }.padding(horizontal = 16.dp, vertical = 9.dp),
                color = FloydOneConfigTheme.accent, fontSize = 16.sp)
            Text(module, fontSize = 23.sp)
            if (module == "Player Model") {
                Spacer(Modifier.weight(1f))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    ControlButton("-") { AppearanceEditor.zoom = (AppearanceEditor.zoom / 2f).coerceAtLeast(.125f) }
                    ControlButton("${(AppearanceEditor.zoom * 100).toInt()}%") { AppearanceEditor.zoom = 1f }
                    ControlButton("+") { AppearanceEditor.zoom = (AppearanceEditor.zoom * 2f).coerceAtMost(2f) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        val scroll = rememberScrollState()
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().elasticEdge(scroll).verticalScroll(scroll).padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (module == "Custom Cape") gg.floyd.features.impl.cosmetic.FloydCape.issue()?.let {
                    Text(it, color = FloydOneConfigTheme.accent)
                }
                if (module == "Cone Hat" && FloydChinaHat.enabled)
                    Text("China Hat takes priority in game. Turn it off to wear Cone Hat.", color = FloydOneConfigTheme.accent)
                props.forEachIndexed { index, prop -> key(prop) {
                    if (module == "China Hat" && prop.title in listOf("Red", "Red 1", "Red 2")) {
                        val mode = props.first { it.title == "Color mode" } as Property<Int>
                        val single = prop.title == "Red"
                        val name = if (single) "Single" else "Gradient"
                        val label = when (prop.title) {
                            "Red 1" -> "Gradient tip"
                            "Red 2" -> "Gradient brim"
                            else -> "Single color"
                        }
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(label, fontSize = 17.sp)
                            Text("Use $name", Modifier.clip(theme.buttonShape).background(theme.componentBackground).clickable {
                                mode.set(if (single) 2 else 1)
                                bumpResetEpoch(mode)
                            }.padding(horizontal = 12.dp, vertical = 8.dp), color = FloydOneConfigTheme.accent)
                        }
                    }
                    // Stagger the first screenful. Reversing the same progress folds cards back on Back.
                    val start = .4f + index.coerceAtMost(8) * .023f
                    val reveal = ((progress - start) / (1f - start)).coerceIn(0f, 1f)
                    Box(Modifier.fillMaxWidth().drawWithContent {
                        clipRect(left = size.width * (1f - reveal)) { this@drawWithContent.drawContent() }
                    }) {
                        ConfigListRow(ConfigListEntry.Item(SettingNode.Leaf(prop)))
                    }
                } }
            }
            VerticalScrollbar(rememberScrollbarAdapter(scroll), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 6.dp))
        }
    }
}
