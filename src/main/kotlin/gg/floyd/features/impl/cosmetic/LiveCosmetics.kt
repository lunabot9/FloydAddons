package gg.floyd.features.impl.cosmetic

import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.time.Duration
import java.util.UUID
import java.util.concurrent.CompletionStage
import java.util.concurrent.atomic.AtomicBoolean

/** Subscriptions are public UUIDs only. Appearance data still comes from the normal directory. */
internal class LiveCosmetics(private val http: HttpClient, private val uri: URI) {
    val changed = AtomicBoolean()
    private var socket: WebSocket? = null
    private var connecting = false
    private var retryAt = 0L
    private var epoch = 0
    private var subscription = ""

    @Synchronized fun connected() = socket != null

    @Synchronized fun watch(players: Set<UUID>) {
        val ids = players.map { it.toString().replace("-", "") }.sorted().joinToString(",")
        if (ids != subscription) {
            subscription = ids
            socket?.let { subscribe(it) }
        }
        if (socket != null || connecting || System.currentTimeMillis() < retryAt) return
        connecting = true
        val attempt = epoch
        http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(8))
            .buildAsync(uri, object : WebSocket.Listener {
                override fun onText(ws: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                    changed.set(true)
                    ws.request(1)
                    return null
                }
                override fun onError(ws: WebSocket, error: Throwable) = lost(ws)
                override fun onClose(ws: WebSocket, code: Int, reason: String): CompletionStage<*>? {
                    lost(ws)
                    return null
                }
            }).whenComplete { ws, failure ->
                synchronized(this) {
                    if (attempt != epoch) ws?.abort()
                    else {
                        connecting = false
                        if (failure != null || ws.isInputClosed) retryAt = System.currentTimeMillis() + 15000
                        else {
                            socket = ws
                            subscribe(ws)
                        }
                    }
                }
            }
    }

    private fun subscribe(ws: WebSocket) {
        ws.sendText(subscription, true).whenComplete { _, error -> if (error != null) lost(ws) }
    }

    @Synchronized private fun lost(ws: WebSocket) {
        if (ws != socket) return
        socket = null
        retryAt = System.currentTimeMillis() + 15000
        ws.abort()
    }

    @Synchronized fun close() {
        epoch++
        connecting = false
        socket?.abort()
        socket = null
        subscription = ""
    }
}
