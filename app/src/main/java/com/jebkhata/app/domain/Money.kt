package com.jebkhata.app.domain

import kotlin.math.abs

object Money {
    /** 7000 -> "7,000". Negative numbers keep a real minus sign. */
    fun plain(amount: Long): String {
        val digits = abs(amount).toString()
        val sb = StringBuilder()
        digits.forEachIndexed { i, c ->
            if (i > 0 && (digits.length - i) % 3 == 0) sb.append(',')
            sb.append(c)
        }
        return if (amount < 0) "\u2212$sb" else sb.toString()
    }

    /** 7000 -> "Rs 7,000", -500 -> "−Rs 500". */
    fun rs(amount: Long): String =
        if (amount < 0) "\u2212Rs ${plain(-amount)}" else "Rs ${plain(amount)}"

    /** Always shows a sign: 1500 -> "+Rs 1,500", -500 -> "−Rs 500", 0 -> "Rs 0". */
    fun signedRs(amount: Long): String = when {
        amount > 0 -> "+Rs ${plain(amount)}"
        amount < 0 -> "\u2212Rs ${plain(-amount)}"
        else -> "Rs 0"
    }

    /** Signed without "Rs": 250 -> "+250", -250 -> "−250". */
    fun signed(amount: Long): String = when {
        amount > 0 -> "+${plain(amount)}"
        amount < 0 -> "\u2212${plain(-amount)}"
        else -> "0"
    }

    /**
     * Reads what the user typed in the amount box. Allows simple sums like "250+150-50"
     * and commas or spaces. Returns null when the text is not a valid amount.
     */
    fun parse(input: String): Long? {
        val text = input.replace(",", "").replace(" ", "").replace('\u2212', '-')
        if (text.isEmpty()) return null
        var total = 0L
        var current = StringBuilder()
        var sign = 1
        for ((i, c) in text.withIndex()) {
            when {
                c.isDigit() -> current.append(c)
                c == '+' || c == '-' -> {
                    if (current.isEmpty()) {
                        // Allow a leading sign only at the very start, e.g. "-50" is not money here.
                        return null
                    }
                    total += sign * (current.toString().toLongOrNull() ?: return null)
                    current = StringBuilder()
                    sign = if (c == '+') 1 else -1
                    if (i == text.lastIndex) return null
                }
                else -> return null
            }
            if (total > 1_000_000_000_000L) return null
        }
        if (current.isEmpty()) return null
        total += sign * (current.toString().toLongOrNull() ?: return null)
        return total
    }

    /** True when the text is a sum such as "250+150", so the UI can show the result. */
    fun isExpression(input: String): Boolean =
        input.drop(1).any { it == '+' || it == '-' || it == '\u2212' }
}
