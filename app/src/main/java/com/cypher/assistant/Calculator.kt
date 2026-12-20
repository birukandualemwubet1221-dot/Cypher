package com.cypher.assistant

object Calculator {

    fun evaluate(expression: String): String? {
        val match = Regex(
            """^\s*(-?\d+(?:\.\d+)?)\s*([+\-*/×÷])\s*(-?\d+(?:\.\d+)?)\s*$"""
        ).matchEntire(expression) ?: return null

        val first = match.groupValues[1].toDoubleOrNull() ?: return null
        val second = match.groupValues[3].toDoubleOrNull() ?: return null

        val value = when (match.groupValues[2]) {
            "+" -> first + second
            "-" -> first - second
            "*", "×" -> first * second
            "/", "÷" -> {
                if (second == 0.0) return "Cannot divide by zero."
                first / second
            }
            else -> return null
        }

        if (!value.isFinite()) return "Result is out of range."

        return if (
            value % 1.0 == 0.0 &&
            kotlin.math.abs(value) < 9.0E15
        ) {
            value.toLong().toString()
        } else {
            value.toString()
        }
    }
}
