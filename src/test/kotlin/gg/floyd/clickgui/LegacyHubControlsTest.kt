package gg.floyd.clickgui

import gg.floyd.features.Category
import gg.floyd.features.ModuleCatalog
import gg.floyd.features.impl.hiders.FloydNickHider
import gg.floyd.features.impl.hiders.FloydProfileIdHider
import gg.floyd.features.impl.hiders.FloydServerIdHider
import gg.floyd.features.impl.hiders.FloydThirdPersonCrosshair
import gg.floyd.features.impl.render.FloydPlayerEsp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LegacyHubControlsTest {
    @Test
    fun `the Render page switches Render modules including Player ESP and 3rd Person Crosshair`() {
        val modules = LegacyHubControls.render.map { it.module }

        assertTrue(modules.all { it.category === Category.RENDER }, modules.filter { it.category !== Category.RENDER }.joinToString { it.name })
        assertTrue(FloydPlayerEsp in modules)
        assertTrue(FloydThirdPersonCrosshair in modules)
        assertFalse(FloydServerIdHider in modules || FloydProfileIdHider in modules)
    }

    @Test
    fun `the Hiders page switches Hiders modules including both ID hiders`() {
        val modules = LegacyHubControls.hiders.map { it.module }

        assertTrue(modules.all { it.category === Category.HIDERS }, modules.filter { it.category !== Category.HIDERS }.joinToString { it.name })
        assertTrue(FloydServerIdHider in modules && FloydProfileIdHider in modules)
        assertFalse(FloydThirdPersonCrosshair in modules)
    }

    @Test
    fun `every hub switch drives a registered module`() {
        val switches = LegacyHubControls.render + LegacyHubControls.hiders +
            listOf(LegacyHubControls.nickHider, LegacyHubControls.cape, LegacyHubControls.coneHat)

        assertTrue(switches.all { switch -> ModuleCatalog.modules.any { it === switch.module } })
        assertEquals(switches.size, switches.map { it.module }.distinct().size)
    }

    @Test
    fun `the Nick Hider page switch is the module's own on and off`() {
        val wasEnabled = FloydNickHider.enabled
        try {
            if (FloydNickHider.enabled) FloydNickHider.toggle(notify = false)
            assertEquals("Nick Hider: OFF", LegacyHubControls.nickHider.text)

            LegacyHubControls.nickHider.flip()

            assertTrue(FloydNickHider.enabled)
            assertEquals("Nick Hider: ON", LegacyHubControls.nickHider.text)
        } finally {
            if (FloydNickHider.enabled != wasEnabled) FloydNickHider.toggle(notify = false)
        }
    }

    @Test
    fun `every setting a legacy hub page row edits is registered on its compiled module`() {
        val missing = HubSetting.entries.filter { it.module.settings[it.settingName] == null }

        assertEquals(emptyList(), missing.map { "${it.module.name} -> ${it.settingName}" })
        assertTrue(HubSetting.entries.all { setting -> ModuleCatalog.modules.any { it === setting.module } })
    }

    @Test
    fun `every Hiders page control fits an 854x480 window at GUI scale 2`() {
        val controls = (0 until HidersPageLayout.controlCount).map { index ->
            HidersPageLayout.controlLeft(index) to HidersPageLayout.controlTop(index)
        }

        assertEquals(LegacyHubControls.hiders.size + 1, controls.size)
        assertTrue(HidersPageLayout.WIDTH <= 427 && HidersPageLayout.height <= 240, "page ${HidersPageLayout.WIDTH}x${HidersPageLayout.height}")
        for ((index, control) in controls.withIndex()) {
            val (left, top) = control
            assertTrue(left >= 0 && left + HidersPageLayout.CONTROL_WIDTH <= HidersPageLayout.WIDTH, "control $index x=$left")
            assertTrue(top > 0 && top + HidersPageLayout.CONTROL_HEIGHT <= HidersPageLayout.doneTop, "control $index y=$top")
            for ((otherLeft, otherTop) in controls.drop(index + 1)) {
                val apart = left + HidersPageLayout.CONTROL_WIDTH <= otherLeft || otherLeft + HidersPageLayout.CONTROL_WIDTH <= left ||
                    top + HidersPageLayout.CONTROL_HEIGHT <= otherTop || otherTop + HidersPageLayout.CONTROL_HEIGHT <= top
                assertTrue(apart, "control $index overlaps another")
            }
        }
        assertTrue(HidersPageLayout.doneTop + HidersPageLayout.CONTROL_HEIGHT <= HidersPageLayout.height)
    }
}
