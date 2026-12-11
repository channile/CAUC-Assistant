package com.cauc.campus

import org.junit.Assert.assertEquals
import org.junit.Test

class GreetingTest {
    @Test fun greetingChangesAtEachTimeOfDay() {
        val greetings = mapOf(
            0 to R.string.greeting_night, 4 to R.string.greeting_night,
            5 to R.string.greeting_morning, 10 to R.string.greeting_morning,
            11 to R.string.greeting_noon, 13 to R.string.greeting_noon,
            14 to R.string.greeting_afternoon, 17 to R.string.greeting_afternoon,
            18 to R.string.greeting_evening, 23 to R.string.greeting_evening,
        )
        greetings.forEach { (hour, expected) -> assertEquals(expected, greetingForHour(hour)) }
    }
}
