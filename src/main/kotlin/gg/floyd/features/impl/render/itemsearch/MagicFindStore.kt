package gg.floyd.features.impl.render.itemsearch

import com.google.gson.Gson
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID

/** Only the portion independent of current gear belongs on disk. */
internal data class SavedMagicFind(
    val base: Double? = null,
    val families: Map<String,Int> = emptyMap(),
    val categories: Map<String,Double> = emptyMap(),
) {
    fun valid() = (base == null || base in 0.0..500.0) &&
        families.all { (name,tier) -> name.isNotBlank() && tier in 0..25 } &&
        categories.all { (key,mf) -> key in setOf("Armor","Weapon") && mf in 0.0..500.0 }

    companion object {
        fun baseline(total: Double, gear: Double) = (total - gear).takeIf { it in 0.0..500.0 }
    }
}

internal class MagicFindStore(directory: Path, account: UUID, profile: UUID) {
    private val path = directory.resolve("$account-$profile.json")
    private val gson = Gson()

    fun read(): SavedMagicFind? = runCatching {
        if (!Files.isRegularFile(path) || Files.size(path) > 1_000_000) return null
        gson.fromJson(Files.readString(path),SavedMagicFind::class.java)?.takeIf { it.valid() }
    }.getOrNull()

    fun write(data: SavedMagicFind) {
        require(data.valid())
        Files.createDirectories(path.parent)
        val staging = Files.createTempFile(path.parent,"mf-", ".tmp")
        try {
            Files.writeString(staging,gson.toJson(data))
            try {
                Files.move(staging,path,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(staging,path,StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(staging)
        }
    }
}

/** The optional API can identify the active profile even if Item Search was enabled after login. */
internal object MagicFindProfile {
    private val announcement = Regex("""^profile id:\s*([a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12})$""")
    fun announced(text: String): UUID? = announcement.matchEntire(DropRates.clean(text))?.let {
        UUID.fromString(it.groupValues[1])
    }

    private val reader: (() -> UUID?)? by lazy {
        runCatching {
            val type = Class.forName("tech.thatgravyboat.skyblockapi.api.profile.profile.ProfileAPI")
            val api = type.getField("INSTANCE").get(null)
            val loaded = type.getMethod("isLoaded")
            val uuid = type.getMethod("getProfileUuid")
            val read: () -> UUID? = { if (loaded.invoke(api) == true) uuid.invoke(api) as? UUID else null }
            read
        }.getOrNull()
    }

    fun active() = runCatching { reader?.invoke() }.getOrNull()
}
