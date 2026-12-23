package com.hnrzzin.granaxp.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class InputMasksTest {
    @Test fun editingAnAmountNeverLosesACent() {
        for (cents in 0L..200_000L) {
            assertEquals(cents.toString(), amountToRawDigits(rawDigitsToAmount(cents.toString())))
        }
    }

    @Test fun largestTypedAmountStaysWithinTheRulesLimit() {
        val typed = filterAmountDigits("R$ " + "9".repeat(30))
        assertEquals(999_999_999_999.99, rawDigitsToAmount(typed), 0.001)
        assertEquals(typed, amountToRawDigits(rawDigitsToAmount(typed)))
    }

    @Test fun currencyIsBrazilianRegardlessOfDeviceLocale() {
        assertEquals("R$ 1.234,50", formatCurrency(1234.5).replace('\u00a0', ' '))
    }
}
