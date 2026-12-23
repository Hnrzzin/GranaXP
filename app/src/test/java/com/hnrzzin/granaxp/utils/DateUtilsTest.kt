package com.hnrzzin.granaxp.utils

import java.util.GregorianCalendar
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DateUtilsTest {
    @Test fun aDueDateIsOnlyPastAfterItsDayEnds() {
        val dueDate = GregorianCalendar(2026, 11, 23).time
        assertTrue(DateUtils.isTodayOrLater(dueDate, GregorianCalendar(2026, 11, 23, 23, 59)))
        assertFalse(DateUtils.isTodayOrLater(dueDate, GregorianCalendar(2026, 11, 24, 0, 0)))
    }
}
