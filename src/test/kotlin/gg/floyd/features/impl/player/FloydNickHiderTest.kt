package gg.floyd.features.impl.player

import gg.floyd.features.Module
import gg.floyd.features.impl.hiders.FloydProfileIdHider
import gg.floyd.features.impl.hiders.FloydServerIdHider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import gg.floyd.features.impl.cosmetic.SharedNeckHiderNames
import kotlin.test.assertSame
import kotlin.test.assertNull

class FloydNickHiderTest {
    @Test
    fun `profile-only hiding leaves ordinary styled text untouched`() = withNickHiderState {
        if (FloydNickHider.enabled) FloydNickHider.toggle()
        setHider("Server ID Hider", false)
        setHider("Profile ID Hider", true)
        val text = FormattedCharSequence.forward("Purse: 123,456 Coins 😀", Style.EMPTY)
        assertSame(text, FloydNickHider.replaceSequence(text))
        assertNull(FloydNickHider.replaceComponent(Component.literal("Purse: 123,456 Coins")))
        val profile = FormattedCharSequence.forward("Profile ID: 12345678-1234-1234-1234-123456789abc", Style.EMPTY)
        assertEquals("Profile ID: [hidden]", plain(FloydNickHider.replaceSequence(profile)))
    }

    @Test
    fun `shared replacements remain sequential and refresh cached text between matches`() = withNickHiderState {
        val previous = SharedNeckHiderNames.mappings()
        try {
            if (FloydNickHider.enabled) FloydNickHider.toggle()
            SharedNeckHiderNames.setActive(true)
            SharedNeckHiderNames.replace(linkedMapOf("FirstPlayer" to "SecondPlayer", "SecondPlayer" to "Hidden"))
            val text = FormattedCharSequence.forward("😀 FirstPlayer and FIRSTPLAYER!", Style.EMPTY)
            assertEquals("😀 Hidden and Hidden!", plain(FloydNickHider.replaceSequence(text)))
        } finally {
            SharedNeckHiderNames.replace(previous)
            SharedNeckHiderNames.setActive(previous.isNotEmpty())
        }
    }

    @Test
    fun `literal replacements preserve punctuation dollar signs and Unicode case`() {
        val text = FormattedCharSequence.forward("😀 ÅLICE.+$ / ålice.+$!", Style.EMPTY)
        val result = FloydNickHider.replaceInSequenceForTest(text, "Ålice.+$", "Friend$\\")
        assertEquals("😀 Friend$\\ / Friend$\\!", plain(result))
    }

    private fun plain(sequence: FormattedCharSequence) = buildString {
        sequence.accept { _, _, cp -> appendCodePoint(cp); true }
    }
    @Test
    fun `self nickname setter preserves Floyd empty-string guard`() {
        val previous = FloydNickHider.nickname
        try {
            FloydNickHider.nickname = "George Floyd"

            FloydNickHider.setSelfNickname("   ")
            assertEquals("   ", FloydNickHider.nickname)

            FloydNickHider.setSelfNickname("")
            assertEquals("   ", FloydNickHider.nickname)
        } finally {
            FloydNickHider.nickname = previous
        }
    }

    @Test
    fun `replacement gate follows Floyd toggles instead of nickname blankness`() {
        withNickHiderState {
            FloydNickHider.nickname = "   "
            if (!FloydNickHider.enabled) FloydNickHider.toggle()
            setHider("Server ID Hider", false)
            setHider("Profile ID Hider", false)

            assertTrue(FloydNickHider.hasReplacements())
        }
    }

    @Test
    fun `name mappings can replace with whitespace like Floyd`() {
        val replaced = FloydNickHider.replaceInComponentForTest(
            Component.literal("hi Technoblade bye"),
            "Technoblade",
            "   "
        )

        assertEquals("hi     bye", replaced.string)
    }

    @Test
    fun `name mappings summary uses Floyd list format`() {
        withNickHiderState {
            FloydNickHider.nickname = "George Floyd"

            assertEquals(
                "--- Name Mappings ---\nDefault nick: George Floyd\nNo player mappings configured.",
                FloydNickHider.nameMappingsSummary()
            )

            FloydNickHider.addNameMapping("Technoblade", "Pig")

            assertEquals(
                "--- Name Mappings ---\nDefault nick: George Floyd\nTechnoblade → Pig",
                FloydNickHider.nameMappingsSummary()
            )
        }
    }

    @Test
    fun `server id debug summary preserves Floyd command header and empty-cache wording`() {
        withNickHiderState {
            setHider("Server ID Hider", false)

            val summary = FloydNickHider.debugSummary()

            assertTrue(summary.contains("--- Server ID Hider Debug ---"))
            assertTrue(summary.contains("Enabled: false"))
            assertTrue(summary.contains("Replacement: fL0YD"))
            assertTrue(summary.contains("Current server: (none detected)"))
            assertTrue(summary.contains("Accumulated IDs: (none - nothing will be hidden)"))
            assertTrue(summary.contains("Known tab UUID: (none)"))
            assertTrue(summary.contains("Rapid scan: inactive"))
        }
    }

    private fun hiderModule(name: String): Module = when (name) {
        "Server ID Hider" -> FloydServerIdHider
        "Profile ID Hider" -> FloydProfileIdHider
        else -> error("Unknown hider module: $name")
    }

    private fun setHider(name: String, value: Boolean) {
        val module = hiderModule(name)
        if (module.enabled != value) module.toggle()
    }

    private fun withNickHiderState(block: () -> Unit) {
        val nickname = FloydNickHider.nickname
        val enabled = FloydNickHider.enabled
        val serverId = FloydServerIdHider.enabled
        val profileId = FloydProfileIdHider.enabled
        val mappings = FloydNickHider.nameMappings.toMap()
        try {
            FloydNickHider.clearNameMappings()
            block()
        } finally {
            FloydNickHider.nickname = nickname
            if (FloydNickHider.enabled != enabled) FloydNickHider.toggle()
            setHider("Server ID Hider", serverId)
            setHider("Profile ID Hider", profileId)
            FloydNickHider.clearNameMappings()
            for ((realName, fakeName) in mappings) FloydNickHider.addNameMapping(realName, fakeName)
        }
    }
}
