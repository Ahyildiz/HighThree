package edu.itu.softsensors.highthree.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FpsRangePickerTest {
    @Test fun prefersFixed30() {
        assertEquals(30 to 30, FpsRangePicker.pick(listOf(15 to 15, 7 to 30, 15 to 30, 30 to 30, 60 to 60)))
    }

    @Test fun noFixed30TakesHighestLowerBoundAt30() {
        assertEquals(15 to 30, FpsRangePicker.pick(listOf(7 to 30, 15 to 30, 15 to 15, 24 to 24)))
    }

    @Test fun onlyAbove30TakesClosest() {
        assertEquals(60 to 60, FpsRangePicker.pick(listOf(60 to 60, 120 to 120)))
    }

    @Test fun empty() = assertNull(FpsRangePicker.pick(emptyList()))
}
