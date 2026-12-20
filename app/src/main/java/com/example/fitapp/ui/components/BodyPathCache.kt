package com.example.fitapp.ui.components

import android.util.Log
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.PathParser
import java.util.concurrent.ConcurrentHashMap

/**
 * Parses BodyPathData's raw "d" strings into Compose [Path] objects once and
 * reuses them — avoids re-parsing SVG path data on every recomposition/tap.
 */
object BodyPathCache {
    private val cache = ConcurrentHashMap<String, Path>()

    /** Count of "d" strings that failed to parse on the most recent [resolve] call. */
    var lastFailureCount: Int = 0
        private set

    private fun pathFor(d: String): Path? {
        cache[d]?.let { return it }
        return try {
            val p = PathParser().parsePathString(d).toPath()
            cache[d] = p
            p
        } catch (e: Exception) {
            Log.e("BodyPathCache", "Failed to parse path (len=${d.length}): ${e.message}")
            null
        }
    }

    fun resolve(paths: List<BPath>): List<Pair<Path, PStyle>> {
        var failures = 0
        val out = paths.mapNotNull { bp ->
            val p = pathFor(bp.d)
            if (p == null) {
                failures++
                null
            } else {
                p to bp.style
            }
        }
        lastFailureCount = failures
        return out
    }
}
