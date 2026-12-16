package gg.floyd.features.impl.render.itemsearch

import com.mojang.datafixers.util.Either
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** Optional SkyBlockPv integration. Keep its classes out of the required mod classpath. */
internal object BestiaryLookup {
    private fun singleton(path: String) = Class.forName("me.owdding.skyblockpv.$path").getField("INSTANCE").get(null)
    private fun Any.read(method: String): Any? = javaClass.getMethod(method).invoke(this)

    fun load(uuid: UUID): CompletableFuture<Map<String, Int>> {
        val result = CompletableFuture<Map<String, Int>>()
        val callback: (Result<List<Any>>) -> Unit = { profiles ->
            runCatching {
                val profile = profiles.getOrThrow().single { it.read("getSelected") == true }
                val id = requireNotNull(profile.read("getId"))
                require(id.read("getUser") == uuid)
                val backing = requireNotNull(profile.read("getBackingProfile"))
                val data = backing.read("getBestiaryData") as CompletableFuture<*>
                data.thenApplyAsync { rows ->
                    val kills = (rows as List<*>).filterNotNull().associate {
                        it.read("getMobId") as String to (it.read("getKills") as Number).toLong()
                    }
                    require(kills.isNotEmpty())
                    val repo = requireNotNull(singleton("data.repo.BestiaryCodecs").read("getData"))
                    resolve(repo, kills)
                }.whenComplete { tiers, error ->
                    if (error != null) result.completeExceptionally(error) else result.complete(tiers)
                }
            }.onFailure { result.completeExceptionally(it) }
        }
        runCatching {
            val api = singleton("api.ProfileAPI")
            api.javaClass.methods.single { it.name == "getDataAsync" && it.parameterCount == 3 }
                .invoke(api, uuid, null, callback)
        }.onFailure { result.completeExceptionally(it) }
        return result.orTimeout(15, TimeUnit.SECONDS)
    }

    fun tier(kills: Long, thresholds: List<Int>, cap: Int): Int =
        if (kills >= cap) thresholds.count { it < cap } + 1 else thresholds.count { it <= kills }

    internal fun resolve(repo: Any, kills: Map<String,Long>): Map<String,Int> {
        val defaults = repo.read("getBrackets") as Map<*,*>
        val sets = repo.read("getBracketSets") as Map<*,*>
        val categories = (repo.read("getCategories") as Map<*,*>).values
        val tiers = mutableMapOf<String,Int>()
        var matched = false
        for (entry in categories) {
            val either = entry as Either<*,*>
            val groups = either.map({ listOf(it) }, { (it!!.read("getSubcategories") as Map<*,*>).values.toList() })
            for (group in groups.filterNotNull()) {
                for (mob in (group.read("getMobs") as List<*>).filterNotNull()) {
                    val name = DropRates.mob(mob.read("getName") as String)
                    val ids = mob.read("getMobs") as List<*>
                    val count = ids.filterIsInstance<String>().sumOf { kills[it] ?: 0L }
                    if (count > 0) matched = true
                    val type = (mob.read("getBracketType") as? String)?.uppercase()
                    val custom = type?.let { sets[if (it == "CRITTER") "CRITTERS" else it] } as? Map<*,*>
                    val index = mob.read("getBracket")
                    val bracket = (custom?.get(index) ?: defaults[index]) as? List<*> ?: continue
                    val cap = mob.read("getCap") as Int
                    if (cap <= 0 || bracket.isEmpty()) continue
                    val rank = tier(count,bracket.filterIsInstance<Int>(),cap)
                    if (rank in 0..25) tiers[name] = maxOf(tiers[name] ?: 0, rank)
                }
            }
        }
        require(tiers.isNotEmpty() && (matched || kills.values.none { it > 0 }))
        return tiers
    }
}
