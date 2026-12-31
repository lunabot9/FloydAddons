@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, org.polyfrost.design.ui.ExperimentalDesignUiApi::class)
@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package gg.floyd.clickgui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.layout.LazyLayoutCacheWindow
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import gg.floyd.clickgui.controls.ConfigListEntry
import gg.floyd.clickgui.controls.SettingNode
import gg.floyd.clickgui.controls.flattenEntries
import gg.floyd.clickgui.controls.Property
import gg.floyd.clickgui.controls.Tree
import java.util.function.Consumer
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import gg.floyd.Branding
import gg.floyd.clickgui.controls.Text
import gg.floyd.features.ModuleManager
import org.polyfrost.design.ui.components.IconButton
import gg.floyd.clickgui.controls.LocalCloseRequest
import gg.floyd.clickgui.controls.ConfigListRow
import gg.floyd.clickgui.controls.buildCategories
import gg.floyd.clickgui.controls.flattenSearchEntries
import gg.floyd.clickgui.controls.filterHiddenNodes
import gg.floyd.clickgui.FloydOneConfigTheme.accent as Accent
import org.polyfrost.design.ui.internal.themes.LocalTheme

object FloydSettingsNavigation {
    /** Sidebar entries: every category that lists a module, in [Category] declaration order. */
    val categories: List<String> by lazy { ModuleManager.activeCategories().map { it.name } }
    var searchQuery by mutableStateOf("")
    var selectedCategory by mutableStateOf("Render")
        private set
    var themeEditorOpen by mutableStateOf(false)
        private set
    fun openThemeEditor() { themeEditorOpen = true; searchQuery = "" }
    fun closeThemeEditor() { themeEditorOpen = false; searchQuery = "" }
    var highlightOffsetDp = 0f
        private set
    var firstVisibleRow = 0
        private set
    var scrollOffset = 0
        private set
    fun recordScrollPosition(row: Int, offset: Int) { firstVisibleRow = row; scrollOffset = offset }
    var highlightAnimationFrames = 0
        private set
    var highlightTargetDp = 0f
    var themeButtonOffsetDp = 0f
    /** How far the sidebar's category list is scrolled, and can be, in dp. */
    var categoryScrollDp = 0f
    var categoryMaxScrollDp = 0f
    var presetHighlightOffsetDp = 0f
        private set
    var presetHighlightAnimationFrames = 0
        private set
    fun recordPresetHighlightPosition(value: Float) {
        if (value != presetHighlightOffsetDp) presetHighlightAnimationFrames++
        presetHighlightOffsetDp = value
    }

    fun recordHighlightPosition(value: Float) {
        if (value != highlightOffsetDp) highlightAnimationFrames++
        highlightOffsetDp = value
    }

    fun select(category: String) {
        require(category in categories)
        selectedCategory = category
        themeEditorOpen = false
        FloydSettingsNavigation.searchQuery = ""
    }
}

