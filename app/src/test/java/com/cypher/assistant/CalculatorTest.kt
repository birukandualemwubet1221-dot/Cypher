package com.cypher.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalculatorTest {

    @Test
    fun addsWholeNumbers() {
        assertEquals("5", Calculator.evaluate("2+3"))
    }

    @Test
    fun dividesToDecimal() {
        assertEquals("2.5", Calculator.evaluate("10 / 4"))
    }

    @Test
    fun multipliesNegativeNumbers() {
        assertEquals("-12", Calculator.evaluate("-3 * 4"))
    }

    @Test
    fun handlesDivisionByZero() {
        assertEquals("Cannot divide by zero.", Calculator.evaluate("5/0"))
    }

    @Test
    fun ignoresNonMath() {
        assertNull(Calculator.evaluate("hello there"))
    }
}
