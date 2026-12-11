package gg.floyd.features.impl.misc

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class FloydLocalControlTest {
    @Test
    fun `client future join unwraps illegal argument failures`() {
        val future = CompletableFuture<Unit>()
        future.completeExceptionally(IllegalArgumentException("not_connected"))

        assertFailsWith<IllegalArgumentException> {
            FloydLocalControlFutures.joinClientFuture(future)
        }
    }

    @Test
    fun `client future join unwraps checked exceptions like Floyd bridge`() {
        val future = CompletableFuture<Unit>()
        future.completeExceptionally(IOException("client_io"))

        assertFailsWith<IOException> {
            FloydLocalControlFutures.joinClientFuture(future)
        }
    }

    @Test
    fun `persisted control bridge ports normalize like Floyd settings loader`() {
        assertEquals(38769, FloydLocalControlSettings.normalizePort(0))
        assertEquals(38769, FloydLocalControlSettings.normalizePort(-1))
        assertEquals(1024, FloydLocalControlSettings.normalizePort(1024))
        assertEquals(65536, FloydLocalControlSettings.normalizePort(65536))
        assertEquals(38769, FloydLocalControlSettings.newSettingsPort())
    }

    @Test
    fun `required string errors distinguish missing and blank like Floyd bridge`() {
        assertEquals(
            "missing_message",
            assertFailsWith<IllegalArgumentException> {
                FloydLocalControlJson.requiredString(JsonObject(), "message")
            }.message
        )

        val blank = JsonObject().apply { addProperty("message", "   ") }
        assertEquals(
            "blank_message",
            assertFailsWith<IllegalArgumentException> {
                FloydLocalControlJson.requiredString(blank, "message")
            }.message
        )

        val valid = JsonObject().apply { addProperty("message", "hello") }
        assertEquals("hello", FloydLocalControlJson.requiredString(valid, "message"))
    }

    @Test
    fun `text setting values may be empty but not missing`() {
        val empty = JsonObject().apply { addProperty("value", "") }
        assertEquals("", FloydLocalControlJson.textValue(empty, "value"))
        val named = JsonObject().apply { addProperty("value", "not-available.png") }
        assertEquals("not-available.png", FloydLocalControlJson.textValue(named, "value"))
        assertEquals(
            "missing_value",
            assertFailsWith<IllegalArgumentException> { FloydLocalControlJson.textValue(JsonObject(), "value") }.message
        )
        val explicitNull = JsonObject().apply { add("value", com.google.gson.JsonNull.INSTANCE) }
        assertEquals(
            "missing_value",
            assertFailsWith<IllegalArgumentException> { FloydLocalControlJson.textValue(explicitNull, "value") }.message
        )
    }

    @Test
    fun `a setting change is written to the config files only when the caller asks`() {
        var saves = 0
        FloydLocalControlJson.persistIfRequested(JsonObject()) { saves++; true }
        FloydLocalControlJson.persistIfRequested(JsonObject().apply { addProperty("persist", false) }) { saves++; true }
        assertEquals(0, saves)
        FloydLocalControlJson.persistIfRequested(JsonObject().apply { addProperty("persist", true) }) { saves++; true }
        assertEquals(1, saves)
    }

    @Test
    fun `a change the caller asked to persist fails when the config files cannot be written`() {
        // A read-only config makes ModuleConfig.save return false; the bridge must not answer 200 for it.
        val persist = JsonObject().apply { addProperty("persist", true) }
        val failure = assertFailsWith<ConfigNotSavedException> { FloydLocalControlJson.persistIfRequested(persist) { false } }
        assertEquals("config_not_saved", failure.message)
    }

    @Test
    fun `a press or wheel turn off the screen is refused`() {
        // A 427x240 screen (854x480 at GUI scale 2), and rows a list drew below its bottom edge.
        for (event in listOf("click", "down", "press", "scroll", "wheel")) {
            for ((x, y) in listOf(64.0 to 260.0, 209.0 to 247.5, -1.0 to 100.0, 428.0 to 100.0)) {
                val refused = assertFailsWith<IllegalArgumentException> { FloydLocalControlPointer.requireOnScreen(event, x, y, 427, 240) }
                assertEquals("point_off_screen", refused.message)
                assertEquals(400 to mapOf("ok" to false, "error" to "point_off_screen"), FloydLocalControlJson.failureResponse(refused))
            }
            FloydLocalControlPointer.requireOnScreen(event, 209.0, 236.0, 427, 240)
        }
        // With a button held, a drag or release can carry the pointer past the window's edge.
        FloydLocalControlPointer.requireOnScreen("drag", 209.0, 260.0, 427, 240)
        FloydLocalControlPointer.requireOnScreen("up", 209.0, 260.0, 427, 240)
    }

    @Test
    fun `a press or wheel turn at the screen's right or bottom edge is refused`() {
        // A 427x240 screen's last pixel is at 426, 239: x = 427 or y = 240 is past it, where Minecraft finds no screen.
        for (event in listOf("click", "down", "press", "scroll", "wheel")) {
            for ((x, y) in listOf(427.0 to 100.0, 209.0 to 240.0, 427.0 to 240.0)) {
                val refused = assertFailsWith<IllegalArgumentException>("$event at ($x, $y)") {
                    FloydLocalControlPointer.requireOnScreen(event, x, y, 427, 240)
                }
                assertEquals("point_off_screen", refused.message)
            }
            FloydLocalControlPointer.requireOnScreen(event, 426.0, 100.0, 427, 240)
            FloydLocalControlPointer.requireOnScreen(event, 209.0, 239.0, 427, 240)
            FloydLocalControlPointer.requireOnScreen(event, 426.0, 239.0, 427, 240)
        }
        for (event in listOf("drag", "up", "release")) {
            FloydLocalControlPointer.requireOnScreen(event, 427.0, 240.0, 427, 240)
        }
    }

    @Test
    fun `a press or wheel turn at the window's right or bottom edge in screenshot pixels is refused`() {
        // An 854x480 window at GUI scale 2 (a 427x240 screen): screenshot pixel 854 or 480 is past the window's last.
        fun guiPoint(rawX: Double, rawY: Double) = FloydLocalControlPointer.guiPoint(rawX, rawY, 854, 480, 427, 240)
        for (event in listOf("click", "down", "press", "scroll", "wheel")) {
            for ((rawX, rawY) in listOf(854.0 to 200.0, 418.0 to 480.0, 854.0 to 480.0)) {
                val (x, y) = guiPoint(rawX, rawY)
                val refused = assertFailsWith<IllegalArgumentException>("$event at raw ($rawX, $rawY)") {
                    FloydLocalControlPointer.requireOnScreen(event, x, y, 427, 240)
                }
                assertEquals("point_off_screen", refused.message)
            }
            for ((rawX, rawY) in listOf(853.0 to 200.0, 418.0 to 479.0, 853.0 to 479.0)) {
                val (x, y) = guiPoint(rawX, rawY)
                FloydLocalControlPointer.requireOnScreen(event, x, y, 427, 240)
            }
        }
        val (edgeX, edgeY) = guiPoint(854.0, 480.0)
        for (event in listOf("drag", "up", "release")) {
            FloydLocalControlPointer.requireOnScreen(event, edgeX, edgeY, 427, 240)
        }
    }

    @Test
    fun `the bridge opens the legacy hub and module browser by their own screen names`() {
        assertEquals(FloydLocalControl.ScreenTarget.LEGACY_HUB, FloydLocalControl.screenTarget("legacyhub"))
        assertEquals(FloydLocalControl.ScreenTarget.LEGACY_MODULE_BROWSER, FloydLocalControl.screenTarget("legacybrowser"))
        // The /fa aliases open the settings screen, as the command does, never the legacy GUI.
        for (alias in listOf("floyd", "floydaddons", "legacy", "legacygui", "oldgui")) {
            assertEquals(FloydLocalControl.ScreenTarget.FLOYD_SETTINGS, FloydLocalControl.screenTarget(alias), alias)
        }
        assertEquals(null, FloydLocalControl.screenTarget("CLICK_GUI"))
    }

    /** scripts/verify-runtime-scaffold.py requires these flags true in /state's misc.localControl. */
    @Test
    fun `state reports every readiness flag the runtime scaffold verifier requires`() {
        val flags = JsonParser.parseString(File("scripts/runtime-scaffold-contract.json").readText())
            .asJsonObject.getAsJsonArray("localControlReadyFlags").map { it.asString }
        val state = FloydLocalControl.state(Path.of("control-bridge.json"))

        assertTrue(flags.isNotEmpty())
        assertEquals(emptyList(), (flags + "settingsPort").filterNot(state::containsKey), "keys the verifier reads that /state lacks")
        // Read as booleans: settingsEnabled stays null until the bridge has loaded its settings file.
        assertEquals(emptyList(), flags.filterNot { state[it] is Boolean || state[it] == null }, "flags that are not booleans")
    }
}
