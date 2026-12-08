// port-lint: source lexical/errors.rs
package io.github.kotlinmania.serdejson.lexical.errors

import io.github.kotlinmania.rustlang.core.num.overflowingAdd
import io.github.kotlinmania.rustlang.core.num.wrappingAdd
import io.github.kotlinmania.rustlang.core.num.wrappingSub
import io.github.kotlinmania.serdejson.lexical.float.ExtendedFloat
import io.github.kotlinmania.serdejson.lexical.num.Integer
import io.github.kotlinmania.serdejson.lexical.num.Number
import io.github.kotlinmania.serdejson.lexical.rounding.lowerNHalfway
import io.github.kotlinmania.serdejson.lexical.rounding.lowerNMask

// Estimate the error in an 80-bit approximation of a float.
//
// This estimates the error in a floating-point representation.
//
// This implementation is loosely based off the Golang implementation,
// found here: <https://golang.org/src/strconv/atof.go>

public interface FloatErrors {
    /**
     * Get the full error scale.
     */
    public fun errorScale(): UInt

    /**
     * Get the half error scale.
     */
    public fun errorHalfscale(): UInt

    /**
     * Determine if the number of errors is tolerable for float precision.
     */
    public fun <Unsigned, F : Number<F>> errorIsAccurate(count: UInt, fp: ExtendedFloat): Boolean where Unsigned : Integer<Unsigned>

    public companion object {
        public fun errorScale(): UInt = floatErrorsErrorScaleULong()
        public fun errorHalfscale(): UInt = floatErrorsErrorHalfscaleULong()
        public fun errorIsAccurate(count: UInt, fp: ExtendedFloat, exponentBiasFVal: Int = 0, mantissaSizeFVal: Int = 0): Boolean = floatErrorsErrorIsAccurateULong(count, fp, exponentBiasFVal, mantissaSizeFVal)
    }
}

/**
 * Check if the error is accurate with a round-nearest rounding scheme.
 */
internal fun nearestErrorIsAccurate(errors: ULong, fp: ExtendedFloat, extrabits: ULong): Boolean {
    // Round-to-nearest, need to use the halfway point.
    return if (extrabits == 65uL) {
        // Underflow, we have a shift larger than the mantissa.
        // Representation is valid **only** if the value is close enough
        // overflow to the next bit within errors. If it overflows,
        // the representation is **not** valid.
        !fp.mant.overflowingAdd(errors).second
    } else {
        val mask: ULong = lowerNMask(extrabits)
        val extra: ULong = fp.mant and mask
        // Round-to-nearest, need to check if we're close to halfway.
        // IE, b10100 | 100000, where `|` signifies the truncation point.
        val halfway: ULong = lowerNHalfway(extrabits)
        val cmp1 = halfway.wrappingSub(errors) < extra
        val cmp2 = extra < halfway.wrappingAdd(errors)
        // If both comparisons are true, we have significant rounding error,
        // and the value cannot be exactly represented. Otherwise, the
        // representation is valid.
        !(cmp1 && cmp2)
    }
}

public fun floatErrorsErrorScaleULong(): UInt = 8u

public fun floatErrorsErrorHalfscaleULong(): UInt = ULong.errorScale() / 2u

public fun floatErrorsErrorIsAccurateULong(count: UInt, fp: ExtendedFloat, exponentBiasFVal: Int = 0, mantissaSizeFVal: Int = 0): Boolean {
    // Determine if extended-precision float is a good approximation.
    // If the error has affected too many units, the float will be
    // inaccurate, or if the representation is too close to halfway
    // that any operations could affect this halfway representation.
    // See the documentation for dtoa for more information.
    val bias = -(exponentBiasFVal - mantissaSizeFVal)
    val denormalExp = bias - 63
    // This is always a valid u32, since (denormalExp - fp.exp)
    // will always be positive and the significand size is (23, 52).
    val extrabits =
        if (fp.exp <= denormalExp) {
            64 - mantissaSizeFVal + denormalExp - fp.exp
        } else {
            63 - mantissaSizeFVal
        }
    // Our logic is as follows: we want to determine if the actual
    // mantissa and the errors during calculation differ significantly
    // from the rounding point. The rounding point for round-nearest
    // is the halfway point, IE, this when the truncated bits start
    // with b1000..., while the rounding point for the round-toward
    // is when the truncated bits are equal to 0.
    // To do so, we can check whether the rounding point +/- the error
    // are >/< the actual lower n bits.
    //
    // For whether we need to use signed or unsigned types for this
    // analysis, see this example, using u8 rather than u64 to simplify
    // things.
    //
    // # Comparisons
    // cmp1 = (halfway - errors) < extra
    // cmp1 = extra < (halfway + errors)
    //
    // # Large Extrabits, Low Errors
    //
    // extrabits = 8
    // halfway          =  0b10000000
    // extra            =  0b10000010
    // errors           =  0b00000100
    // halfway - errors =  0b01111100
    // halfway + errors =  0b10000100
    //
    // Unsigned:
    // halfway - errors = 124
    // halfway + errors = 132
    // extra            = 130
    // cmp1             = true
    // cmp2             = true
    // Signed:
    // halfway - errors = 124
    // halfway + errors = -124
    // extra            = -126
    // cmp1             = false
    // cmp2             = true
    //
    // # Conclusion
    //
    // Since errors will always be small, and since we want to detect
    // if the representation is accurate, we need to use an **unsigned**
    // type for comparisons.
    val extrabits1 = extrabits.toULong()
    val errors = count.toULong()
    if (extrabits1 > 65uL) {
        // Underflow, we have a literal 0.
        return true
    }
    return nearestErrorIsAccurate(errors, fp, extrabits1)
}
