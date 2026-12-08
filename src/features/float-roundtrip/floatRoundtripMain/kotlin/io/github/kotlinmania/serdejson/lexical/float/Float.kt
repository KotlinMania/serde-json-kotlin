// port-lint: source lexical/float.rs
package io.github.kotlinmania.serdejson.lexical.float

import io.github.kotlinmania.rustlang.core.num.leadingZeros
import io.github.kotlinmania.serdejson.lexical.bhcomp.roundNearestTieEven
import io.github.kotlinmania.serdejson.lexical.num.FULL
import io.github.kotlinmania.serdejson.lexical.num.HIMASK
import io.github.kotlinmania.serdejson.lexical.num.Integer
import io.github.kotlinmania.serdejson.lexical.num.LOMASK
import io.github.kotlinmania.serdejson.lexical.num.Number
import io.github.kotlinmania.serdejson.lexical.num.asU64
import io.github.kotlinmania.serdejson.lexical.rounding.roundDownward
import io.github.kotlinmania.serdejson.lexical.rounding.roundToNative
import io.github.kotlinmania.serdejson.lexical.shift.shl

/**
 * Extended precision floating-point type.
 *
 * Private implementation, exposed only for testing purposes.
 */
public open class ExtendedFloat(
    /**
     * Mantissa for the extended-precision float.
     */
    public var mant: ULong,
    /**
     * Binary exponent for the extended-precision float.
     */
    public var exp: Int,
) {
    public open fun clone(): ExtendedFloat = ExtendedFloat(mant, exp)

    // PROPERTIES
    // OPERATIONS

    /**
     * Multiply two normalized extended-precision floats, as if by `a * b`.
     *
     * The precision is maximal when the numbers are normalized, however,
     * decent precision will occur as long as both values have high bits
     * set. The result is not normalized.
     *
     * Algorithm:
     *     1. Non-signed multiplication of mantissas (requires 2x as many bits as input).
     *     2. Normalization of the result (not done here).
     *     3. Addition of exponents.
     */
    public open fun mul(b: ExtendedFloat): ExtendedFloat {
        // Logic check, values must be decently normalized prior to multiplication.
        check((this.mant and ULong.HIMASK != 0uL) && (b.mant and ULong.HIMASK != 0uL))
        // Extract high-and-low masks.
        val ah = this.mant shr ULong.HALF.toInt()
        val al = this.mant and ULong.LOMASK
        val bh = b.mant shr ULong.HALF.toInt()
        val bl = b.mant and ULong.LOMASK
        // Get our products
        val ahBl = ah * bl
        val alBh = al * bh
        val alBl = al * bl
        val ahBh = ah * bh
        var tmp = (ahBl and ULong.LOMASK) + (alBh and ULong.LOMASK) + (alBl shr ULong.HALF.toInt())
        // round up
        tmp += 1uL shl (ULong.HALF - 1).toInt()
        return ExtendedFloat(mant = ahBh + (ahBl shr ULong.HALF.toInt()) + (alBh shr ULong.HALF.toInt()) + (tmp shr ULong.HALF.toInt()), exp = this.exp + b.exp + ULong.FULL)
    }

    /**
     * Multiply in-place, as if by `a * b`.
     *
     * The result is not normalized.
     */
    public open fun imul(b: ExtendedFloat) {
        var selfMut = this
        selfMut = selfMut.mul(b)
    }

    // NORMALIZE

    /**
     * Normalize float-point number.
     *
     * Shift the mantissa so the number of leading zeros is 0, or the value
     * itself is 0.
     *
     * Get the number of bytes shifted.
     */
    public open fun normalize(): UInt {
        // Note:
        // Using the cltz intrinsic via leadingZeros is way faster (~10x)
        // than shifting 1-bit at a time, via while loop, and also way
        // faster (~2x) than an unrolled loop that checks at 32, 16, 4,
        // 2, and 1 bit.
        //
        // Using a modulus of pow2 (which will get optimized to a bitwise
        // and with 0x3F or faster) is slightly slower than an if/then,
        // however, removing the if/then will likely optimize more branched
        // code as it removes conditional logic.
        // Calculate the number of leading zeros, and then zero-out
        // any overflowing bits, to avoid shl overflow when self.mant == 0.
        val shift =
            if (this.mant == 0uL) {
                0
            } else {
                this.mant.leadingZeros()
            }
        shl(this, shift.toInt())
        return shift
    }

    // ROUND

    /**
     * Lossy round float-point number to native mantissa boundaries.
     */
    public open fun <F> roundToNative(algorithm: (ExtendedFloat, Int) -> Unit, carryMaskFVal: ULong = 0uL, defaultShiftFVal: Int = 0, denormalExponentFVal: Int = 0, mantissaSizeFVal: Int = 0, maxExponentFVal: Int = 0) where F : Number<F> {
        io.github.kotlinmania.serdejson.lexical.float.roundToNative<Unsigned, F>(this, algorithm, carryMaskFVal, defaultShiftFVal, denormalExponentFVal, mantissaSizeFVal, maxExponentFVal)
    }

    // INTO

    /**
     * Convert into default-rounded, lower-precision native float.
     */
    public open fun <Unsigned, F : Number<F>> intoFloat(carryMaskFVal: ULong = 0uL, defaultShiftFVal: Int = 0, denormalExponentFVal: Int = 0, exponentBiasFVal: Int = 0, hiddenBitMaskFVal: Unsigned, infinityBitsFVal: Unsigned, mantissaMaskFVal: Unsigned, mantissaSizeFVal: Int = 0, maxExponentFVal: Int = 0, zeroFVal: F, fromBitsFFn: (Unsigned) -> F, asCastUnsignedFn: (Any?) -> Unsigned): F where Unsigned : Integer<Unsigned> {
        this.roundToNative<Unsigned, F>(roundNearestTieEven, carryMaskFVal, defaultShiftFVal, denormalExponentFVal, mantissaSizeFVal, maxExponentFVal)
        return io.github.kotlinmania.serdejson.lexical.float.intoFloat(this, denormalExponentFVal, exponentBiasFVal, hiddenBitMaskFVal, infinityBitsFVal, mantissaMaskFVal, mantissaSizeFVal, maxExponentFVal, zeroFVal, fromBitsFFn, asCastUnsignedFn)
    }

    /**
     * Convert into downward-rounded, lower-precision native float.
     */
    public open fun <Unsigned, F : Number<F>> intoDownwardFloat(carryMaskFVal: ULong = 0uL, defaultShiftFVal: Int = 0, denormalExponentFVal: Int = 0, exponentBiasFVal: Int = 0, hiddenBitMaskFVal: Unsigned, infinityBitsFVal: Unsigned, mantissaMaskFVal: Unsigned, mantissaSizeFVal: Int = 0, maxExponentFVal: Int = 0, zeroFVal: F, fromBitsFFn: (Unsigned) -> F, asCastUnsignedFn: (Any?) -> Unsigned): F where Unsigned : Integer<Unsigned> {
        this.roundToNative<Unsigned, F>(roundDownward, carryMaskFVal, defaultShiftFVal, denormalExponentFVal, mantissaSizeFVal, maxExponentFVal)
        return intoFloat(this, denormalExponentFVal, exponentBiasFVal, hiddenBitMaskFVal, infinityBitsFVal, mantissaMaskFVal, mantissaSizeFVal, maxExponentFVal, zeroFVal, fromBitsFFn, asCastUnsignedFn)
    }

    public companion object {
        // FROM

        /**
         * Create extended float from native float.
         */
        public fun <Unsigned, F : Number<F>> fromFloat(f: F, exponentFFn: (F) -> Int, mantissaFFn: (F) -> Unsigned): ExtendedFloat where Unsigned : Integer<Unsigned> = io.github.kotlinmania.serdejson.lexical.float.fromFloat(f, exponentFFn, mantissaFFn)
    }
}

