package com.studytimer.app.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ClockBackgroundFramingTest {
    @Test
    fun fitShowsWidePhotoAndFillCanRevealItsEdges() {
        val fit = ClockBackgroundFraming(fill = false)
        assertEquals(ClockBackgroundLayout(0.25f, 0f, 750f), fit.layout(2400, 600, 600, 900))

        val fill = ClockBackgroundFraming()
        val layout = fill.layout(2400, 600, 600, 900)
        assertEquals(ClockBackgroundLayout(1.5f, -3000f, 0f), layout)
        assertEquals(0f, fill.pan(4000f, 50f, layout).horizontal)
        assertEquals(1f, fill.pan(-4000f, 50f, layout).horizontal)
        assertEquals(0.5f, fill.pan(4000f, 50f, layout).vertical)
    }

    @Test
    fun savedFramingRoundTripsAndOldPhotosUseCenteredFill() {
        val framed = ClockBackgroundFraming(horizontal = 0.2f, vertical = 0.85f)
        assertEquals(framed, ClockBackgroundFraming.decode(framed.encode()))
        assertEquals(ClockBackgroundFraming(fill = false), ClockBackgroundFraming.decode("fit"))
        assertEquals(ClockBackgroundFraming(), ClockBackgroundFraming.decode(null))
        assertEquals(ClockBackgroundFraming(vertical = 1f), ClockBackgroundFraming.decode("fill,NaN,4"))
    }
}
