package gg.floyd.features.impl.cosmetic

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import java.util.HexFormat
import kotlin.math.min
import kotlin.math.sqrt

/** Network capes contain just sampled ARGB pixels and frame timing. No paths, URLs or image metadata. */
internal object CapePixels {
    const val MAX_BYTES = 6 + 64 * 2 + 65536 * 4
    data class Frames(val width: Int, val height: Int, val delays: IntArray, val pixels: List<IntArray>)

    fun encode(width: Int, height: Int, delays: IntArray, pixel: (Int, Int, Int) -> Int): String {
        require(width > 0 && height > 0 && delays.isNotEmpty())
        val count = min(64, delays.size)
        val scale = minOf(1.0, 256.0 / maxOf(width, height), sqrt(65536.0 / count / width / height))
        val w = (width * scale).toInt().coerceAtLeast(1)
        val h = (height * scale).toInt().coerceAtLeast(1)
        val out = ByteBuffer.allocate(6 + count * (2 + w * h * 4))
        out.putShort(w.toShort()).putShort(h.toShort()).putShort(count.toShort())
        repeat(count) { i ->
            val frame = i * delays.size / count
            val end = (i + 1) * delays.size / count
            val duration = (frame until end).sumOf { delays[it].toLong() }.coerceIn(10L, 65535L)
            out.putShort(duration.toShort())
            for (y in 0 until h) for (x in 0 until w) {
                val argb = pixel(frame, ((x + .5) * width / w).toInt(), ((y + .5) * height / h).toInt())
                out.putInt(if (argb ushr 24 == 0) 0 else argb)
            }
        }
        return Base64.getEncoder().encodeToString(out.array())
    }

    fun id(bytes: ByteArray): String = HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256").digest(Base64.getEncoder().encode(bytes))
    )

    fun decode(bytes: ByteArray): Frames {
        require(bytes.size in 6..MAX_BYTES)
        val input = ByteBuffer.wrap(bytes)
        fun u16() = input.short.toInt() and 65535
        val w = u16()
        val h = u16()
        val n = u16()
        require(w in 1..256 && h in 1..256 && n in 1..64 && w * h * n <= 65536)
        require(input.remaining() == n * (2 + w * h * 4))
        val delays = IntArray(n)
        val frames = List(n) { i ->
            delays[i] = u16().coerceAtLeast(10)
            IntArray(w * h) { input.int }
        }
        return Frames(w, h, delays, frames)
    }
}
