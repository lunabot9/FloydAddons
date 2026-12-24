package gg.floyd.features.impl.misc

import com.mojang.brigadier.CommandDispatcher
import gg.floyd.capture.archive.ArchiveFile
import gg.floyd.capture.archive.CaptureFiles
import gg.floyd.capture.archive.DropOldestRing
import gg.floyd.capture.archive.StateCatalog
import gg.floyd.capture.archive.WriterThread
import gg.floyd.commands.mainCommand
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** File errors name paths under the account's home folder; chat must never repeat them or name the folder's path. */
class GameplayCaptureChatTest {
    @TempDir
    lateinit var game: Path

    @Test
    fun `invitation persists once and its link explicitly enables local capture`() {
        assertTrue(markCaptureInvitationSeen(game))
        assertFalse(markCaptureInvitationSeen(game))
        val invitation = captureInvitation()
        assertTrue(invitation.string.contains("Nothing is uploaded"))
        assertTrue(invitation.string.contains("held item and nearby blocks; never chat or player names"))
        val click = invitation.siblings.single { it.style.clickEvent != null }.style.clickEvent
        assertEquals(ClickEvent.RunCommand(ENABLE_CAPTURE_COMMAND), click)
    }

    /** [chat] is everything shown, including click and hover events; [failure] is the error the game hit. */
    private fun assertNoPath(chat: List<String>, failure: Throwable) {
        val home = game.toAbsolutePath().toString()
        val detail = failure.message!!
        assertTrue(detail.contains(home), "this failure must name the path for the check to mean anything: $detail")
        assertEquals(1, chat.size)
        for (line in chat) {
            assertFalse(line.contains(home), "chat leaked the path: $line")
            assertFalse(line.contains(detail), "chat leaked the error text: $line")
            assertFalse(line.contains("floydaddons/captures") || line.contains("floydaddons\\captures"), "chat named the folder's path: $line")
        }
    }

    private fun blockCapturesFolder() = Files.writeString(game.resolve("floydaddons"), "a file where the folder belongs")

    @Test
    fun `a recording that could not be saved is reported without its path`() {
        blockCapturesFolder()
        val file = CaptureFiles.directory(game).resolve(CaptureFiles.fileName(Instant.now(), UUID.randomUUID()))
        val shown = mutableListOf<Component>()
        val chat = CaptureChat { shown += it }
        val failure = CompletableFuture<Throwable>()
        // The same hand-off GameplayCapture makes from its writer thread.
        val writer = WriterThread(DropOldestRing(64), ArchiveFile(file, StateCatalog { error("no states") }, "{}"),
            System.nanoTime(), object : WriterThread.Listener {
                override fun closed(writer: WriterThread, reason: String) {}

                override fun failed(writer: WriterThread, error: Throwable) {
                    chat.failed(file, error)
                    failure.complete(error)
                }
            })
        writer.start()
        assertTrue(writer.await(5_000))

        assertNoPath(shown.map { it.toString() + it.string }, failure.get(1, TimeUnit.SECONDS))
    }

    @Test
    fun `a captures folder that cannot be created is reported without its path`() {
        blockCapturesFolder()
        val directory = CaptureFiles.directory(game)
        val failure = assertFailsWith<IOException> { Files.createDirectories(directory) }
        val chat = mutableListOf<String>()

        assertFalse(createCapturesFolder(directory, chat::add))
        assertNoPath(chat, failure)
    }

    @Test
    fun `a captures folder that cannot be read is reported without its path`() {
        val directory = CaptureFiles.directory(game)
        Files.createDirectories(directory.parent)
        Files.writeString(directory, "a file where the folder belongs")
        val failure = assertFailsWith<IOException> { CaptureFiles.list(directory) }
        val chat = mutableListOf<String>()

        assertNull(readCaptures(directory, chat::add))
        assertNoPath(chat, failure)
    }

    /**
     * A saved capture's link runs `/floyd capture open`, a command of the client's own `/floyd` tree, so Fabric runs it
     * on the client and it opens the folder through the Open Captures Folder button's guarded opening. Vanilla's
     * OpenFile would hand the request to Minecraft's I/O pool on 26.3, where client close can neither drop nor wait for it.
     */
    @Test
    fun `a saved capture's link runs the client command that opens the folder`() {
        val shown = mutableListOf<Component>()
        CaptureChat { shown += it }.saved(CaptureFiles.directory(game).resolve("capture.skycap.gz"), 2048, "user_toggle")
        val clicks = shown.single().toFlatList().mapNotNull { it.style.clickEvent }
        assertEquals(listOf<ClickEvent>(ClickEvent.RunCommand("/floyd capture open")), clicks)

        val client = CommandDispatcher<Any>()
        mainCommand.register(client)
        val parsed = client.parse("floyd capture open", Any())
        assertTrue(parsed.exceptions.isEmpty() && !parsed.reader.canRead() && parsed.context.command != null,
            "/floyd capture open is not a client command")
    }
}
