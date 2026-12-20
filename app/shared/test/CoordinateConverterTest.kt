package org.example.demo

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CoordinateConverterTest {
    private fun createConverter() = CoordinateConverter(
        xMin = -2.0,
        xMax = 2.0,
        yMin = -2.0,
        yMax = 2.0,
        width = 800f,
        height = 600f,
    )

    @Test
    fun `zoomAt keeps cursor anchor at same screen position`() {
        val cc = createConverter()
        val cursor = Offset(600f, 150f)
        val anchorBefore = cc.toCartesianPoint(ScreenPoint(cursor))

        cc.zoomAt(cursor, 0.5)
        val anchorAfter = cc.toCartesianPoint(ScreenPoint(cursor))

        assertEquals(2.0, cc.xMax - cc.xMin, absoluteTolerance = 1e-9)
        assertEquals(2.0, cc.yMax - cc.yMin, absoluteTolerance = 1e-9)
        assertEquals(anchorBefore.x, anchorAfter.x, absoluteTolerance = 1e-9)
        assertEquals(anchorBefore.y, anchorAfter.y, absoluteTolerance = 1e-9)
    }

    @Test
    fun `zoomToSelection zooms into dragged rectangle`() {
        val cc = createConverter()
        cc.zoomToSelection(Offset(200f, 150f), Offset(600f, 450f), zoomIn = true)

        assertEquals(-1.0, cc.xMin, absoluteTolerance = 1e-9)
        assertEquals(1.0, cc.xMax, absoluteTolerance = 1e-9)
        assertEquals(1.0, cc.yMax, absoluteTolerance = 1e-9)
        assertEquals(-1.0, cc.yMin, absoluteTolerance = 1e-9)
    }

    @Test
    fun `zoomToSelection zooms out around selection center`() {
        val cc = createConverter()
        cc.zoomToSelection(Offset(200f, 150f), Offset(600f, 450f), zoomIn = false)

        assertEquals(8.0, cc.xMax - cc.xMin, absoluteTolerance = 1e-9)
        assertEquals(8.0, cc.yMax - cc.yMin, absoluteTolerance = 1e-9)
        assertEquals(0.0, (cc.xMin + cc.xMax) / 2, absoluteTolerance = 1e-9)
        assertEquals(0.0, (cc.yMin + cc.yMax) / 2, absoluteTolerance = 1e-9)
    }

    @Test
    fun `tiny drag is ignored and zoom is clamped`() {
        val cc = createConverter()
        cc.zoomToSelection(Offset(100f, 100f), Offset(104f, 104f), zoomIn = true)
        assertEquals(4.0, cc.xMax - cc.xMin, absoluteTolerance = 1e-9)

        cc.zoomAt(Offset(400f, 300f), 1e-12)
        assertEquals(CoordinateConverter.MIN_SPAN, cc.xMax - cc.xMin, absoluteTolerance = 1e-12)

        cc.zoomAt(Offset(400f, 300f), 1e12)
        assertEquals(CoordinateConverter.MAX_SPAN, cc.xMax - cc.xMin, absoluteTolerance = 1e-6)
    }

    @Test
    fun `resetViewport restores initial bounds`() {
        val cc = createConverter()
        cc.zoomToSelection(Offset(200f, 150f), Offset(600f, 450f), zoomIn = true)
        cc.resetViewport()

        assertEquals(-2.0, cc.xMin, absoluteTolerance = 1e-9)
        assertEquals(2.0, cc.xMax, absoluteTolerance = 1e-9)
        assertEquals(-2.0, cc.yMin, absoluteTolerance = 1e-9)
        assertEquals(2.0, cc.yMax, absoluteTolerance = 1e-9)
        assertTrue(cc.width > 0f && cc.height > 0f)
    }
}
