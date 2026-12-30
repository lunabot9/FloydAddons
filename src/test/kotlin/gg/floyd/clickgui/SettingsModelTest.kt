package gg.floyd.clickgui

import gg.floyd.clickgui.controls.*
import java.util.function.Consumer
import kotlin.test.*

class SettingsModelTest {
    @Test fun `controls edit the existing setting and see external changes`() {
        var saved = 12
        val property = Properties.functional({ saved }, { saved = it }, "count", "Count", "")
        property.set(42)
        assertEquals(42, saved)
        saved = 7
        assertEquals(7, property.get())
    }

    @Test fun `dependent controls disappear and notify only mounted views`() {
        var enabled = false
        val dependent = Properties.simple("speed", "Speed", "", 1f)
        dependent.addDisplayCondition { if (enabled) Property.Display.SHOWN else Property.Display.HIDDEN }
        val tree = Tree("test", "Test", null, null).apply { put(dependent) }
        assertTrue(buildCategories(tree).mapNotNull(::filterHiddenNodes).isEmpty())
        val events = mutableListOf<Property.Display>()
        val listener = Consumer<Property.Display> { events += it }
        dependent.addDisplayListener(listener)
        enabled = true
        dependent.revaluateDisplay()
        dependent.revaluateDisplay()
        assertEquals(listOf(Property.Display.SHOWN), events)
        assertEquals(1, flattenSearchEntries(buildCategories(tree).mapNotNull(::filterHiddenNodes)).size)
        dependent.removeDisplayListener(listener)
        enabled = false
        dependent.revaluateDisplay()
        assertEquals(1, events.size)
    }
}
