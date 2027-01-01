package io.github.mohamedxyz.prayercounter

import io.github.mohamedxyz.prayercounter.data.SensorMode
import io.github.mohamedxyz.prayercounter.domain.LightClassifier
import io.github.mohamedxyz.prayercounter.domain.Prayer
import io.github.mohamedxyz.prayercounter.domain.RakahCount
import io.github.mohamedxyz.prayercounter.domain.SajdaDetector
import io.github.mohamedxyz.prayercounter.sensor.CounterEngine
import io.github.mohamedxyz.prayercounter.sensor.SensorTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CounterTest {
    /** Plays back (covered, milliseconds) steps, sampled like the real app, and counts sajdas. */
    private fun play(vararg steps: Pair<Boolean, Long>): Int {
        val detector = SajdaDetector()
        var time = 0L
        var count = 0
        for ((covered, length) in steps) {
            val end = time + length
            while (time < end) {
                if (detector.update(covered, time)) count++
                time += 100
            }
        }
        return count
    }

    private fun prayer(rakats: Int, sajda: Long, sit: Long, stand: Long): Array<Pair<Boolean, Long>> =
        (1..rakats).flatMap { listOf(false to stand, true to sajda, false to sit, true to sajda) }
            .plus(false to 20_000L).toTypedArray()

    @Test fun `counts every prayer length`() {
        for (rakats in 2..4) assertEquals(rakats * 2, play(*prayer(rakats, 5_000, 3_000, 30_000)))
    }

    @Test fun `counts a very fast prayer`() {
        assertEquals(8, play(*prayer(4, 1_200, 1_000, 6_000)))
    }

    @Test fun `ignores a hand passing over`() {
        assertEquals(2, play(false to 2_000, true to 300, false to 20_000, true to 4_000, false to 3_000, true to 4_000, false to 5_000))
    }

    @Test fun `a head shifting during sajda is still one sajda`() {
        assertEquals(1, play(false to 5_000, true to 2_000, false to 400, true to 2_000, false to 300, true to 1_000, false to 5_000))
    }

    @Test fun `a hand still covering the phone at the start is not a sajda`() {
        assertEquals(1, play(true to 8_000, false to 20_000, true to 4_000, false to 5_000))
    }

    @Test fun `counts on rising, not while still down`() {
        val d = SajdaDetector()
        for (t in 0L..2_000 step 100) assertFalse(d.update(false, t))
        for (t in 2_100L..9_000 step 100) assertFalse(d.update(true, t))
        assertTrue(d.inSajda)
        assertTrue((9_100L..10_000 step 100).any { d.update(false, it) })
    }

    @Test fun `rakah number moves after the second sajda`() {
        var c = RakahCount(4)
        val seen = mutableListOf(c.rakah)
        repeat(8) { c = c.plus(1); seen += c.rakah }
        assertEquals(listOf(1, 1, 2, 2, 3, 3, 4, 4, 4), seen)
        assertTrue(c.finished)
        assertEquals(c, c.plus(1))
    }

    @Test fun `announces the final rakah exactly once`() {
        for (target in 2..4) {
            var c = RakahCount(target)
            var announced = 0
            repeat(target * 2) { val next = c.plus(1); if (next.entersFinal(c)) announced++; c = next }
            assertEquals(1, announced)
        }
        val back = RakahCount(4, sajdas = 7)
        assertFalse(back.plus(-1).entersFinal(back))
    }

    @Test fun `travel shortens only four-rakah prayers`() {
        assertEquals(listOf(2, 4, 4, 3, 4), Prayer.entries.map { it.rakats(false) })
        assertEquals(listOf(2, 2, 2, 3, 2), Prayer.entries.map { it.rakats(true) })
    }

    @Test fun `light falls back to clear only when it is clearly brighter`() {
        val light = LightClassifier(100f)
        assertFalse(light.update(60f))
        assertTrue(light.update(40f))
        assertTrue(light.update(60f))
        assertFalse(light.update(80f))
    }

    @Test fun `light follows a slow sunset without inventing a sajda`() {
        val light = LightClassifier(200f)
        var lux = 200f
        repeat(2_000) { lux *= 0.9985f; assertFalse(light.update(lux)) }
    }

    @Test fun `near works for on-off and measuring sensors`() {
        assertTrue(CounterEngine.isNear(0f, 5f))
        assertFalse(CounterEngine.isNear(5f, 5f))
        assertTrue(CounterEngine.isNear(0f, 1f))
        assertFalse(CounterEngine.isNear(1f, 1f))
        assertFalse(CounterEngine.isNear(40f, 100f))
    }

    @Test fun `sensor test picks the best sensor that worked`() {
        assertEquals(SensorMode.PROXIMITY, SensorTest.choose(3, 3, true))
        assertEquals(SensorMode.LIGHT, SensorTest.choose(0, 3, true))
        assertEquals(SensorMode.TAP, SensorTest.choose(0, 3, false))
        assertEquals("a flickering sensor is not trusted", SensorMode.LIGHT, SensorTest.choose(20, 3, true))
        assertEquals(SensorMode.TAP, SensorTest.choose(0, 0, true))
    }
}