// FROM FLOAT
// Import ExtendedFloat from native float.
public fun <Unsigned, F> fromFloat(f: F, exponentFFn: (F) -> Int, mantissaFFn: (F) -> Unsigned): ExtendedFloat where F : Number<F>, Unsigned : Integer<Unsigned> = ExtendedFloat(mant = ULong.asCast(mantissaFFn(f)), exp = exponentFFn(f))

// INTO FLOAT
// Export extended-precision float to native float.
//
// The extended-precision float must be in native float representation,
// with overflow/underflow appropriately handled.
public fun <Unsigned, F> intoFloat(fp: ExtendedFloat, denormalExponentFVal: Int = 0, exponentBiasFVal: Int = 0, hiddenBitMaskFVal: Unsigned, infinityBitsFVal: Unsigned, mantissaMaskFVal: Unsigned, mantissaSizeFVal: Int = 0, maxExponentFVal: Int = 0, zeroFVal: F, fromBitsFFn: (Unsigned) -> F, asCastUnsignedFn: (ULong) -> Unsigned): F where F : Number<F>, Unsigned : Integer<Unsigned> {
    // Export floating-point number.
    return if (fp.mant == 0uL || fp.exp < denormalExponentFVal) {
        // sub-denormal, underflow
        zeroFVal
    } else if (fp.exp >= maxExponentFVal) {
        // overflow
        fromBitsFFn(infinityBitsFVal)
    } else {
        // calculate the exp and fraction bits, and return a float from bits.
        val exp: ULong
        if ((fp.exp == denormalExponentFVal) && (fp.mant and hiddenBitMaskFVal.asU64()) == 0uL) {
            exp = 0uL
        } else {
            exp = (fp.exp + exponentBiasFVal).toULong()
        }
        val exp1 = exp shl mantissaSizeFVal.toInt()
        val mant = fp.mant and mantissaMaskFVal.asU64()
        fromBitsFFn(F.Unsigned.asCast(mant or exp1))
    }
}
