// port-lint: source lexical/rounding.rs
package io.github.kotlinmania.serdejson.lexical.rounding

import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.sizeOf
import io.github.kotlinmania.serdejson.lexical.float.ExtendedFloat
import io.github.kotlinmania.serdejson.lexical.num.FULL
import io.github.kotlinmania.serdejson.lexical.num.Number
import io.github.kotlinmania.serdejson.lexical.shift.overflowingShr
import io.github.kotlinmania.serdejson.lexical.shift.shl
import io.github.kotlinmania.serdejson.lexical.shift.shr

// Defines rounding schemes for floating-point numbers.

// MASKS

/**
 * Calculate a scalar factor of 2 above the halfway point.
 */
public fun nthBit(n: ULong): ULong {
    val bits: ULong = sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64).toULong() * 8uL
    check(n < bits) { "nth_bit() overflow in shl." }
    return 1uL shl n.toInt()
}

/**
 * Generate a bitwise mask for the lower `n` bits.
 */
public fun lowerNMask(n: ULong): ULong {
    val bits: ULong = sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64).toULong() * 8uL
    check(n <= bits) { "lower_n_mask() overflow in shl." }
    return if (n == bits) {
        ULong.MAX_VALUE
    } else {
        (1uL shl n.toInt()) - 1uL
    }
}

/**
 * Calculate the halfway point for the lower `n` bits.
 */
public fun lowerNHalfway(n: ULong): ULong {
    val bits: ULong = sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64).toULong() * 8uL
    check(n <= bits) { "lower_n_halfway() overflow in shl." }
    return if (n == 0uL) {
        0uL
    } else {
        nthBit(n - 1uL)
    }
}

/**
 * Calculate a bitwise mask with `n` 1 bits starting at the `bit` position.
 */
public fun internalNMask(bit: ULong, n: ULong): ULong {
    val bits: ULong = sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64).toULong() * 8uL
    check(bit <= bits) { "internal_n_halfway() overflow in shl." }
    check(n <= bits) { "internal_n_halfway() overflow in shl." }
    check(bit >= n) { "internal_n_halfway() overflow in sub." }
    return lowerNMask(bit) xor lowerNMask(bit - n)
}

// NEAREST ROUNDING
// Shift right N-bytes and round to the nearest.
//
// Return if we are above halfway and if we are halfway.
public fun roundNearest(fp: ExtendedFloat, shift: Int): Pair<Boolean, Boolean> {
    // Extract the truncated bits using mask.
    // Calculate if the value of the truncated bits are either above
    // the mid-way point, or equal to it.
    //
    // For example, for 4 truncated bytes, the mask would be b1111
    // and the midway point would be b1000.
    val mask: ULong = lowerNMask(shift.toULong())
    val halfway: ULong = lowerNHalfway(shift.toULong())
    val truncatedBits = fp.mant and mask
    val isAbove = truncatedBits > halfway
    val isHalfway = truncatedBits == halfway
    // Bit shift so the leading bit is in the hidden bit.
    overflowingShr(fp, shift)
    return Pair(isAbove, isHalfway)
}

// Tie rounded floating point to event.
public fun tieEven(fp: ExtendedFloat, isAbove: Boolean, isHalfway: Boolean) {
    // Extract the last bit after shifting (and determine if it is odd).
    val isOdd = fp.mant and 1uL == 1uL
    // Calculate if we need to roundup.
    // We need to roundup if we are above halfway, or if we are odd
    // and at half-way (need to tie-to-even).
    if (isAbove || (isOdd && isHalfway)) {
        fp.mant += 1uL
    }
}

// Shift right N-bytes and round nearest, tie-to-even.
//
// Floating-point arithmetic uses round to nearest, ties to even,
// which rounds to the nearest value, if the value is halfway in between,
// round to an even value.
public fun roundNearestTieEven(fp: ExtendedFloat, shift: Int) {
    val (isAbove, isHalfway) = roundNearest(fp, shift)
    tieEven(fp, isAbove, isHalfway)
}

// DIRECTED ROUNDING
// Shift right N-bytes and round towards a direction.
//
// Return if we have any truncated bytes.
internal fun roundToward(fp: ExtendedFloat, shift: Int): Boolean {
    val mask: ULong = lowerNMask(shift.toULong())
    val truncatedBits = fp.mant and mask
    // Bit shift so the leading bit is in the hidden bit.
    overflowingShr(fp, shift)
    return truncatedBits != 0uL
}

