// port-lint: source lexical/algorithm.rs
package io.github.kotlinmania.serdejson.lexical.algorithm

import io.github.kotlinmania.rustlang.core.num.checkedMul
import io.github.kotlinmania.rustlang.core.num.overflowingMul
import io.github.kotlinmania.rustlang.core.num.saturatingAdd
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.serdejson.lexical.bhcomp.bhcomp
import io.github.kotlinmania.serdejson.lexical.cached.moderatePathCacheGetPowersExtendedFloat
import io.github.kotlinmania.serdejson.lexical.float.ExtendedFloat
import io.github.kotlinmania.serdejson.lexical.num.Integer
import io.github.kotlinmania.serdejson.lexical.num.Number
import io.github.kotlinmania.serdejson.lexical.num.pow10
import io.github.kotlinmania.serdejson.lexical.smallpowers.POW10_64

// Algorithms to efficiently convert strings to floats.

// FAST
// ----

/**
 * Convert mantissa to exact value for a non-base2 power.
 *
 * Returns the resulting float and if the value can be represented exactly.
 */
public fun <F> fastPath(mantissa: ULong, exponent: Int, mantissaSizeFVal: Int = 0, zeroFVal: F, asCastFFn: (ULong) -> F, exponentLimitFFn: () -> Pair<Int, Int>, mantissaLimitFFn: () -> Int): F? where F : Number<F> {
    // `mantissa >>(F.MANTISSA_SIZE + 1) != 0` effectively checks if the
    // value has a no bits above the hidden bit, which is what we want.
    val (minExp, maxExp) = exponentLimitFFn()
    val shiftExp = mantissaLimitFFn()
    val mantissaSize = mantissaSizeFVal + 1
    return if (mantissa == 0uL) {
        zeroFVal
    } else if (mantissa shr mantissaSize.toInt() != 0uL) {
        // Would require truncation of the mantissa.
        null
    } else if (exponent == 0) {
        // 0 exponent, same as value, exact representation.
        val float = asCastFFn(mantissa)
        float
    } else if (exponent >= minExp && exponent <= maxExp) {
        // Value can be exactly represented, return the value.
        // Do not use powi, since powi can incrementally introduce
        // error.
        val float1 = asCastFFn(mantissa)
        float1.pow10(exponent)
    } else if (exponent >= 0 && exponent <= maxExp + shiftExp) {
        // Check to see if we have a disguised fast-path, where the
        // number of digits in the mantissa is very small, but and
        // so digits can be shifted from the exponent to the mantissa.
        // https://www.exploringbinary.com/fast-path-decimal-to-floating-point-conversion/
        val smallPowers = POW10_64
        val shift = exponent - maxExp
        val power = smallPowers[shift]
        // Compute the product of the power, if it overflows,
        // prematurely return early, otherwise, if we didn't overshoot,
        // we can get an exact value.
        val value = mantissa.checkedMul(power) ?: return null
        if (value shr mantissaSize.toInt() != 0uL) {
            null
        } else {
            // Use powi, since it's correct, and faster on
            // the fast-path.
            val float2 = asCastFFn(value)
            float2.pow10(maxExp)
        }
    } else {
        // Cannot be exactly represented, exponent too small or too big,
        // would require truncation.
        null
    }
}

// MODERATE
// --------

/**
 * Multiply the floating-point by the exponent.
 *
 * Multiply by pre-calculated powers of the base, modify the extended-
 * float, and return if new value and if the value can be represented
 * accurately.
 */
