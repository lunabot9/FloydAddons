package gg.floyd.features.impl.cosmetic

import org.junit.jupiter.api.io.TempDir
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.io.path.createDirectories
import kotlin.io.path.inputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CapeSourceTest {
    @TempDir
    lateinit var tempDir: Path

    @Test
    fun `Mac resource forks are skipped and decomposed filenames resolve`() {
        Files.createFile(tempDir.resolve("._cape.png"))
        Files.createFile(tempDir.resolve("cape.png"))
        assertEquals(listOf("cape.png"), CapeSource.files(tempDir))
        assertEquals("cafe\u0301.png", CapeSource.match("CAF\u00c9.PNG", listOf("cafe\u0301.png")))
    }

    private class Shown(val aspect: Float)

    private val fallback = Shown(CapeAspect.FALLBACK)

    private fun shown(image: BufferedImage?): Shown =
        checkNotNull(image) { "unreadable image" }.let { Shown(CapeAspect.of(it.width, it.height)) }

    /** The bundled cape the mod ships. */
    private fun bundled(): Shown =
        checkNotNull(javaClass.getResourceAsStream("/assets/floydaddons/textures/cape/default_cape.png")).use { shown(ImageIO.read(it)) }

    private fun readOnlyFolder(name: String, vararg files: Pair<String, ByteArray>): Path {
        val dir = tempDir.resolve(name).createDirectories()
        for ((file, bytes) in files) Files.write(dir.resolve(file), bytes)
        dir.toFile().setWritable(false)
        return dir
    }

    @Test
    fun `an empty read-only folder shows the bundled cape at its own size`() {
        val dir = readOnlyFolder("empty")
        try {
            assertEquals(emptyList(), CapeSource.files(dir))
            for (saved in listOf("", "picked.png")) {
                val cache = SelectionResolutionCache<Shown>()
                val shown = cache.get(saved, fallback) {
                    CapeSource.show(saved, CapeSource.files(dir), { error("no file to read") }, ::bundled)
                }
                // The bundled cape is 218x231: drawn at the fallback 2.0 it would be wider than the picture.
                assertEquals(218f / 231f, shown.aspect)
            }
        } finally {
            dir.toFile().setWritable(true)
        }
    }

    @Test
    fun `a corrupt cape file shows the fallback aspect and is opened once until reload`() {
        val dir = readOnlyFolder("broken", "broken.gif" to "GIF89a, but not a picture".toByteArray())
        try {
            val cache = SelectionResolutionCache<Shown>()
            var opens = 0
            fun read() = cache.get("broken.gif", fallback) {
                CapeSource.show("broken.gif", CapeSource.files(dir), { name ->
                    opens++
                    dir.resolve(name).inputStream().use { shown(ImageIO.read(it)) }
                }, ::bundled)
            }

            val reads = List(6) { read() }
            assertEquals(1, opens)
            assertTrue(reads.all { it === fallback })
            assertEquals(2.0f, reads.first().aspect)

            cache.reload()
            read()
            assertEquals(2, opens)
        } finally {
            dir.toFile().setWritable(true)
        }
    }
}
