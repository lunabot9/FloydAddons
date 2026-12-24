package gg.floyd.features.impl.render.itemsearch

import java.nio.file.Files
import java.util.UUID
import kotlin.test.*

class MagicFindStoreTest {
    @Test fun roundTripAndIsolation() {
        val dir = Files.createTempDirectory("mf-test")
        val user = UUID.randomUUID()
        val profile = UUID.randomUUID()
        val file = dir.resolve("$user-$profile.json")
        try {
            val store = MagicFindStore(dir,user,profile)
            assertNull(store.read())
            val saved = SavedMagicFind(SavedMagicFind.baseline(85.0,25.0),mapOf("minos champion" to 14),mapOf("Armor" to 5.0))
            store.write(saved)
            val restored = assertNotNull(MagicFindStore(dir,user,profile).read())
            assertEquals(saved,restored)
            assertEquals(80.0,restored.base!! + 20.0)
            assertNull(MagicFindStore(dir,user,UUID.randomUUID()).read())
            assertNull(MagicFindStore(dir,UUID.randomUUID(),profile).read())
            store.write(saved.copy(base = 70.0))
            assertEquals(70.0,store.read()?.base)
            Files.writeString(file,"{broken")
            assertNull(store.read())
            Files.writeString(file,"{\"base\":501}")
            assertNull(store.read())
            assertNull(SavedMagicFind.baseline(0.0,25.0))
        } finally {
            Files.deleteIfExists(file)
            Files.deleteIfExists(dir)
        }
    }

    @Test fun profileRecognition() {
        val profile = UUID.randomUUID()
        assertEquals(profile,MagicFindProfile.announced("§7Profile ID: §a$profile"))
        assertNull(MagicFindProfile.announced("Player: Profile ID: $profile"))
        assertNull(MagicFindProfile.announced("Profile ID: hidden"))
    }
}
