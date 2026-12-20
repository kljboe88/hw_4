package org.example.demo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.min
import kotlin.time.TimeSource

fun f(x: Double): Double = kotlin.math.cos(x)

data class SegmentExtrema(val min: Double, val max: Double)

data class DarbouxResult(
    val lowerSum: Double,
    val upperSum: Double,
    val lowerHeights: List<Double>,
    val upperHeights: List<Double>,
    val xMin: Double,
    val dx: Double,
    val elapsedMillis: Double,
)

fun findSegmentExtrema(a: Double, b: Double, samples: Int): SegmentExtrema {
    var minY = Double.POSITIVE_INFINITY
    var maxY = Double.NEGATIVE_INFINITY
    val safeSamples = samples.coerceAtLeast(1)
    for (j in 0..safeSamples) {
        val x = a + (b - a) * j / safeSamples
        val y = f(x)
        if (y < minY) minY = y
        if (y > maxY) maxY = y
    }
    return SegmentExtrema(minY, maxY)
}

fun calculateDarbouxSequential(
    xMin: Double,
    xMax: Double,
    partitions: Int,
    samples: Int,
): DarbouxResult {
    val n = partitions.coerceAtLeast(1)
    val dx = (xMax - xMin) / n
    val start = TimeSource.Monotonic.markNow()

    val lowerHeights = ArrayList<Double>(n)
    val upperHeights = ArrayList<Double>(n)
    var lowerSum = 0.0
    var upperSum = 0.0

    for (i in 0 until n) {
        val a = xMin + i * dx
        val extrema = findSegmentExtrema(a, a + dx, samples)
        lowerHeights.add(extrema.min)
        upperHeights.add(extrema.max)
        lowerSum += extrema.min * dx
        upperSum += extrema.max * dx
    }

    val elapsed = start.elapsedNow().inWholeNanoseconds / 1_000_000.0
    return DarbouxResult(lowerSum, upperSum, lowerHeights, upperHeights, xMin, dx, elapsed)
}

suspend fun calculateDarbouxConcurrent(
    xMin: Double,
    xMax: Double,
    partitions: Int,
    samples: Int,
    workers: Int = 16,
): DarbouxResult = coroutineScope {
    val n = partitions.coerceAtLeast(1)
    val dx = (xMax - xMin) / n
    val chunkCount = min(n, workers.coerceAtLeast(1))
    val chunkSize = (n + chunkCount - 1) / chunkCount

    val start = TimeSource.Monotonic.markNow()

    val deferredChunks = (0 until n step chunkSize).map { startIndex ->
        async(Dispatchers.Default) {
            val endIndex = min(n, startIndex + chunkSize)
            val chunk = ArrayList<SegmentExtrema>(endIndex - startIndex)
            for (i in startIndex until endIndex) {
                currentCoroutineContext().ensureActive()
                val a = xMin + i * dx
                chunk.add(findSegmentExtrema(a, a + dx, samples))
            }
            chunk
        }
    }

    val chunks = deferredChunks.map { it.await() }
    val elapsed = start.elapsedNow().inWholeNanoseconds / 1_000_000.0

    val lowerHeights = ArrayList<Double>(n)
    val upperHeights = ArrayList<Double>(n)
    var lowerSum = 0.0
    var upperSum = 0.0

    for (chunk in chunks) {
        for (extrema in chunk) {
            lowerHeights.add(extrema.min)
            upperHeights.add(extrema.max)
            lowerSum += extrema.min * dx
            upperSum += extrema.max * dx
        }
    }

    DarbouxResult(lowerSum, upperSum, lowerHeights, upperHeights, xMin, dx, elapsed)
}
