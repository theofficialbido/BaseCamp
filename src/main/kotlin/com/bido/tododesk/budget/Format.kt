package com.bido.tododesk.budget

import java.util.Locale

/** Amount with thousands separator and the app's one currency, e.g. 1,250 EGP. */
fun money(v: Double): String {
    val whole = Math.abs(v - Math.rint(v)) < 0.005
    val pattern = if (whole) "%,.0f" else "%,.2f"
    return String.format(Locale.US, pattern, v) + " EGP"
}

/**
 * A computed amount (a daily allowance, a projection) as whole pounds, e.g. 108 EGP rather than 108.42 EGP. [down]
 * rounds toward zero, for allowances, so the app never suggests a little more than is really there.
 */
fun moneyWhole(v: Double, down: Boolean = false): String = money(if (down) Math.floor(v) else Math.rint(v))