internal fun <F> multiplyExponentExtended(fp: ExtendedFloat, exponent: Int, truncated: Boolean): Boolean where F : Number<F> {
    val powers = moderatePathCacheGetPowersExtendedFloat()
    val exponent1 = exponent.saturatingAdd(powers.bias)
    val smallIndex = exponent1 % powers.step
    val largeIndex = exponent1 / powers.step
    return if (exponent1 < 0) {
        // Guaranteed underflow (assign 0).
        fp.mant = 0uL
        true
    } else if (largeIndex >= powers.large.len()) {
        // Overflow (assign infinity)
        fp.mant = 1uL shl 63
        fp.exp = 0x7FF
        true
    } else {
        // Within the valid exponent range, multiply by the large and small
        // exponents and return the resulting value.
        // Track errors to as a factor of unit in last-precision.
        var errors: UInt = 0u
        if (truncated) {
            errors += ULong.errorHalfscale()
        }
        // Multiply by the small power.
        // Check if we can directly multiply by an integer, if not,
        // use extended-precision multiplication.
        run {
            val matchVal = fp.mant.overflowingMul(powers.getSmallInt(smallIndex))
            when {
                // Overflow, multiplication unsuccessful, go slow path.
                matchVal.second == true -> {
                    fp.normalize()
                    fp.imul(powers.getSmall(smallIndex))
                    errors += ULong.errorHalfscale()
                }
                // No overflow, multiplication successful.
                else -> {
                    val mant = matchVal.first
                    fp.mant = mant
                    fp.normalize()
                }
            }
        }
        // Multiply by the large power
        fp.imul(powers.getLarge(largeIndex))
        if (errors > 0u) {
            errors += 1u
        }
        errors += ULong.errorHalfscale()
        // Normalize the floating point (and the errors).
        val shift = fp.normalize()
        errors = errors shl shift.toInt()
        ULong.errorIsAccurate(errors, fp)
    }
}

/**
 * Create a precise native float using an intermediate extended-precision float.
 *
 * Return the float approximation and if the value can be accurately
 * represented with mantissa bits of precision.
 */
public fun <F> moderatePath(mantissa: ULong, exponent: Int, truncated: Boolean): Pair<ExtendedFloat, Boolean> where F : Number<F> {
    val fp = ExtendedFloat(mant = mantissa, exp = 0)
    val valid = multiplyExponentExtended<Unsigned, F>(fp, exponent, truncated)
    return Pair(fp, valid)
}

// FALLBACK
// --------

/**
 * Fallback path when the fast path does not work.
 *
 * Uses the moderate path, if applicable, otherwise, uses the slow path
 * as required.
 */
public fun <Unsigned, F> fallbackPath(integer: List<UByte>, fraction: List<UByte>, mantissa: ULong, exponent: Int, mantissaExponent: Int, truncated: Boolean, carryMaskFVal: ULong = 0uL, defaultShiftFVal: Int = 0, denormalExponentFVal: Int = 0, exponentBiasFVal: Int = 0, hiddenBitMaskFVal: Unsigned, infinityBitsFVal: Unsigned, mantissaMaskFVal: Unsigned, mantissaSizeFVal: Int = 0, maxDigitsFVal: Int = 0, maxExponentFVal: Int = 0, zeroFVal: F, exponentFFn: (F) -> Int, fromBitsFFn: (Unsigned) -> F, isSpecialFFn: (F) -> Boolean, mantissaFFn: (F) -> Unsigned, nextPositiveFFn: (F) -> F, roundPositiveEvenFFn: (F) -> F, asCastUnsignedFn: (Any?) -> Unsigned): F where F : Number<F>, Unsigned : Integer<Unsigned> {
    // Moderate path (use an extended 80-bit representation).
    val (fp, valid) = moderatePath<Unsigned, F>(mantissa, mantissaExponent, truncated)
    if (valid) {
        return fp.intoFloat<Unsigned, F>(carryMaskFVal, defaultShiftFVal, denormalExponentFVal, exponentBiasFVal, hiddenBitMaskFVal, infinityBitsFVal, mantissaMaskFVal, mantissaSizeFVal, maxExponentFVal, zeroFVal, fromBitsFFn, asCastUnsignedFn)
    }
    // Slow path, fast path didn't work.
    val b = fp.intoDownwardFloat<Unsigned, F>(carryMaskFVal, defaultShiftFVal, denormalExponentFVal, exponentBiasFVal, hiddenBitMaskFVal, infinityBitsFVal, mantissaMaskFVal, mantissaSizeFVal, maxExponentFVal, zeroFVal, fromBitsFFn, asCastUnsignedFn)
    return if (isSpecialFFn(b)) {
        // We have a non-finite number, we get to leave early.
        b
    } else {
        bhcomp(b, integer, fraction, exponent, carryMaskFVal, defaultShiftFVal, denormalExponentFVal, exponentBiasFVal, hiddenBitMaskFVal, infinityBitsFVal, mantissaMaskFVal, mantissaSizeFVal, maxDigitsFVal, maxExponentFVal, zeroFVal, exponentFFn, fromBitsFFn, mantissaFFn, nextPositiveFFn, roundPositiveEvenFFn, asCastUnsignedFn)
    }
}
