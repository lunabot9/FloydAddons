package gg.floyd.utils

import com.mojang.blaze3d.platform.InputConstants
import gg.floyd.utils.platform.MouseButtons
import org.junit.jupiter.api.Test
import kotlin.test.assertEquals

class MouseButtonsTest {
    @Test fun `menu button conventions map to the current Minecraft backend`() {
        val backendButtons = listOf(InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOUSE_BUTTON_RIGHT,
            InputConstants.MOUSE_BUTTON_MIDDLE)
        backendButtons.forEachIndexed { menuButton, backendButton ->
            assertEquals(backendButton, MouseButtons.native(menuButton))
            assertEquals(menuButton, MouseButtons.legacy(backendButton))
        }
    }
}
