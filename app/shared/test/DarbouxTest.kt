package org.example.demo

import kotlinx.coroutines.test.runTest
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DarbouxTest {
    @Test
    fun `sums bound exact integral on positive interval`() {
        val result = calculateDarbouxSequential(0.0, PI / 2, partitions = 100, samples = 100)
        val exact = sin(PI / 2) - sin(0.0)

        assertTrue(result.lowerSum <= exact)
        assertTrue(exact <= result.upperSum)
        assertEquals(exact, result.lowerSum, absoluteTolerance = 0.01)
        assertEquals(exact, result.upperSum, absoluteTolerance = 0.01)
    }

    @Test
    fun `sums bound exact integral on negative interval`() {
        val result = calculateDarbouxSequential(PI, 3 * PI / 2, partitions = 100, samples = 100)
        val exact = sin(3 * PI / 2) - sin(PI)

        assertTrue(result.lowerSum <= exact)
        assertTrue(exact <= result.upperSum)
        assertEquals(exact, result.lowerSum, absoluteTolerance = 0.01)
        assertEquals(exact, result.upperSum, absoluteTolerance = 0.01)
    }

    @Test
    fun `concurrent calculation matches sequential calculation`() = runTest {
        val sequential = calculateDarbouxSequential(-2.0, 2.0, partitions = 200, samples = 50)
        val concurrent = calculateDarbouxConcurrent(-2.0, 2.0, partitions = 200, samples = 50)

        assertEquals(sequential.lowerSum, concurrent.lowerSum, absoluteTolerance = 1e-9)
        assertEquals(sequential.upperSum, concurrent.upperSum, absoluteTolerance = 1e-9)
        assertEquals(sequential.lowerHeights.size, concurrent.lowerHeights.size)
        assertEquals(sequential.upperHeights.size, concurrent.upperHeights.size)
    }
}
