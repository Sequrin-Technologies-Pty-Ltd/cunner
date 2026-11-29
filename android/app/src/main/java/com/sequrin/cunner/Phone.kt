package com.sequrin.cunner

/** Phone numbers as the API wants them: E.164. A South African number typed the local way (0XX XXX XXXX) becomes
 *  +27XXXXXXXXX; anything with a leading + is kept; anything else is refused (null). */
object Phone {
    private val e164 = Regex("^\\+[1-9]\\d{7,14}$")

    fun normalise(input: String): String? {
        val s = input.filter { it.isDigit() || it == '+' }
        val n = when {
            s.startsWith("+") -> s
            s.startsWith("00") -> "+" + s.drop(2)
            s.startsWith("0") && s.length == 10 -> "+27" + s.drop(1)
            else -> return null
        }
        return if (e164.matches(n)) n else null
    }

    /** +27821234567 shown as 082 123 4567; other countries as typed. */
    fun pretty(e164: String): String =
        if (e164.startsWith("+27") && e164.length == 12) "0${e164.substring(3, 5)} ${e164.substring(5, 8)} ${e164.substring(8)}" else e164
}
