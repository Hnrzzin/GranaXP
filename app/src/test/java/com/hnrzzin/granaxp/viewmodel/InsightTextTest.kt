package com.hnrzzin.granaxp.viewmodel

import org.junit.Assert.assertTrue
import org.junit.Test

class InsightTextTest {
    @Test
    fun praiseRequiresMoneyLeft() {
        assertTrue(insightText(100.0, 99.99).startsWith("Excelente!"))
        assertTrue(insightText(100.0, 100.0).startsWith("Suas despesas"))
        assertTrue(insightText(100.0, 250.0).startsWith("Suas despesas"))
        assertTrue(insightText(0.0, 50.0).startsWith("Suas despesas"))
        assertTrue(insightText(0.0, 0.0).startsWith("Registre"))
    }

    @Test
    fun roundingNoiseIsNotSavings() {
        assertTrue(insightText(0.1 + 0.2, 0.3).startsWith("Suas despesas"))
    }
}