// Round down.
internal fun downard(arg0: ExtendedFloat, arg1: Boolean) {}

// Shift right N-bytes and round toward zero.
//
// Floating-point arithmetic defines round toward zero, which rounds
// towards positive zero.
public fun roundDownward(fp: ExtendedFloat, shift: Int) {
    // Bit shift so the leading bit is in the hidden bit.
    // No rounding schemes, so we just ignore everything else.
    val isTruncated = roundToward(fp, shift)
    downard(fp, isTruncated)
}

// ROUND TO FLOAT
// Shift the ExtendedFloat fraction to the fraction bits in a native float.
//
// Floating-point arithmetic uses round to nearest, ties to even,
// which rounds to the nearest value, if the value is halfway in between,
// round to an even value.
public fun roundToFloat(fp: ExtendedFloat, algorithm: (ExtendedFloat, Int) -> Unit, carryMaskFVal: ULong = 0uL, defaultShiftFVal: Int = 0, denormalExponentFVal: Int = 0) {
    // Calculate the difference to allow a single calculation
    // rather than a loop, to minimize the number of ops required.
    // This does underflow detection.
    val finalExp = fp.exp + defaultShiftFVal
    if (finalExp < denormalExponentFVal) {
        // We would end up with a denormal exponent, try to round to more
        // digits. Only shift right if we can avoid zeroing out the value,
        // which requires the exponent diff to be < M.Bits. The value
        // is already normalized, so we shouldn't have any issue zeroing
        // out the value.
        val diff = denormalExponentFVal - fp.exp
        if (diff <= ULong.FULL) {
            // We can avoid underflow, can get a valid representation.
            algorithm(fp, diff)
        } else {
            // Certain underflow, assign literal 0s.
            fp.mant = 0uL
            fp.exp = 0
        }
    } else {
        algorithm(fp, defaultShiftFVal)
    }
    if (fp.mant and carryMaskFVal == carryMaskFVal) {
        // Roundup carried over to 1 past the hidden bit.
        shr(fp, 1)
    }
}

// AVOID OVERFLOW/UNDERFLOW
// Avoid overflow for large values, shift left as needed.
//
// Shift until a 1-bit is in the hidden bit, if the mantissa is not 0.
public fun avoidOverflow(fp: ExtendedFloat, mantissaSizeFVal: Int = 0, maxExponentFVal: Int = 0) {
    // Calculate the difference to allow a single calculation
    // rather than a loop, minimizing the number of ops required.
    if (fp.exp >= maxExponentFVal) {
        val diff = fp.exp - maxExponentFVal
        if (diff <= mantissaSizeFVal) {
            // Our overflow mask needs to start at the hidden bit, or at
            // `F.MANTISSA_SIZE + 1`, and needs to have `diff + 1` bits set,
            // to see if our value overflows.
            val bit = (mantissaSizeFVal + 1).toULong()
            val n = (diff + 1).toULong()
            val mask = internalNMask(bit, n)
            if ((fp.mant and mask) == 0uL) {
                // If we have no 1-bit in the hidden-bit position,
                // which is index 0, we need to shift 1.
                val shift = diff + 1
                shl(fp, shift)
            }
        }
    }
}

// ROUND TO NATIVE
// Round an extended-precision float to a native float representation.
public fun <F> roundToNative(fp: ExtendedFloat, algorithm: (ExtendedFloat, Int) -> Unit, carryMaskFVal: ULong = 0uL, defaultShiftFVal: Int = 0, denormalExponentFVal: Int = 0, mantissaSizeFVal: Int = 0, maxExponentFVal: Int = 0) where F : Number<F> {
    // Shift all the way left, to ensure a consistent representation.
    // The following right-shifts do not work for a non-normalized number.
    fp.normalize()
    // Round so the fraction is in a native mantissa representation,
    // and avoid overflow/underflow.
    roundToFloat<Any?>(fp, algorithm, carryMaskFVal, defaultShiftFVal, denormalExponentFVal)
    avoidOverflow(fp, mantissaSizeFVal, maxExponentFVal)
}
