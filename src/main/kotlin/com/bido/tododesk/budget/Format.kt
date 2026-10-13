package com.bido.tododesk.budget

import java.util.Locale

/** Amount with thousands separator and the app's one currency, e.g. 1,250 EGP. */
fun money(v: Double): String {
    val whole = Math.abs(v - Math.rint(v)) < 0.005
    val pattern = if (whole) "%,.0f" else "%,.2f"
    return String.format(Locale.US, pattern, v) + " EGP"
}
