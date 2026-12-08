// port-lint: source lexical/bhcomp.rs
package io.github.kotlinmania.serdejson.lexical.bhcomp

import io.github.kotlinmania.rustlang.core.cmp.Ordering
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Equal
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Greater
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Less
import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.sizeOf
import io.github.kotlinmania.serdejson.lexical.bignum.Bigint
import io.github.kotlinmania.serdejson.lexical.digit.toDigit
import io.github.kotlinmania.serdejson.lexical.exponent.scientificExponent
import io.github.kotlinmania.serdejson.lexical.float.ExtendedFloat
import io.github.kotlinmania.serdejson.lexical.float.intoFloat
import io.github.kotlinmania.serdejson.lexical.math.Limb
import io.github.kotlinmania.serdejson.lexical.math.POW10_LIMB
import io.github.kotlinmania.serdejson.lexical.math.asLimb
import io.github.kotlinmania.serdejson.lexical.num.Integer
import io.github.kotlinmania.serdejson.lexical.num.Number
import io.github.kotlinmania.serdejson.lexical.rounding.roundNearest
import io.github.kotlinmania.serdejson.lexical.rounding.tieEven

// Compare the mantissa to the halfway representation of the float.
//
// Compares the actual significant digits of the mantissa to the
// theoretical digits from `b + h`, scaled into the proper range.

// MANTISSA

/**
 * Parse the full mantissa into a big integer.
 *
 * Max digits is the maximum number of digits plus one.
 */
internal fun parseMantissa(integer: List<UByte>, fraction: List<UByte>, maxDigitsFVal: Int = 0): Bigint {
    // Main loop
    val smallPowers = POW10_LIMB
    val step = smallPowers.size - 2
    val maxDigits = maxDigitsFVal - 1
    var counter = 0
    var value: Limb = 0u
    var i: Int = 0
    val result = Bigint.default()
    // Iteratively process all the data in the mantissa.
    for (digit in ArrayDeque((ArrayDeque(integer)) + (fraction))) {
        // We've parsed the max digits using small values, add to bignum
        if (counter == step) {
            result.imulSmall(smallPowers[counter])
            result.iaddSmall(value)
            counter = 0
            value = 0u
        }
        value *= 10u
        value += asLimb(toDigit(digit)!!)
        i += 1
        counter += 1
        if (i == maxDigits) {
            break
        }
    }
    // We will always have a remainder, as long as we entered the loop
    // once, or counter % step is 0.
    if (counter != 0) {
        result.imulSmall(smallPowers[counter])
        result.iaddSmall(value)
    }
    // If we have any remaining digits after the last value, we need
    // to add a 1 after the rest of the array, it doesn't matter where,
    // just move it up. This is good for the worst-possible float
    // representation. We also need to return an index.
    // Since we already trimmed trailing zeros, we know there has
    // to be a non-zero digit if there are any left.
    if (i < integer.size + fraction.size) {
        result.imulSmall(10u)
        result.iaddSmall(1u)
    }
    return result
}

// FLOAT OPS

/**
 * Calculate `b` from a representation of `b` as a float.
 */
public fun <Unsigned, F : Number<F>> bExtended(f: F, exponentFFn: (F) -> Int, mantissaFFn: (F) -> Unsigned): ExtendedFloat where Unsigned : Integer<Unsigned> = ExtendedFloat.fromFloat(f, exponentFFn, mantissaFFn)

/**
 * Calculate `b + h` from a representation of `b` as a float.
 */
public fun <Unsigned, F : Number<F>> bhExtended(f: F, exponentFFn: (F) -> Int, mantissaFFn: (F) -> Unsigned): ExtendedFloat where Unsigned : Integer<Unsigned> {
    // None of these can overflow.
    val b = bExtended(f, exponentFFn, mantissaFFn)
    return ExtendedFloat(mant = (b.mant shl 1) + 1uL, exp = b.exp - 1)
}

// ROUNDING

/**
 * Custom round-nearest, tie-event algorithm for bhcomp.
 */
internal fun roundNearestTieEven(fp: ExtendedFloat, shift: Int, isTruncated: Boolean) {
    var (isAbove, isHalfway) = roundNearest(fp, shift)
    if (isHalfway && isTruncated) {
        isAbove = true
        isHalfway = false
    }
    tieEven(fp, isAbove, isHalfway)
}

// BHCOMP

/**
 * Calculate the mantissa for a big integer with a positive exponent.
 */
internal fun <Unsigned, F> largeAtof(mantissa: Bigint, exponent: Int, carryMaskFVal: ULong = 0uL, defaultShiftFVal: Int = 0, denormalExponentFVal: Int = 0, exponentBiasFVal: Int = 0, hiddenBitMaskFVal: Unsigned, infinityBitsFVal: Unsigned, mantissaMaskFVal: Unsigned, mantissaSizeFVal: Int = 0, maxExponentFVal: Int = 0, zeroFVal: F, fromBitsFFn: (Unsigned) -> F, asCastUnsignedFn: (Any?) -> Unsigned): F where F : Number<F>, Unsigned : Integer<Unsigned> {
    val bits = sizeOf<ULong>(typeLayoutT = PrimitiveLayouts.U64) * 8
    // Simple, we just need to multiply by the power of the radix.
    // Now, we can calculate the mantissa and the exponent from this.
    // The binary exponent is the binary exponent for the mantissa
    // shifted to the hidden bit.
    val bigmant = mantissa
    bigmant.imulPow10(exponent.toUInt())
    // Get the exact representation of the float from the big integer.
    val (mant, isTruncated) = bigmant.hi64()
    val exp = bigmant.bitLength() - bits
    val fp = ExtendedFloat(mant = mant, exp = exp)
    fp.roundToNative<Unsigned, F>({ fp1, shift -> roundNearestTieEven(fp1, shift, isTruncated) }, carryMaskFVal, defaultShiftFVal, denormalExponentFVal, mantissaSizeFVal, maxExponentFVal)
    return intoFloat(fp, denormalExponentFVal, exponentBiasFVal, hiddenBitMaskFVal, infinityBitsFVal, mantissaMaskFVal, mantissaSizeFVal, maxExponentFVal, zeroFVal, fromBitsFFn, asCastUnsignedFn)
}

