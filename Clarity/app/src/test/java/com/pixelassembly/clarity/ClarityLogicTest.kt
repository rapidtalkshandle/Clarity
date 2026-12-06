package com.pixelassembly.clarity

import com.pixelassembly.clarity.data.local.AdultDomainBlocklist
import com.pixelassembly.clarity.data.model.ScheduleBlock
import com.pixelassembly.clarity.data.model.ScheduleType
import com.pixelassembly.clarity.data.model.TimeMadeReal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClarityLogicTest {

    @Test
    fun timeMadeReal_calculatesDaysBooksWorkoutsAndLessons() {
        // 120 min/day * 365 = 730 hours/year = 30.416 days/year
        val result = TimeMadeReal.fromDailyMinutes(120)
        assertEquals(30.416, result.daysPerYear, 0.05)
        assertEquals(146, result.booksPerYear)     // 730 / 5
        assertEquals(973, result.workoutsPerYear)  // 730 / 0.75
        assertEquals(1460, result.lessonsPerYear)  // 730 / 0.5
    }

    @Test
    fun adultDomainBlocklist_matchesMaintainedAndCustomDomains() {
        assertNotNull(AdultDomainBlocklist.matchesAdultFilter("https://www.pornhub.com/video"))
        assertNotNull(AdultDomainBlocklist.matchesAdultFilter("m.xvideos.com"))
        assertNull(AdultDomainBlocklist.matchesAdultFilter("https://developer.android.com"))

        assertTrue(AdultDomainBlocklist.matchesDomain("https://old.reddit.com/r/kotlin", "reddit.com"))
        assertFalse(AdultDomainBlocklist.matchesDomain("https://kotlinlang.org", "reddit.com"))
    }

    @Test
    fun scheduleBlock_handlesOvernightSleepWindow() {
        val sleep = ScheduleBlock(
            id = 1L,
            name = "Sleep",
            type = ScheduleType.SLEEP,
            startMinuteOfDay = 22 * 60 + 30, // 22:30
            endMinuteOfDay = 7 * 60,         // 07:00
            daysMask = 0b1111111,
            isEnabled = true,
            isStrict = true
        )

        assertTrue(sleep.isActiveNow(23 * 60, 0))
        assertTrue(sleep.isActiveNow(2 * 60, 0))
        assertFalse(sleep.isActiveNow(7 * 60, 0))
        assertFalse(sleep.isActiveNow(14 * 60, 0))
    }
}
