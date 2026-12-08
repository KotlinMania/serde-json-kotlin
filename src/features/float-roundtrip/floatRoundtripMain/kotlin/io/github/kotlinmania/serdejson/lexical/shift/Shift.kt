// port-lint: source lexical/shift.rs
package io.github.kotlinmania.serdejson.lexical.shift

import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.sizeOf
import io.github.kotlinmania.serdejson.lexical.float.ExtendedFloat

// Bit-shift helpers.

// Shift extended-precision float right `shift` bytes.
public fun shr(fp: ExtendedFloat, shift: Int) {
    val bits: ULong = sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64).toULong() * 8uL
    check((shift.toULong()) < bits) { "shr() overflow in shift right." }
    fp.mant = fp.mant shr shift
    fp.exp += shift
}

// Shift extended-precision float right `shift` bytes.
//
// Accepts when the shift is the same as the type size, and
// sets the value to 0.
public fun overflowingShr(fp: ExtendedFloat, shift: Int) {
    val bits: ULong = sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64).toULong() * 8uL
    check((shift.toULong()) <= bits) { "overflowing_shr() overflow in shift right." }
    fp.mant = if (shift.toULong() == bits) {
        0uL
    } else {
        fp.mant shr shift
    }
    fp.exp += shift
}

// Shift extended-precision float left `shift` bytes.
public fun shl(fp: ExtendedFloat, shift: Int) {
    val bits: ULong = sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64).toULong() * 8uL
    check((shift.toULong()) < bits) { "shl() overflow in shift left." }
    fp.mant = fp.mant shl shift
    fp.exp -= shift
}
