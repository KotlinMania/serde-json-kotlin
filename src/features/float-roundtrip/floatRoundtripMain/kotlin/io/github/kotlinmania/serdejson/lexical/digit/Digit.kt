// port-lint: source lexical/digit.rs
package io.github.kotlinmania.serdejson.lexical.digit

import io.github.kotlinmania.rustlang.core.char.methods.toDigit
import io.github.kotlinmania.rustlang.core.num.checkedAdd
import io.github.kotlinmania.rustlang.core.num.checkedMul

// Helpers to convert and add digits from characters.

// Convert u8 to digit.
public fun toDigit(c: UByte): UInt? = (c.toInt().toChar()).toDigit(10u)

// Add digit to mantissa.
public fun addDigit(value: ULong, digit: UInt): ULong? =
    when (val matchVal = value.checkedMul(10uL)) {
        null -> null
        else -> {
            val n = matchVal
            n.checkedAdd(digit.toULong())
        }
    }
