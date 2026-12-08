// port-lint: source lexical/exponent.rs
package io.github.kotlinmania.serdejson.lexical.exponent

import io.github.kotlinmania.rustlang.core.num.saturatingAdd
import io.github.kotlinmania.rustlang.core.num.saturatingSub

// Utilities to calculate exponents.

/**
 * Convert Int into i32 without overflow.
 *
 * This is needed to ensure when adjusting the exponent relative to
 * the mantissa we do not overflow for comically-long exponents.
 */
internal fun intoI32(value: Int): Int =
    if (value > Int.MAX_VALUE) {
        Int.MAX_VALUE
    } else {
        value
    }

// EXPONENT CALCULATION
// Calculate the scientific notation exponent without overflow.
//
// For example, 0.1 would be -1, and 10 would be 1 in base 10.
public fun scientificExponent(exponent: Int, integerDigits: Int, fractionStart: Int): Int =
    if (integerDigits == 0) {
        val fractionStart1 = intoI32(fractionStart)
        exponent.saturatingSub(fractionStart1).saturatingSub(1)
    } else {
        val integerShift = intoI32(integerDigits - 1)
        exponent.saturatingAdd(integerShift)
    }

// Calculate the mantissa exponent without overflow.
//
// Remove the number of digits that contributed to the mantissa past
// the dot, and add the number of truncated digits from the mantissa,
// to calculate the scaling factor for the mantissa from a raw exponent.
public fun mantissaExponent(exponent: Int, fractionDigits: Int, truncated: Int): Int =
    if (fractionDigits > truncated) {
        exponent.saturatingSub(intoI32(fractionDigits - truncated))
    } else {
        exponent.saturatingAdd(intoI32(truncated - fractionDigits))
    }
