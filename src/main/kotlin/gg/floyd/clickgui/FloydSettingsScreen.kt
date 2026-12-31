@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")
@file:OptIn(ExperimentalDesignUiApi::class)
package gg.floyd.clickgui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import kotlin.math.pow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import gg.floyd.FloydAddonsMod.mc
import gg.floyd.features.ModuleManager
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.input.CharacterEvent
import net.minecraft.client.input.KeyEvent
import org.polyfrost.compose.minecraft.screen.ComposeScreen
import org.polyfrost.design.ui.ExperimentalDesignUiApi
import org.polyfrost.design.ui.components.Icon
import org.polyfrost.design.ui.components.IconButton
import org.polyfrost.design.ui.internal.components.RetainedVisibility
import org.polyfrost.design.ui.internal.themes.LocalTheme
import org.polyfrost.design.ui.theme.ProvidePolyTheme
import gg.floyd.clickgui.controls.trackTextInputFocus
import gg.floyd.clickgui.controls.LocalCloseRequest
import gg.floyd.clickgui.controls.Text

/** Dedicated scene: no native OneConfig navigation, preferences, HUD editor or sound lifecycle. */
class FloydSettingsScreen : ComposeScreen(RenderMode.CONTINUOUS) {
    companion object {
        private val rendering = ThreadLocal.withInitial { false }
        @JvmStatic fun isRenderingFloyd(): Boolean = rendering.get()
        // Compose can recompose controls outside extractRenderState after pointer input.
        @JvmStatic fun usesFloydAccent(): Boolean = rendering.get() || mc.screen is FloydSettingsScreen
        private inline fun <T> renderScope(block: () -> T): T {
            val previous = rendering.get()
            rendering.set(true)
            return try { block() } finally { rendering.set(previous) }
        }
    }
    private var openRevision by mutableIntStateOf(0)
    var openingProgress = 0f
        private set
    var openingAnimationFrames = 0
        private set
    var closingRequested by mutableStateOf(false)
        private set
    private var closingAtNanos = 0L
    private var openingKey: Int? = null
    fun prepareOpen(openingKey: Int? = null) {
        gg.floyd.clickgui.controls.FloydKeyCapture.cancelAll()
        AppearanceEditor.reset()
        this.openingKey = openingKey
        closingRequested = false
        closingAtNanos = 0L
        openRevision++
        openingProgress = 0f
    }
    private var snowSceneActive by mutableStateOf(false)
    private val snowClock = FloydSnowClock()
    private var snowfallTime by mutableDoubleStateOf(0.0)
    override val retainsScene: Boolean get() = true

    // Minecraft's backdrop blur is independent of OneConfig's global blur preference.
    override fun blurAlpha(): Float = openingProgress

    override fun mouseScrolled(x: Double, y: Double, scrollX: Double, scrollY: Double): Boolean {
        FloydOneConfig.recordSettingsScroll()
        return super.mouseScrolled(x, y, scrollX, scrollY)
    }

    override fun init() { snowSceneActive = mc.screen === this; FloydOneConfigTheme.sync(); renderScope { super.init() } }
    override fun onClose() {
        if (closingRequested) return
        closingAtNanos = System.nanoTime()
        closingRequested = true
    }
    override fun removed() { gg.floyd.clickgui.controls.FloydKeyCapture.cancelAll(); snowSceneActive = false; snowClock.pause(); FloydSnowfallDiagnostics.stop(); FloydSettingsModelPreviews.close(); ModuleManager.saveConfigurations(); super.removed() }
    // The retained scene may still focus a text field. GLFW sends a character callback after
    // the key callback that opened us, so consume that key's text/repeats until its release.
    override fun charTyped(event: CharacterEvent): Boolean =
        if (openingKey != null) true else super.charTyped(event)

    override fun keyPressed(event: KeyEvent): Boolean {
        if (gg.floyd.clickgui.controls.FloydKeyCapture.key(event.key)) return true
        if (event.key == openingKey) return true
        // Recover if focus changed before the opening key's release reached this screen.
        openingKey = null
        return super.keyPressed(event)
    }
    override fun keyReleased(event: KeyEvent): Boolean {
        if (event.key == openingKey) {
            openingKey = null
            return true
        }
        return super.keyReleased(event)
    }
    override fun mouseClicked(event: net.minecraft.client.input.MouseButtonEvent, doubled: Boolean): Boolean {
        if (gg.floyd.clickgui.controls.FloydKeyCapture.mouse(gg.floyd.utils.platform.MouseButtons.legacy(event.button()))) return true
        return super.mouseClicked(event, doubled)
    }

