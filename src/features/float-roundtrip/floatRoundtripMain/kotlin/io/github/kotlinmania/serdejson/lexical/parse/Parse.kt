// port-lint: source lexical/parse.rs
package io.github.kotlinmania.serdejson.lexical.parse

import io.github.kotlinmania.itoa.Buffer
import io.github.kotlinmania.serdejson.lexical.algorithm.fallbackPath
import io.github.kotlinmania.serdejson.lexical.algorithm.fastPath
import io.github.kotlinmania.serdejson.lexical.algorithm.moderatePath
import io.github.kotlinmania.serdejson.lexical.bhcomp.bhcomp
import io.github.kotlinmania.serdejson.lexical.digit.addDigit
import io.github.kotlinmania.serdejson.lexical.digit.toDigit
import io.github.kotlinmania.serdejson.lexical.exponent.mantissaExponent
import io.github.kotlinmania.serdejson.lexical.num.Integer
import io.github.kotlinmania.serdejson.lexical.num.Number

// PARSERS
// -------

/**
 * Parse float for which the entire integer and fraction parts fit into a 64
 * bit mantissa.
 */
public fun <Unsigned, F> parseConciseFloat(mantissa: ULong, mantExp: Int, carryMaskFVal: ULong = 0uL, defaultShiftFVal: Int = 0, denormalExponentFVal: Int = 0, exponentBiasFVal: Int = 0, hiddenBitMaskFVal: Unsigned, infinityBitsFVal: Unsigned, mantissaMaskFVal: Unsigned, mantissaSizeFVal: Int = 0, maxDigitsFVal: Int = 0, maxExponentFVal: Int = 0, zeroFVal: F, asCastFFn: (Any?) -> F, exponentFFn: (F) -> Int, exponentLimitFFn: () -> Pair<Int, Int>, fromBitsFFn: (Unsigned) -> F, isSpecialFFn: (F) -> Boolean, mantissaFFn: (F) -> Unsigned, mantissaLimitFFn: () -> Int, nextPositiveFFn: (F) -> F, roundPositiveEvenFFn: (F) -> F, asCastUnsignedFn: (Any?) -> Unsigned): F where F : Number<F>, Unsigned : Integer<Unsigned> {
    when (val matchVal = fastPath(mantissa, mantExp, mantissaSizeFVal, zeroFVal, asCastFFn, exponentLimitFFn, mantissaLimitFFn)) {
        null -> {}
        else -> {
            val float = matchVal
            return float
        }
    }
    // Moderate path (use an extended 80-bit representation).
    val truncated = false
    val (fp, valid) = moderatePath<Unsigned, F>(mantissa, mantExp, truncated)
    if (valid) {
        return fp.intoFloat<Unsigned, F>(carryMaskFVal, defaultShiftFVal, denormalExponentFVal, exponentBiasFVal, hiddenBitMaskFVal, infinityBitsFVal, mantissaMaskFVal, mantissaSizeFVal, maxExponentFVal, zeroFVal, fromBitsFFn, asCastUnsignedFn)
    }
    val b = fp.intoDownwardFloat<Unsigned, F>(carryMaskFVal, defaultShiftFVal, denormalExponentFVal, exponentBiasFVal, hiddenBitMaskFVal, infinityBitsFVal, mantissaMaskFVal, mantissaSizeFVal, maxExponentFVal, zeroFVal, fromBitsFFn, asCastUnsignedFn)
    if (isSpecialFFn(b)) {
        // We have a non-finite number, we get to leave early.
        return b
    }
    // Slow path, fast path didn't work.
    val buffer = Buffer.new()
    val integer = buffer.format(mantissa).encodeToByteArray().map { it.toUByte() }
    val fraction = listOf()
    return bhcomp(b, integer, fraction, mantExp, carryMaskFVal, defaultShiftFVal, denormalExponentFVal, exponentBiasFVal, hiddenBitMaskFVal, infinityBitsFVal, mantissaMaskFVal, mantissaSizeFVal, maxDigitsFVal, maxExponentFVal, zeroFVal, exponentFFn, fromBitsFFn, mantissaFFn, nextPositiveFFn, roundPositiveEvenFFn, asCastUnsignedFn)
}

/**
 * Parse float from extracted float components.
 *
 * * `integer`     - Slice containing the integer digits.
 * * `fraction`    - Slice containing the fraction digits.
 * * `exponent`    - Parsed, 32-bit exponent.
 *
 * Precondition: The integer must not have leading zeros.
 */
public fun <Unsigned, F> parseTruncatedFloat(integer: List<UByte>, fraction: List<UByte>, exponent: Int, carryMaskFVal: ULong = 0uL, defaultShiftFVal: Int = 0, denormalExponentFVal: Int = 0, exponentBiasFVal: Int = 0, hiddenBitMaskFVal: Unsigned, infinityBitsFVal: Unsigned, mantissaMaskFVal: Unsigned, mantissaSizeFVal: Int = 0, maxDigitsFVal: Int = 0, maxExponentFVal: Int = 0, zeroFVal: F, exponentFFn: (F) -> Int, fromBitsFFn: (Unsigned) -> F, isSpecialFFn: (F) -> Boolean, mantissaFFn: (F) -> Unsigned, nextPositiveFFn: (F) -> F, roundPositiveEvenFFn: (F) -> F, asCastUnsignedFn: (Any?) -> Unsigned): F where F : Number<F>, Unsigned : Integer<Unsigned> {
    var fraction1 = fraction
    // Trim trailing zeroes from the fraction part.
    while (fraction1.last() == 48u.toUByte()) {
        fraction1 = ((fraction1).subList(0, fraction1.size - 1))
    }
    // Calculate the number of truncated digits.
    var truncated = 0
    var mantissa: ULong = 0uL
    val iter = ArrayDeque((ArrayDeque(integer)) + (fraction1))
    for (c in iter) {
        mantissa = when (val matchVal = addDigit(mantissa, toDigit(c)!!)) {
            null -> {
                truncated = 1 + iter.count()
                break
            }
            else -> {
                val v = matchVal
                v
            }
        }
    }
    val mantExp = mantissaExponent(exponent, fraction1.size, truncated)
    val isTruncated = true
    return fallbackPath(integer, fraction1, mantissa, exponent, mantExp, isTruncated, carryMaskFVal, defaultShiftFVal, denormalExponentFVal, exponentBiasFVal, hiddenBitMaskFVal, infinityBitsFVal, mantissaMaskFVal, mantissaSizeFVal, maxDigitsFVal, maxExponentFVal, zeroFVal, exponentFFn, fromBitsFFn, isSpecialFFn, mantissaFFn, nextPositiveFFn, roundPositiveEvenFFn, asCastUnsignedFn)
}
