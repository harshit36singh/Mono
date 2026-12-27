package com.mono.launcher.wallpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrostTest {
    private fun grey(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    @Test fun `flat colour stays the same`() {
        val px = IntArray(12 * 20) { grey(120) }
        boxBlur(px, 12, 20, 4)
        assertTrue(px.all { it == grey(120) })
    }

    @Test fun `a hard edge becomes a smooth ramp`() {
        val px = IntArray(20 * 10) { if (it % 20 < 10) grey(0) else grey(200) }
        boxBlur(px, 20, 10, 3)
        val row = (0 until 20).map { px[5 * 20 + it] and 0xFF }
        assertEquals(row.sorted(), row)
        assertEquals(0, row.first())
        assertEquals(200, row.last())
        assertTrue(row[9] in 1..199 && row[10] in 1..199)
    }

    @Test fun `tall screens crop the sides evenly`() {
        val fit = centerCrop(240, 430, 1080, 2400)
        assertEquals(0f, fit.top, 0.01f)
        assertEquals(2400f, fit.height, 0.01f)
        assertEquals(1080f, fit.left * 2 + fit.width, 0.01f)
        assertTrue(fit.left < 0f)
    }

    @Test fun `wide screens crop top and bottom evenly`() {
        val fit = centerCrop(240, 430, 1600, 2000)
        assertEquals(0f, fit.left, 0.01f)
        assertEquals(2000f, fit.top * 2 + fit.height, 0.01f)
    }
}
