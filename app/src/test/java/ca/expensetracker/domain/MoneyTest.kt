package ca.expensetracker.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MoneyTest {
    @Test fun parsesCadCentsExactly() {
        assertEquals(1234L, Money.toCents("12.34"))
        assertEquals(100L, Money.toCents("1"))
        assertEquals(1L, Money.toCents("0.01"))
    }

    @Test fun rejectsInvalidAmounts() {
        assertThrows(IllegalArgumentException::class.java) { Money.toCents("abc") }
        assertThrows(IllegalArgumentException::class.java) { Money.toCents("0") }
        assertThrows(IllegalArgumentException::class.java) { Money.toCents("-2") }
        assertThrows(IllegalArgumentException::class.java) { Money.toCents("1.999") }
    }

    @Test fun netIsIntegerArithmetic() {
        assertEquals(250L, Money.netCents(1000, 750))
        assertEquals(-50L, Money.netCents(100, 150))
    }
}
