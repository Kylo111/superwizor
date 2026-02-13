package com.watchbridge.tools.impl

import com.watchbridge.tools.Tool
import com.watchbridge.tools.ToolContext
import com.watchbridge.tools.ToolResult
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Calculator tool — evaluates mathematical expressions.
 * Uses simple manual parsing for safety (no ScriptEngine on Android).
 */
class CalculatorTool : Tool {
    override val name = "calculate"
    override val description = "Oblicza wyrażenie matematyczne. Obsługuje: +, -, *, /, ^, (), sqrt(), sin(), cos(), tan(), log(), abs()."
    override val parametersSchema = """{"type":"object","properties":{"expression":{"type":"string","description":"Wyrażenie matematyczne do obliczenia, np. '(2 + 3) * 4 / 2'"}},"required":["expression"]}"""

    override suspend fun execute(arguments: String, context: ToolContext): ToolResult {
        return try {
            val args = Json.parseToJsonElement(arguments).jsonObject
            val expression = args["expression"]?.jsonPrimitive?.content
                ?: return ToolResult.failure("Brak wyrażenia")

            val result = evaluateExpression(expression)

            // Format nicely
            val formatted = if (result == result.toLong().toDouble()) {
                result.toLong().toString()
            } else {
                String.format("%.6f", result).trimEnd('0').trimEnd('.')
            }

            ToolResult.success("$expression = $formatted")
        } catch (e: Exception) {
            ToolResult.failure("Błąd obliczenia: ${e.message}")
        }
    }

    /**
     * Simple recursive descent parser for math expressions.
     * Supports: +, -, *, /, ^, (), sqrt, sin, cos, tan, log, abs, pi, e
     */
    private fun evaluateExpression(expr: String): Double {
        val cleanExpr = expr
            .replace(" ", "")
            .replace("π", "3.14159265358979")
            .replace("pi", "3.14159265358979")
            .lowercase()

        val parser = ExprParser(cleanExpr)
        val result = parser.parseExpression()
        if (parser.pos < parser.input.length) {
            throw IllegalArgumentException("Unexpected character at position ${parser.pos}: '${parser.input[parser.pos]}'")
        }
        return result
    }

    private class ExprParser(val input: String) {
        var pos = 0

        fun parseExpression(): Double {
            var result = parseTerm()
            while (pos < input.length) {
                when (input[pos]) {
                    '+' -> { pos++; result += parseTerm() }
                    '-' -> { pos++; result -= parseTerm() }
                    else -> break
                }
            }
            return result
        }

        private fun parseTerm(): Double {
            var result = parseFactor()
            while (pos < input.length) {
                when (input[pos]) {
                    '*' -> { pos++; result *= parseFactor() }
                    '/' -> { pos++; val d = parseFactor(); if (d == 0.0) throw ArithmeticException("Division by zero"); result /= d }
                    else -> break
                }
            }
            return result
        }

        private fun parseFactor(): Double {
            val base = parseUnary()
            return if (pos < input.length && input[pos] == '^') {
                pos++
                val exp = parseFactor() // right-associative
                Math.pow(base, exp)
            } else base
        }

        private fun parseUnary(): Double {
            return when {
                pos < input.length && input[pos] == '-' -> { pos++; -parseAtom() }
                pos < input.length && input[pos] == '+' -> { pos++; parseAtom() }
                else -> parseAtom()
            }
        }

        private fun parseAtom(): Double {
            // Parentheses
            if (pos < input.length && input[pos] == '(') {
                pos++ // skip (
                val result = parseExpression()
                if (pos < input.length && input[pos] == ')') pos++
                return result
            }

            // Functions
            for (fn in listOf("sqrt", "sin", "cos", "tan", "log", "abs", "ln")) {
                if (input.startsWith(fn, pos)) {
                    pos += fn.length
                    if (pos < input.length && input[pos] == '(') {
                        pos++
                        val arg = parseExpression()
                        if (pos < input.length && input[pos] == ')') pos++
                        return when (fn) {
                            "sqrt" -> Math.sqrt(arg)
                            "sin" -> Math.sin(Math.toRadians(arg))
                            "cos" -> Math.cos(Math.toRadians(arg))
                            "tan" -> Math.tan(Math.toRadians(arg))
                            "log" -> Math.log10(arg)
                            "ln" -> Math.log(arg)
                            "abs" -> Math.abs(arg)
                            else -> throw IllegalArgumentException("Unknown function: $fn")
                        }
                    }
                }
            }

            // Constants
            if (input.startsWith("e", pos) && (pos + 1 >= input.length || !input[pos + 1].isLetterOrDigit())) {
                pos++
                return Math.E
            }

            // Number
            val start = pos
            while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) pos++
            if (start == pos) throw IllegalArgumentException("Expected number at position $pos")
            return input.substring(start, pos).toDouble()
        }
    }
}