/**
 * Calculate the mantissa for a big integer with a negative exponent.
 *
 * This invokes the comparison with `b + h`.
 */
internal fun <Unsigned, F> smallAtof(mantissa: Bigint, exponent: Int, f: F, exponentFFn: (F) -> Int, mantissaFFn: (F) -> Unsigned, nextPositiveFFn: (F) -> F, roundPositiveEvenFFn: (F) -> F): F where F : Number<F>, Unsigned : Integer<Unsigned> {
    // Get the significant digits and radix exponent for the real digits.
    val realDigits = mantissa
    val realExp = exponent
    check(realExp < 0)
    // Get the significant digits and the binary exponent for `b + h`.
    val theor = bhExtended(f, exponentFFn, mantissaFFn)
    val theorDigits = Bigint.fromU64(theor.mant)
    val theorExp = theor.exp
    // We need to scale the real digits and `b + h` digits to be the same
    // order. We currently have `realExp`, in `radix`, that needs to be
    // shifted to `theorDigits` (since it is negative), and `theorExp`
    // to either `theorDigits` or `realDigits` as a power of 2 (since it
    // may be positive or negative). Try to remove as many powers of 2
    // as possible. All values are relative to `theorDigits`, that is,
    // reflect the power you need to multiply `theorDigits` by.
    // Can remove a power-of-two, since the radix is 10.
    // Both are on opposite-sides of equation, can factor out a
    // power of two.
    //
    // Example: 10^-10, 2^-10   -> ( 0, 10, 0)
    // Example: 10^-10, 2^-15   -> (-5, 10, 0)
    // Example: 10^-10, 2^-5    -> ( 5, 10, 0)
    // Example: 10^-10, 2^5 -> (15, 10, 0)
    val binaryExp = theorExp - realExp
    val halfradixExp = -realExp
    val radixExp = 0
    // Carry out our multiplication.
    if (halfradixExp != 0) {
        theorDigits.imulPow5(halfradixExp.toUInt())
    }
    if (radixExp != 0) {
        theorDigits.imulPow10(radixExp.toUInt())
    }
    if (binaryExp > 0) {
        theorDigits.imulPow2(binaryExp.toUInt())
    } else if (binaryExp < 0) {
        realDigits.imulPow2((-binaryExp).toUInt())
    }
    // Compare real digits to theoretical digits and round the float.
    return when (realDigits.compare(theorDigits)) {
        Ordering.Greater -> nextPositiveFFn(f)
        Ordering.Less -> f
        Ordering.Equal -> roundPositiveEvenFFn(f)
    }
}

/**
 * Calculate the exact value of the float.
 *
 * Note: fraction must not have trailing zeros.
 */
public fun <Unsigned, F> bhcomp(b: F, integer: List<UByte>, fraction: List<UByte>, exponent: Int, carryMaskFVal: ULong = 0uL, defaultShiftFVal: Int = 0, denormalExponentFVal: Int = 0, exponentBiasFVal: Int = 0, hiddenBitMaskFVal: Unsigned, infinityBitsFVal: Unsigned, mantissaMaskFVal: Unsigned, mantissaSizeFVal: Int = 0, maxDigitsFVal: Int = 0, maxExponentFVal: Int = 0, zeroFVal: F, exponentFFn: (F) -> Int, fromBitsFFn: (Unsigned) -> F, mantissaFFn: (F) -> Unsigned, nextPositiveFFn: (F) -> F, roundPositiveEvenFFn: (F) -> F, asCastUnsignedFn: (Any?) -> Unsigned): F where F : Number<F>, Unsigned : Integer<Unsigned> {
    var fraction1 = fraction
    // Calculate the number of integer digits and use that to determine
    // where the significant digits start in the fraction.
    val integerDigits = integer.size
    val fractionDigits = fraction1.size
    val digitsStart =
        if (integerDigits == 0) {
            val start = ArrayDeque(fraction1).takeWhile({ x -> x == 48u.toUByte() }).count()
            fraction1 = ((fraction1).subList(start, (fraction1).size))
            start
        } else {
            0
        }
    val sciExp = scientificExponent(exponent, integerDigits, digitsStart)
    val count = maxDigitsFVal.min(integerDigits + fractionDigits - digitsStart)
    val scaledExponent = sciExp + 1 - count
    val mantissa = parseMantissa(integer, fraction1, maxDigitsFVal)
    return if (scaledExponent >= 0) {
        largeAtof(mantissa, scaledExponent, carryMaskFVal, defaultShiftFVal, denormalExponentFVal, exponentBiasFVal, hiddenBitMaskFVal, infinityBitsFVal, mantissaMaskFVal, mantissaSizeFVal, maxExponentFVal, zeroFVal, fromBitsFFn, asCastUnsignedFn)
    } else {
        smallAtof(mantissa, scaledExponent, b, exponentFFn, mantissaFFn, nextPositiveFFn, roundPositiveEvenFFn)
    }
}