    override fun handleKeyPressed(key: Int, modifiers: Int): Boolean {
        if (key == com.mojang.blaze3d.platform.InputConstants.KEY_ESCAPE) {
            if (AppearanceEditor.active) AppearanceEditor.back()
            else if (FloydSettingsNavigation.themeEditorOpen) FloydSettingsNavigation.closeThemeEditor() else onClose()
            return true
        }
        return false
    }
    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        FloydOneConfigTheme.sync()
        if (snowSceneActive && !closingRequested && FloydOneConfigTheme.snowfallEnabled) {
            snowfallTime = snowClock.frame(System.nanoTime())
        } else {
            snowClock.pause()
            FloydSnowfallDiagnostics.stop()
        }
        if (closingRequested && System.nanoTime() - closingAtNanos >= 160_000_000L) {
            mc.setScreen(null)
            return
        }
        renderScope { super.extractRenderState(graphics, mouseX, mouseY, delta) }
    }

    @Composable
    override fun compose() {
        val density = LocalDensity.current
        val window = LocalWindowInfo.current.containerSize
        val scale = FloydSidebarLayout.shellScale(window.width, window.height, density.density)
        ProvidePolyTheme(FloydOneConfigTheme.theme) {
            val theme = LocalTheme.current
            CompositionLocalProvider(LocalDensity provides Density(density.density * scale, density.fontScale),
                LocalCloseRequest provides { onClose() }) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val animatedProgress by androidx.compose.animation.core.animateFloatAsState(
                        if (AppearanceEditor.active) 1f else 0f, tween(340))
                    val editor = AppearanceEditor.module
                    val progress = if (editor == null) 0f else animatedProgress
                    val w = with(LocalDensity.current) { window.width.toDp() }
                    val h = with(LocalDensity.current) { window.height.toDp() }
                    val rail = 510.dp
                    val inset = 18.dp
                    if (progress > 0f && editor != null) {
                        Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black.copy(alpha = .22f * progress)))
                        AppearanceStage(Modifier.align(Alignment.CenterStart).width(w - rail - inset)
                            .fillMaxHeight(), progress, editor)
                    }
                    val panel = Modifier.offset(x = ((w - rail) / 2 - inset) * progress)
                        .size(FloydSidebarLayout.SHELL_WIDTH.dp + (rail - FloydSidebarLayout.SHELL_WIDTH.dp) * progress, FloydSidebarLayout.SHELL_HEIGHT.dp + (h - inset * 2 - FloydSidebarLayout.SHELL_HEIGHT.dp) * progress)
                    RetainedVisibility(visible = !closingRequested, enter = tween(250, easing = Easing { progress ->
                        if (progress >= 1f) 1f else 1f - 2f.pow(-10f * progress)
                    }), exit = tween(160, easing = EaseOutCubic), openKey = openRevision, modifier = panel) { alpha ->
                        SideEffect {
                            if (openingProgress != alpha) openingAnimationFrames++
                            openingProgress = alpha
                        }
                        Box(Modifier.fillMaxSize().clip(theme.backgroundShape)
                            .background(theme.pageBackground).border(1.dp, theme.borderColor, theme.backgroundShape)) {
                            if (editor != null && progress >= .4f) {
                                Box(Modifier.align(Alignment.CenterEnd).width(rail).fillMaxHeight().alpha(((progress - .4f) / .6f).coerceIn(0f, 1f))) {
                                    CompositionLocalProvider(gg.floyd.clickgui.controls.LocalOptionWidth provides 215.dp) {
                                        AppearanceSettings(editor, progress)
                                    }
                                }
                            } else Row(Modifier.requiredSize(FloydSidebarLayout.SHELL_WIDTH.dp, FloydSidebarLayout.SHELL_HEIGHT.dp).graphicsLayer {
                                val fraction = (progress / .4f).coerceIn(0f, 1f)
                                this.alpha = 1f - fraction
                                scaleX = 1f - .25f * fraction
                                scaleY = 1f - .08f * fraction
                            }) {
                                FloydSidebar()
                                Column(Modifier.weight(1f).fillMaxHeight().padding(vertical = 19.dp),
                                    verticalArrangement = Arrangement.spacedBy(19.dp)) {
                                    FloydSettingsHeader()
                                    Box(Modifier.weight(1f).fillMaxWidth().clip(androidx.compose.ui.graphics.RectangleShape)) {
                                        FloydSettingsPanel()
                                    }
                                }
                            }
                            FloydSnowfall(FloydOneConfigTheme.snowfallEnabled, snowSceneActive,
                                theme.textColor, alpha, snowfallTime, Modifier.matchParentSize())
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FloydSettingsSearchField() {
    val theme = LocalTheme.current
    Row(Modifier.width(256.dp).height(32.dp).background(theme.chipBackground, theme.sideBarNavigationEntryShape)
        .border(1.dp, theme.borderColor, theme.sideBarNavigationEntryShape).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon("search", null, Modifier.size(14.dp), tint = theme.textColorSecondary)
        BasicTextField(value = FloydSettingsNavigation.searchQuery,
            onValueChange = { FloydSettingsNavigation.searchQuery = it }, singleLine = true,
            textStyle = TextStyle(color = theme.textColor, fontSize = 12.sp, fontFamily = theme.typography.family),
            cursorBrush = SolidColor(theme.textColor), modifier = Modifier.weight(1f).trackTextInputFocus(),
            decorationBox = { input ->
                Box { if (FloydSettingsNavigation.searchQuery.isEmpty()) Text("Search mods...", color = theme.textColorSecondary, fontSize = 12.sp); input() }
            })
        if (FloydSettingsNavigation.searchQuery.isNotEmpty()) {
            IconButton("close", "Clear search", { FloydSettingsNavigation.searchQuery = "" },
                frameSize = 22.dp, iconSize = 14.dp, tooltip = null)
        }
    }
}
