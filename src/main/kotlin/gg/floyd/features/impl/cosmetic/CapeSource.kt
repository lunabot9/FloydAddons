package gg.floyd.features.impl.cosmetic

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.isRegularFile

/** Which picture the cape shows, apart from reading the files and registering their textures. */
internal object CapeSource {
    /** The cape PNG and GIF files in [dir], in the order Previous and Next cycle through them. */
    fun files(dir: Path): List<String> =
        Files.list(dir).use { stream ->
            stream.filter { it.isRegularFile() && it.fileName.toString().lowercase().let { name -> name.endsWith(".png") || name.endsWith(".gif") } }
                .map { it.fileName.toString() }
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList()
        }

    /**
     * What the cape shows for the saved [selected] name: [readFile] of the file [CosmeticSelection.displayFile] picks
     * from [files]. With no cape file at all (an empty folder the bundled cape could not be copied into) it is
     * [readBundled], so the bundled cape keeps its own size. A file that cannot be read throws, and the caller shows
     * the built-in cape at [CapeAspect.FALLBACK].
     */
    fun <T : Any> show(selected: String, files: List<String>, readFile: (String) -> T, readBundled: () -> T): T {
        val name = CosmeticSelection.displayFile(selected, files) ?: return readBundled()
        return readFile(name)
    }
}
