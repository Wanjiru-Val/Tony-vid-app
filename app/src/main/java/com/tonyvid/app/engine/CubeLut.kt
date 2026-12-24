package com.tonyvid.app.engine

import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.SingleColorLut
import java.io.File

/** Reads Adobe/Resolve .cube 3D lookup tables. */
object CubeLut {
    /** Parses a .cube file into Media3's cube layout: [red][green][blue] → ARGB. */
    fun parse(text: String): Array<Array<IntArray>> {
        var size = 0
        val values = ArrayList<Int>()
        var domainMin = floatArrayOf(0f, 0f, 0f)
        var domainMax = floatArrayOf(1f, 1f, 1f)
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val parts = line.split(Regex("\\s+"))
            when (parts[0].uppercase()) {
                "LUT_3D_SIZE" -> size = parts[1].toInt()
                "DOMAIN_MIN" -> domainMin = floatArrayOf(parts[1].toFloat(), parts[2].toFloat(), parts[3].toFloat())
                "DOMAIN_MAX" -> domainMax = floatArrayOf(parts[1].toFloat(), parts[2].toFloat(), parts[3].toFloat())
                "TITLE", "LUT_1D_SIZE", "LUT_1D_INPUT_RANGE", "LUT_3D_INPUT_RANGE" -> require(parts[0].uppercase() != "LUT_1D_SIZE") { "1D LUTs aren't supported." }
                else -> if (parts.size >= 3 && parts[0].first().let { it.isDigit() || it == '-' || it == '.' }) {
                    fun channel(i: Int) = (((parts[i].toFloat() - domainMin[i]) / (domainMax[i] - domainMin[i])).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                    values += (0xFF shl 24) or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
                }
            }
        }
        require(size in 2..128) { "Missing or unsupported LUT_3D_SIZE." }
        require(values.size == size * size * size) { "Expected ${size * size * size} entries, found ${values.size}." }
        // In .cube files red changes fastest, then green, then blue.
        return Array(size) { r -> Array(size) { g -> IntArray(size) { b -> values[r + g * size + b * size * size] } } }
    }

    private val cache = object : LinkedHashMap<String, Array<Array<IntArray>>>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Array<Array<IntArray>>>) = size > 6
    }

    /** A Media3 effect for the LUT saved at [path], or null if it can't be read. */
    @UnstableApi
    fun effect(path: String): SingleColorLut? = runCatching {
        val cube = synchronized(cache) { cache.getOrPut(path) { parse(File(path).readText()) } }
        SingleColorLut.createFromCube(cube)
    }.getOrNull()
}
