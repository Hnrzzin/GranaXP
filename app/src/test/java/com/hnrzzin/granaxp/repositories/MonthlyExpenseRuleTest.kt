package com.hnrzzin.granaxp.repositories

import com.google.firebase.Timestamp
import com.hnrzzin.granaxp.model.BudgetModel
import com.hnrzzin.granaxp.model.BudgetPlanType
import java.util.Calendar
import java.util.GregorianCalendar
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.Assert.assertEquals

class MonthlyExpenseRuleTest {
    private fun day(year: Int, month: Int, day: Int): Calendar = GregorianCalendar(year, month - 1, day, 12, 0)
    private fun stamp(year: Int, month: Int, day: Int) = Timestamp(day(year, month, day).time)

    @Test fun fixedExpenseIsDueOncePerMonthFromItsDueDay() {
        val rent = BudgetModel(type = BudgetPlanType.FIXO, limitAmount = 900.0, dueDay = 10)
        assertFalse(rent.isMonthlyExpenseDue(day(2026, 12, 9)))
        assertTrue(rent.isMonthlyExpenseDue(day(2026, 12, 10)))
        assertFalse(rent.copy(lastPaymentDate = stamp(2026, 12, 10)).isMonthlyExpenseDue(day(2026, 12, 31)))
        assertTrue(rent.copy(lastPaymentDate = stamp(2025, 12, 10)).isMonthlyExpenseDue(day(2026, 12, 10)))
    }

    @Test fun dueDayBeyondTheMonthFallsOnItsLastDay() {
        val rent = BudgetModel(type = BudgetPlanType.FIXO, limitAmount = 900.0, dueDay = 31)
        assertFalse(rent.isMonthlyExpenseDue(day(2026, 4, 29)))
        assertTrue(rent.isMonthlyExpenseDue(day(2026, 4, 30)))
        assertTrue(rent.isMonthlyExpenseDue(day(2026, 2, 28)))
        assertFalse(rent.isMonthlyExpenseDue(day(2028, 2, 28)))
        assertTrue(rent.isMonthlyExpenseDue(day(2028, 2, 29)))
        assertFalse(rent.isMonthlyExpenseDue(day(2026, 12, 30)))
        assertTrue(rent.isMonthlyExpenseDue(day(2026, 12, 31)))
        assertFalse(rent.copy(lastPaymentDate = stamp(2026, 4, 30)).isMonthlyExpenseDue(day(2026, 4, 30)))
        assertTrue(rent.copy(dueDay = 30).isMonthlyExpenseDue(day(2026, 12, 30)))
    }

    @Test fun fixedExpenseRecoversTheMonthsWithoutPosting() {
        val rent = BudgetModel(type = BudgetPlanType.FIXO, limitAmount = 900.0, dueDay = 31,
            lastPaymentDate = stamp(2026, 11, 30))
        val now = day(2027, 3, 31)
        val dates = rent.pendingExpenseDates(now)
        assertEquals(listOf(stamp(2026, 12, 31), stamp(2027, 1, 31), stamp(2027, 2, 28), stamp(2027, 3, 31)), dates)
        assertEquals(emptyList<Timestamp>(), rent.copy(lastPaymentDate = dates.last()).pendingExpenseDates(now))
    }

    @Test fun recoveringAMissedMonthStillLeavesTheCurrentOneForItsDueDay() {
        val rent = BudgetModel(type = BudgetPlanType.FIXO, limitAmount = 900.0, dueDay = 10,
            lastPaymentDate = stamp(2026, 10, 10))
        val missed = rent.pendingExpenseDates(day(2026, 12, 5))
        assertEquals(listOf(stamp(2026, 11, 10)), missed)
        val updated = rent.copy(lastPaymentDate = missed.last())
        assertEquals(emptyList<Timestamp>(), updated.pendingExpenseDates(day(2026, 12, 9)))
        assertEquals(listOf(stamp(2026, 12, 10)), updated.pendingExpenseDates(day(2026, 12, 10)))
    }

    @Test fun onlyFixedExpensesWithAPreviousPaymentAreRecovered() {
        val now = day(2026, 12, 20)
        val neverPaid = BudgetModel(type = BudgetPlanType.FIXO, limitAmount = 900.0, dueDay = 10)
        assertEquals(listOf(stamp(2026, 12, 20)), neverPaid.pendingExpenseDates(now))
        val food = BudgetModel(type = BudgetPlanType.VARIAVEL, limitAmount = 500.0, lastClosedMonth = stamp(2026, 8, 1))
        assertEquals(listOf(stamp(2026, 12, 20)), food.pendingExpenseDates(now))
        val clockWasAhead = neverPaid.copy(lastPaymentDate = stamp(2027, 5, 10))
        assertEquals(listOf(stamp(2026, 12, 20)), clockWasAhead.pendingExpenseDates(now))
    }

    @Test fun variableExpenseClosesWhenTheReferenceMonthChanges() {
        val food = BudgetModel(type = BudgetPlanType.VARIAVEL, limitAmount = 500.0,
            lastClosedMonth = stamp(2026, 12, 31))
        assertFalse(food.isMonthlyExpenseDue(day(2026, 12, 31)))
        assertTrue(food.isMonthlyExpenseDue(day(2027, 1, 1)))
        assertFalse(food.copy(limitAmount = 0.0).isMonthlyExpenseDue(day(2027, 1, 1)))
    }
}
