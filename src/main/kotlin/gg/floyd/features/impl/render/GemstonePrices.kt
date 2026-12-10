package gg.floyd.features.impl.render

import com.google.gson.JsonParser
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.Locale

/** Public, keyless Bazaar snapshot. Never blocks the client; NPC is the offline fallback. */
internal object GemstonePrices {
    private val http by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build() }
    @Volatile private var prices: Map<String, Double> = emptyMap()
    @Volatile private var fetchedMs = 0L
    private var nextRequestMs = 0L

    fun refresh(now: Long) {
        if (now < nextRequestMs) return
        nextRequestMs = now + 60_000
        val request = HttpRequest.newBuilder(URI.create("https://api.hypixel.net/v2/skyblock/bazaar"))
            .timeout(Duration.ofSeconds(10)).build()
        http.sendAsync(request, HttpResponse.BodyHandlers.ofString()).thenAccept { response ->
            runCatching {
                check(response.statusCode() == 200)
                val root = JsonParser.parseString(response.body()).asJsonObject
                check(root["success"].asBoolean)
                val products = root.getAsJsonObject("products")
                val snapshot = buildMap {
                    for (gem in GemstoneSession.npcRoughPrices.keys) for (quality in GemstoneSession.qualities) {
                        val id = "${quality}_${gem}_GEM".uppercase(Locale.ROOT)
                        val product = products.getAsJsonObject(id) ?: continue
                        val value = product.getAsJsonObject("quick_status")["sellPrice"].asDouble
                        if (value.isFinite() && value > 0) put(id, value)
                    }
                }
                prices = snapshot; fetchedMs = System.nanoTime() / 1_000_000
            }
        }.exceptionally { null }
    }

    fun hasBazaar(now: Long) = fetchedMs != 0L && now - fetchedMs < 300_000
    fun price(gem: String, quality: Int, npcOnly: Boolean, now: Long): Double {
        val npc = GemstoneSession.npcRoughPrices.getValue(gem) * GemstoneSession.units(quality)
        if (npcOnly || !hasBazaar(now)) return npc
        val id = "${GemstoneSession.qualities[quality]}_${gem}_GEM".uppercase(Locale.ROOT)
        return maxOf(npc, prices[id] ?: npc)
    }
}
