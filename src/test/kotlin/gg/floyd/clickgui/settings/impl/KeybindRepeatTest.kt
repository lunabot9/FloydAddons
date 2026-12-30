package gg.floyd.clickgui.settings.impl

import com.mojang.blaze3d.platform.InputConstants
import gg.floyd.keybind.KeyRepeat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class KeybindRepeatTest {
    private val f9 = InputConstants.Type.KEYSYM.getOrCreate(InputConstants.KEY_F9)

    /**
     * What vanilla's keyPress hands to `KeyMapping.click` while F9 is held, released (a release never clicks) and
     * held again, each click going through the input event to the binding.
     */
    private fun holdReleaseHold(setting: KeybindSetting, repeat: Int) {
        for (action in intArrayOf(PRESS, repeat, repeat, repeat, PRESS, repeat, repeat)) {
            KeyRepeat.during(action) { setting.press(f9, KeyRepeat.active) }
        }
    }

    @Test
    fun `a binding that acts once runs once per physical press however long the key is held`() {
        for (repeat in intArrayOf(GLFW_REPEAT, SDL_REPEAT)) {
            var presses = 0
            val setting = KeybindSetting("Toggle Recording", InputConstants.KEY_F9).onPress(repeat = false) { presses++ }
            holdReleaseHold(setting, repeat)
            assertEquals(2, presses, "repeat action $repeat")
        }
    }

    @Test
    fun `other bindings still run on every auto-repeat`() {
        for (repeat in intArrayOf(GLFW_REPEAT, SDL_REPEAT)) {
            var presses = 0
            val setting = KeybindSetting("Volume Up", InputConstants.KEY_F9).onPress { presses++ }
            holdReleaseHold(setting, repeat)
            assertEquals(7, presses, "repeat action $repeat")
        }
    }

    /** Mouse buttons click outside any key event, so a repeat must never outlive its own click, even a failing one. */
    @Test
    fun `the repeat mark ends with its click`() {
        runCatching { KeyRepeat.during(GLFW_REPEAT) { error("a handler failed") } }
        assertFalse(KeyRepeat.active)
        var presses = 0
        val setting = KeybindSetting("Toggle Recording", InputConstants.KEY_F9).onPress(repeat = false) { presses++ }
        setting.press(f9, KeyRepeat.active)
        assertEquals(1, presses)
    }

    /** On 26.3 keyboard A and mouse button 4 are both code 4; neither press may run the other's binding. */
    @Test
    fun `a key and a mouse button with the same code run only their own binding`() {
        val keyboard = InputConstants.Type.KEYSYM.getOrCreate(4)
        val mouse = InputConstants.Type.MOUSE.getOrCreate(4)
        var keyPresses = 0
        var mousePresses = 0
        val keyBinding = KeybindSetting("Toggle Recording", keyboard, "").onPress(repeat = false) { keyPresses++ }
        val mouseBinding = KeybindSetting("Drop Bookmark", mouse, "").onPress(repeat = false) { mousePresses++ }

        for (binding in listOf(keyBinding, mouseBinding)) binding.press(mouse, repeat = false)
        assertEquals(0 to 1, keyPresses to mousePresses)
        for (binding in listOf(keyBinding, mouseBinding)) binding.press(keyboard, repeat = false)
        assertEquals(1 to 1, keyPresses to mousePresses)
    }

    private companion object {
        const val PRESS = 1
        const val GLFW_REPEAT = 2 // 26.1.2 and 26.2
        const val SDL_REPEAT = -1 // 26.3
    }
}