@Composable
fun FloydSettingsHeader() {
    val close = LocalCloseRequest.current
    Row(Modifier.fillMaxWidth().height(36.dp).padding(horizontal = 26.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(26.dp)) {
        if (FloydSettingsNavigation.themeEditorOpen) {
            Text("‹ Back", color = LocalTheme.current.textColorSecondary, fontSize = 14.sp,
                modifier = Modifier.clip(LocalTheme.current.buttonShape).clickable { FloydSettingsNavigation.closeThemeEditor() }
                    .pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 8.dp, vertical = 6.dp))
        }
        Text(if (FloydSettingsNavigation.themeEditorOpen) "Theme Editor" else if (FloydSettingsNavigation.searchQuery.isBlank()) FloydSettingsNavigation.selectedCategory else "Search results", color = LocalTheme.current.textColor,
            fontSize = 24.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        if (!FloydSettingsNavigation.themeEditorOpen) FloydSettingsSearchField()
        IconButton("close", "Close", { close() })
    }
}

/** Floyd owns navigation; the settings remain the native controls backed by Floyd's config. */
@Composable
fun FloydSidebar() {
    val theme = LocalTheme.current
    val divider = FloydOneConfigTheme.divider
    val density = LocalDensity.current.density
    val px = remember(density) { FloydSidebarLayout.Pixels(density) }
    val categories = FloydSettingsNavigation.categories
    val selectedIndex = categories.indexOf(FloydSettingsNavigation.selectedCategory)
    val editorOpen = FloydSettingsNavigation.themeEditorOpen
    val categoryScroll = rememberScrollState()
    val scroll = categoryScroll.value
    // Keep the selected category whole in view, e.g. when the screen reopens on a lower category.
    LaunchedEffect(selectedIndex, editorOpen, px) {
        if (editorOpen || selectedIndex < 0) return@LaunchedEffect
        val wanted = px.revealScroll(selectedIndex, categoryScroll.value, categories.size)
        if (wanted != categoryScroll.value) categoryScroll.animateScrollTo(wanted)
    }
    // Whole pixels, added up as Compose lays the rows out, so the highlight sits exactly on its row.
    val target = (if (editorOpen) px.themeEditorTop else px.categoryHighlightTop(selectedIndex, scroll)).toFloat()
    val currentTarget by rememberUpdatedState(target)
    val highlight = remember { Animatable(target) }
    // A new destination slides the highlight there; scrolling the list carries it with its row at once.
    LaunchedEffect(editorOpen, selectedIndex) {
        highlight.animateTo(currentTarget, tween(140, easing = FastOutSlowInEasing))
        highlight.snapTo(currentTarget)
    }
    LaunchedEffect(scroll, px) { if (!highlight.isRunning) highlight.snapTo(currentTarget) }
    val selectionTop = highlight.value.roundToInt()
    SideEffect {
        FloydSettingsNavigation.recordHighlightPosition(selectionTop / density)
        FloydSettingsNavigation.highlightTargetDp = target / density
        FloydSettingsNavigation.themeButtonOffsetDp = px.themeEditorTop / density
        FloydSettingsNavigation.categoryScrollDp = scroll / density
        FloydSettingsNavigation.categoryMaxScrollDp = px.maxScroll(categories.size) / density
    }
    val band = px.highlightBand(editorOpen)
    Box(
        Modifier.fillMaxHeight().width(264.dp)
            .background(theme.sidebarBackground)
            .drawWithContent {
                drawContent()
                drawLine(divider,
                    Offset(size.width - 0.5.dp.toPx(), 0f),
                    Offset(size.width - 0.5.dp.toPx(), size.height),
                    strokeWidth = 1.dp.toPx())
            }
            .padding(horizontal = 20.dp, vertical = FloydSidebarLayout.VERTICAL_PADDING.dp),
    ) {
        // One persistent highlight travels across all destinations, including the footer button. It is
        // clipped to the category list, so a selected row scrolled out of view takes its highlight along.
        Box(Modifier.fillMaxWidth().offset { IntOffset(0, selectionTop) }.height(FloydSidebarLayout.ROW_HEIGHT.dp)
            .drawWithContent {
                clipRect(top = (band.first - selectionTop).toFloat(), bottom = (band.last - selectionTop).toFloat()) {
                    this@drawWithContent.drawContent()
                }
            }
            .background(Accent, theme.sideBarNavigationEntryShape)
            .border(1.dp, theme.borderColor, theme.sideBarNavigationEntryShape))
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(FloydSidebarLayout.SECTION_GAP.dp)) {
            Column(Modifier.fillMaxWidth().height(FloydSidebarLayout.HEADER_HEIGHT.dp)) {
                Column(Modifier.fillMaxWidth().padding(start = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(Branding.DISPLAY_NAME.substringBefore(' ').uppercase(), color = FloydOneConfigTheme.wordmark, fontSize = 25.sp, fontWeight = FontWeight.ExtraBold)
                    Text("A D D O N S", color = theme.textColorSecondary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.fillMaxWidth().height(1.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, theme.borderColor, Color.Transparent))))
            }
            Box(Modifier.fillMaxWidth().height(FloydSidebarLayout.CATEGORY_VIEWPORT_HEIGHT.dp)) {
                Column(Modifier.fillMaxWidth().verticalScroll(categoryScroll),
                    verticalArrangement = Arrangement.spacedBy(FloydSidebarLayout.ROW_GAP.dp)) {
                    categories.forEach { category ->
                        val selected = !editorOpen && FloydSettingsNavigation.selectedCategory == category
                        val interaction = remember { MutableInteractionSource() }
                        val hovered by interaction.collectIsHoveredAsState()
                        Row(
                            Modifier.fillMaxWidth().height(FloydSidebarLayout.ROW_HEIGHT.dp)
                                .clip(theme.sideBarNavigationEntryShape)
                                .background(if (hovered && !selected) theme.chipBackground else theme.chipBackground.copy(alpha = 0f))
                                .hoverable(interaction)
                                .clickable(interactionSource = interaction, indication = null) { FloydSettingsNavigation.select(category) }
                                .pointerHoverIcon(PointerIcon.Hand)
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(category, modifier = Modifier.offset(y = (-2).dp),
                                color = if (selected) theme.accentTextColor else theme.textColor,
                                fontSize = 15.sp, lineHeight = 15.sp, maxLines = 1, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().height(FloydSidebarLayout.FOOTER_HEIGHT.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(FloydSidebarLayout.FOOTER_DIVIDER.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, theme.borderColor, Color.Transparent))))
                Spacer(Modifier.height(FloydSidebarLayout.FOOTER_GAP.dp))
                val hudInteraction = remember { MutableInteractionSource() }
                val hudHovered by hudInteraction.collectIsHoveredAsState()
                Row(Modifier.fillMaxWidth().height(FloydSidebarLayout.ROW_HEIGHT.dp).clip(theme.sideBarNavigationEntryShape)
                    .background(if (hudHovered) theme.chipBackground else Color.Transparent)
                    .hoverable(hudInteraction)
                    .clickable(interactionSource = hudInteraction, indication = null) {
                        gg.floyd.FloydAddonsMod.mc.setScreen(HudManager)
                    }.pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Edit HUD", color = theme.textColor, fontSize = 14.sp)
                }
                Spacer(Modifier.height(FloydSidebarLayout.FOOTER_GAP.dp))
                val editorInteraction = remember { MutableInteractionSource() }
                val editorHovered by editorInteraction.collectIsHoveredAsState()
                Row(Modifier.fillMaxWidth().height(FloydSidebarLayout.ROW_HEIGHT.dp).clip(theme.sideBarNavigationEntryShape)
                    .background(if (editorHovered && !editorOpen) theme.chipBackground else Color.Transparent)
                    .hoverable(editorInteraction).clickable(interactionSource = editorInteraction, indication = null) { FloydSettingsNavigation.openThemeEditor() }
                    .pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(15.dp).clip(androidx.compose.foundation.shape.CircleShape)
                        .background(if (editorOpen) theme.accentTextColor else Accent))
                    Text("Theme Editor", color = if (editorOpen) theme.accentTextColor else theme.textColor, fontSize = 14.sp)
                }
                Spacer(Modifier.weight(1f))
                Text("${Branding.DISPLAY_NAME} ${Branding.VERSION}", color = theme.textColorSecondary, fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun FloydSettingsPanel() {
    if (FloydSettingsNavigation.themeEditorOpen) { FloydThemeEditor(); return }
    val category = FloydSettingsNavigation.selectedCategory
    val query = FloydSettingsNavigation.searchQuery
    if (query.isBlank()) {
        FloydSettingsList(FloydOneConfig.categoryTree(category), category, search = false)
    } else {
        key(query) { FloydSettingsList(FloydOneConfig.searchTree(query), query, search = true) }
    }
}

/** Prepare nearby rows before the wheel reveals them, and reuse controls by type. */
@Composable
internal fun visibleEntries(tree: Tree, search: Boolean): List<ConfigListEntry> {
    val categories = remember(tree) { buildCategories(tree) }
    var displayRevision by remember(tree) { mutableIntStateOf(0) }
    DisposableEffect(tree) {
        val props = tree.map.values.filterIsInstance<Property<*>>()
        val listener = Consumer<Property.Display> { displayRevision++ }
        props.forEach { it.addDisplayListener(listener) }
        onDispose { props.forEach { it.removeDisplayListener(listener) } }
    }
    val entries = remember(categories, displayRevision) {
        val visible = categories.mapNotNull { filterHiddenNodes(it) }
        if (search) flattenSearchEntries(visible) else visible.flatMap { flattenEntries(it) }
    }
    return entries
}

@Composable
internal fun FloydSettingsList(tree: Tree, page: String, search: Boolean) {
    val entries = visibleEntries(tree, search)
    if (entries.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No settings match \"$page\"", color = LocalTheme.current.textColorSecondary)
        }
        return
    }
    val sections = remember(entries) { moduleSections(entries) }
    key(page) {
        val list = rememberLazyListState(
            initialFirstVisibleItemIndex = AppearanceEditor.returnRow,
            initialFirstVisibleItemScrollOffset = AppearanceEditor.returnOffset,
            cacheWindow = LazyLayoutCacheWindow(ahead = 1200.dp, behind = 600.dp))
        LaunchedEffect(list) {
            AppearanceEditor.clearReturnPosition()
            snapshotFlow { list.firstVisibleItemIndex to list.firstVisibleItemScrollOffset }.collect {
                FloydSettingsNavigation.recordScrollPosition(it.first, it.second)
            }
        }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize().elasticEdge(list), state = list, contentPadding = PaddingValues(horizontal = 26.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sections, key = { it.name }) { section ->
                    FloydModuleSection(section, search, page)
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(list), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 12.dp))
        }
    }
}
