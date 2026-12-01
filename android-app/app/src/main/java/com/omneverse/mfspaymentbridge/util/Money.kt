package com.omneverse.mfspaymentbridge.util

/**
 * Money handling for BDT amounts.
 *
 * Amounts are ALWAYS stored and compared as integer poisha (1 Tk = 100 poisha).
 * Floating point is never used for money: parsing is done on the raw string
 * (strip thousands separators, split on the decimal point).
 *
 * Accepted forms: "400.00", "18,171.06", "0.00", "510" (no decimals).
 * Anything else (letters, multiple dots, negative, empty) returns null.
 */
object Money {

    private val AMOUNT_REGEX = Regex("""\d{1,3}(,\d{3})*(\.\d{1,2})?|\d+(\.\d{1,2})?""")

    /** Parse a "Tk 18,171.06"-style amount string to poisha, or null if invalid. */
    fun parseTkToPoisha(raw: String?): Long? {
        val s = raw?.trim() ?: return null
        if (s.isEmpty() || !AMOUNT_REGEX.matches(s)) return null
        val noCommas = s.replace(",", "")
        val parts = noCommas.split(".")
        return try {
            val taka = parts[0].toLong()
            val poishaPart = when (parts.size) {
                1 -> 0L
                2 -> {
                    // "06" -> 6, "6" -> 60, "00" -> 0
                    val frac = parts[1]
                    if (frac.length == 1) frac.toLong() * 10 else frac.toLong()
                }
                else -> return null
            }
            taka * 100L + poishaPart
        } catch (e: NumberFormatException) {
            null
        }
    }

    /** Format poisha back as "Tk 400.00" for display only (never for comparison). */
    fun formatPoisha(poisha: Long): String {
        val taka = poisha / 100
        val rest = poisha % 100
        return "Tk %,d.%02d".format(java.util.Locale.US, taka, rest)
    }
}
