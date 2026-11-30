package com.capsula.app

import java.math.BigDecimal
import java.math.RoundingMode

/** Calculadora simples: + − × ÷ %, parênteses e vírgula decimal. */
object Calc {
    private class Parser(val s: String) {
        var i = 0
        fun peek() = if (i < s.length) s[i] else '\u0000'

        fun expr(): Double {
            var v = term()
            while (true) {
                v = when (peek()) {
                    '+' -> { i++; v + term() }
                    '-' -> { i++; v - term() }
                    else -> return v
                }
            }
        }

        fun term(): Double {
            var v = factor()
            while (true) {
                v = when (peek()) {
                    '*' -> { i++; v * factor() }
                    '/' -> { i++; val d = factor(); if (d == 0.0) throw ArithmeticException() else v / d }
                    else -> return v
                }
            }
        }

        fun factor(): Double {
            if (peek() == '-') { i++; return -factor() }
            var v: Double
            if (peek() == '(') {
                i++
                v = expr()
                if (peek() == ')') i++
            } else {
                val start = i
                while (peek().isDigit() || peek() == '.') i++
                if (start == i) throw IllegalArgumentException()
                v = s.substring(start, i).toDouble()
            }
            while (peek() == '%') { i++; v /= 100 }
            return v
        }
    }

    /** Resultado formatado (com vírgula), ou null se a conta estiver incompleta/inválida. */
    fun eval(display: String): String? {
        val norm = display.replace("×", "*").replace("÷", "/").replace("−", "-").replace(",", ".").replace(" ", "")
        if (norm.isEmpty()) return null
        return try {
            val p = Parser(norm)
            val v = p.expr()
            if (p.i != norm.length || v.isNaN() || v.isInfinite()) null else format(v)
        } catch (_: Exception) {
            null
        }
    }

    fun format(v: Double): String {
        val bd = BigDecimal(v).setScale(8, RoundingMode.HALF_UP).stripTrailingZeros()
        return bd.toPlainString().replace('.', ',')
    }
}
