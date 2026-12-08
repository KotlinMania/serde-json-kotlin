// port-lint: source lexical/num.rs
package io.github.kotlinmania.serdejson.lexical.num

import io.github.kotlinmania.rustlang.core.U128
import io.github.kotlinmania.rustlang.core.ops.arith.Add
import io.github.kotlinmania.rustlang.core.ops.bit.BitAnd
import io.github.kotlinmania.rustlang.core.ops.bit.Shr
import io.github.kotlinmania.rustlang.core.num.f64.isSignPositive as coreNumIsSignPositive

// Utilities for Rust numbers.

/**
 * Precalculated values of radix**i for i in range [0, arr.len()-1].
 * Each value can be **exactly** represented as that type.
 */
public val F32_POW10: FloatArray = floatArrayOf(1.0f, 10.0f, 100.0f, 1000.0f, 10000.0f, 100000.0f, 1000000.0f, 10000000.0f, 100000000.0f, 1000000000.0f, 10000000000.0f)

/**
 * Precalculated values of radix**i for i in range [0, arr.len()-1].
 * Each value can be **exactly** represented as that type.
 */
public val F64_POW10: DoubleArray = doubleArrayOf(1.0, 10.0, 100.0, 1000.0, 10000.0, 100000.0, 1000000.0, 10000000.0, 100000000.0, 1000000000.0, 10000000000.0, 100000000000.0, 1000000000000.0, 10000000000000.0, 100000000000000.0, 1000000000000000.0, 10000000000000000.0, 100000000000000000.0, 1000000000000000000.0, 10000000000000000000.0, 100000000000000000000.0, 1000000000000000000000.0, 10000000000000000000000.0)

/**
 * Type that can be converted to primitive with `as`.
 */
public interface AsPrimitive {
    public fun asU32(): UInt

    public fun asU64(): ULong

    public fun asU128(): U128

    public fun asUsize(): Int

    public fun asF32(): kotlin.Float

    public fun asF64(): Double
}

public fun UInt.asU32(): UInt = this

public fun UInt.asU64(): ULong = this.toULong()

public fun UInt.asU128(): U128 = U128.fromUInt(this)

public fun UInt.asUsize(): Int = this.toInt()

public fun UInt.asF32(): kotlin.Float = this.toFloat()

public fun UInt.asF64(): Double = this.toDouble()

public fun ULong.asU32(): UInt = this.toUInt()

public fun ULong.asU64(): ULong = this

public fun ULong.asU128(): U128 = U128.fromULong(this)

public fun ULong.asUsize(): Int = this.toInt()

public fun ULong.asF32(): kotlin.Float = this.toFloat()

public fun ULong.asF64(): Double = this.toDouble()

public fun U128.asU32(): UInt = this.toUInt()

public fun U128.asU64(): ULong = this.toULong()

public fun U128.asU128(): U128 = this

public fun U128.asUsize(): Int = this.toInt()

public fun U128.asF32(): kotlin.Float = this.toFloat()

public fun U128.asF64(): Double = this.toDouble()

public fun Int.asU32(): UInt = this.toUInt()

public fun Int.asU64(): ULong = this.toULong()

public fun Int.asU128(): U128 = U128.fromInt(this)

public fun Int.asUsize(): Int = this

public fun Int.asF32(): kotlin.Float = this.toFloat()

public fun Int.asF64(): Double = this.toDouble()

public fun kotlin.Float.asU32(): UInt = this.coerceAtLeast(0.0f).toUInt()

public fun kotlin.Float.asU64(): ULong = this.coerceAtLeast(0.0f).toULong()

public fun kotlin.Float.asU128(): U128 = U128.fromULong(this.coerceAtLeast(0.0f).toULong())

public fun kotlin.Float.asUsize(): Int = this.coerceAtLeast(0.0f).toInt()

public fun kotlin.Float.asF32(): kotlin.Float = this

public fun kotlin.Float.asF64(): Double = this.toDouble()

public fun Double.asU32(): UInt = this.coerceAtLeast(0.0).toUInt()

public fun Double.asU64(): ULong = this.coerceAtLeast(0.0).toULong()

public fun Double.asU128(): U128 = U128.fromULong(this.coerceAtLeast(0.0).toULong())

public fun Double.asUsize(): Int = this.coerceAtLeast(0.0).toInt()

public fun Double.asF32(): kotlin.Float = this.toFloat()

public fun Double.asF64(): Double = this

/**
 * An interface for casting between machine scalars.
 */
public interface AsCast<T> : AsPrimitive {
    /**
     * Creates a number from another value that can be converted into
     * a primitive via the `AsPrimitive` trait.
     */
    public fun <N : AsPrimitive> asCast(n: N): T
}

public fun <N : AsPrimitive> asCastUInt(n: N): UInt = n.asU32()

public fun <N : AsPrimitive> asCastULong(n: N): ULong = n.asU64()

public fun <N : AsPrimitive> asCastU128(n: N): U128 = n.asU128()

public fun <N : AsPrimitive> asCastInt(n: N): Int = n.asUsize()

public fun <N : AsPrimitive> asCastFloat(n: N): kotlin.Float = n.asF32()

public fun <N : AsPrimitive> asCastDouble(n: N): Double = n.asF64()

/**
 * Numerical type trait.
 */
public interface Number<T : Number<T>> : AsCast<T>, Add<T, T>

/**
 * Defines a trait that supports integral operations.
 */
public interface Integer<T : Integer<T>> : Number<T>, BitAnd<T, T>, Shr<Int, T> {
    public val ZERO: T
}

public val UInt.Companion.ZERO: UInt get() = 0u

public val ULong.Companion.ZERO: ULong get() = 0uL

public val ZERO: U128 = U128(0x0uL, 0x0uL)

public val Int.Companion.ZERO: Int get() = 0

/**
 * Type trait for the mantissa type.
 */
public interface Mantissa<T : Mantissa<T>> : Integer<T> {
    /**
     * Mask to extract the high bits from the integer.
     */
    public val HIMASK: T

    /**
     * Mask to extract the low bits from the integer.
     */
    public val LOMASK: T

    /**
     * Full size of the integer, in bits.
     */
    public val FULL: Int

    /**
     * Half size of the integer, in bits.
     */
    public val HALF: Int
        get() = T.FULL / 2
}

public val ULong.Companion.HIMASK: ULong get() = 0xFFFFFFFF00000000uL

public val ULong.Companion.LOMASK: ULong get() = 0x00000000FFFFFFFFuL

public val ULong.Companion.FULL: Int get() = 64

/**
 * Get exact exponent limit for radix.
 */
public interface Float<T : Float<T, Unsigned>, Unsigned> : Number<T> where Unsigned : Integer<Unsigned> {
    /**
     * Literal zero.
     */
    public val ZERO: T

    /**
     * Maximum number of digits that can contribute in the mantissa.
     *
     * We can exactly represent a float in radix `b` from radix 2 if
     * `b` is divisible by 2. This function calculates the exact number of
     * digits required to exactly represent that float.
     *
     * According to the "Handbook of Floating Point Arithmetic",
     * for IEEE754, with emin being the min exponent, p2 being the
     * precision, and b being the radix, the number of digits follows as:
     *
     * `−emin + p2 + ⌊(emin + 1) log(2, b) − log(1 − 2^(−p2), b)⌋`
     *
     * For f32, this follows as:
     *     emin = -126
     *     p2 = 24
     *
     * For f64, this follows as:
     *     emin = -1022
     *     p2 = 53
     *
     * In Python:
     *     `- emin + p2 + math.floor((emin + 1) * math.log(2, b) - math.log(1 - 2 * * (- p2), b))`
     *
     * This was used to calculate the maximum number of digits for [2, 36].
     */
    public val MAX_DIGITS: Int

    /**
     * Bitmask for the exponent, including the hidden bit.
     */
    public val EXPONENT_MASK: Unsigned

    /**
     * Bitmask for the hidden bit in exponent, which is an implicit 1 in the fraction.
     */
    public val HIDDEN_BIT_MASK: Unsigned

    /**
     * Bitmask for the mantissa (fraction), excluding the hidden bit.
     */
    public val MANTISSA_MASK: Unsigned

    /**
     * Positive infinity as bits.
     */
    public val INFINITY_BITS: Unsigned

    /**
     * Size of the significand (mantissa) without hidden bit.
     */
    public val MANTISSA_SIZE: Int

    /**
     * Bias of the exponent
     */
    public val EXPONENT_BIAS: Int

    /**
     * Exponent portion of a denormal float.
     */
    public val DENORMAL_EXPONENT: Int

    /**
     * Maximum exponent value in float.
     */
    public val MAX_EXPONENT: Int

    /**
     * Default number of bits to shift (or 64 - mantissa size - 1).
     */
    public val DEFAULT_SHIFT: Int

    /**
     * Mask to determine if a full-carry occurred (1 in bit above hidden bit).
     */
    public val CARRY_MASK: ULong

    /**
     * Get min and max exponent limits (exact) from radix.
     */
    public fun exponentLimit(): Pair<Int, Int>

    /**
     * Get the number of digits that can be shifted from exponent to mantissa.
     */
    public fun mantissaLimit(): Int

    public fun pow10(n: Int): T

    public fun fromBits(u: Unsigned): T

    public fun toBits(): Unsigned

    public fun isSignPositive(): Boolean

    /**
     * Returns true if the float is a denormal.
     */
    public fun isDenormal(zeroUnsignedVal: Unsigned): Boolean = this.toBits() and this.EXPONENT_MASK == zeroUnsignedVal

    /**
     * Returns true if the float is a NaN or Infinite.
     */
    public fun isSpecial(): Boolean = this.toBits() and this.EXPONENT_MASK == this.EXPONENT_MASK

    /**
     * Returns true if the float is infinite.
     */
    public fun isInf(zeroUnsignedVal: Unsigned): Boolean = this.isSpecial() && (this.toBits() and this.MANTISSA_MASK) == zeroUnsignedVal

    /**
     * Get exponent component from the float.
     */
    public fun exponent(): Int {
        if (this.isDenormal()) {
            return this.DENORMAL_EXPONENT
        }
        val bits = this.toBits()
        val biasedE = ((bits and this.EXPONENT_MASK) shr this.MANTISSA_SIZE.toInt()).asU32()
        return biasedE.toInt() - this.EXPONENT_BIAS
    }

    /**
     * Get mantissa (significand) component from float.
     */
    public fun mantissa(): Unsigned {
        val bits = this.toBits()
        val s = bits and this.MANTISSA_MASK
        return if (!this.isDenormal()) {
            s + this.HIDDEN_BIT_MASK
        } else {
            s
        }
    }

    /**
     * Get next greater float for a positive float.
     * Value must be >= 0.0 and < INFINITY.
     */
    public fun nextPositive(asCastUnsignedFn: (UInt) -> Unsigned): T {
        check(this.isSignPositive() && !this.isInf())
        return this.fromBits(this.toBits() + T.Unsigned.asCast(1u))
    }

    /**
     * Round a positive number to even.
     */
    public fun roundPositiveEven(asCastUnsignedFn: (UInt) -> Unsigned): T =
        if (this.mantissa() and T.Unsigned.asCast(1u) == T.Unsigned.asCast(1u)) {
            this.nextPositive()
        } else {}
}

public val ZERO1: kotlin.Float = 0.0f

public val MAX_DIGITS: Int = 114

public val EXPONENT_MASK: UInt = 0x7F800000u

public val HIDDEN_BIT_MASK: UInt = 0x00800000u

public val MANTISSA_MASK: UInt = 0x007FFFFFu

public val INFINITY_BITS: UInt = 0x7F800000u

public val MANTISSA_SIZE: Int = 23

public val EXPONENT_BIAS: Int = 127 + kotlin.Float.MANTISSA_SIZE

public val DENORMAL_EXPONENT: Int = 1 - kotlin.Float.EXPONENT_BIAS

public val MAX_EXPONENT: Int = 0xFF - kotlin.Float.EXPONENT_BIAS

public val DEFAULT_SHIFT: Int = ULong.FULL - kotlin.Float.MANTISSA_SIZE - 1

public val CARRY_MASK: ULong = 0x1000000uL

public fun floatExponentLimitFloat(): Pair<Int, Int> = Pair(-10, 10)

public fun floatMantissaLimitFloat(): Int = 7

public fun kotlin.Float.pow10(n: Int): kotlin.Float {
    // Check the exponent is within bounds in debug builds.
    check(run {
        val (min, max) = floatExponentLimitFloat()
        n >= min && n <= max
    })
    return if (n > 0) {
        this * F32_POW10[n]
    } else {
        this / F32_POW10[-n]
    }
}

public fun floatFromBitsFloat(u: UInt): kotlin.Float = kotlin.Float.fromBits(u.toInt())

public fun kotlin.Float.toBits(): UInt = this.toRawBits().toUInt()

public fun kotlin.Float.isSignPositive(): Boolean = this.coreNumIsSignPositive()

public val Double.Companion.ZERO: Double get() = 0.0

public val Double.Companion.MAX_DIGITS: Int get() = 769

public val Double.Companion.EXPONENT_MASK: ULong get() = 0x7FF0000000000000uL

public val Double.Companion.HIDDEN_BIT_MASK: ULong get() = 0x0010000000000000uL

public val Double.Companion.MANTISSA_MASK: ULong get() = 0x000FFFFFFFFFFFFFuL

public val Double.Companion.INFINITY_BITS: ULong get() = 0x7FF0000000000000uL

public val Double.Companion.MANTISSA_SIZE: Int get() = 52

public val Double.Companion.EXPONENT_BIAS: Int get() = 1023 + Double.MANTISSA_SIZE

public val Double.Companion.DENORMAL_EXPONENT: Int get() = 1 - Double.EXPONENT_BIAS

public val Double.Companion.MAX_EXPONENT: Int get() = 0x7FF - Double.EXPONENT_BIAS

public val Double.Companion.DEFAULT_SHIFT: Int get() = ULong.FULL - Double.MANTISSA_SIZE - 1

public val Double.Companion.CARRY_MASK: ULong get() = 0x20000000000000uL

public fun floatExponentLimitDouble(): Pair<Int, Int> = Pair(-22, 22)

public fun floatMantissaLimitDouble(): Int = 15

public fun Double.pow10(n: Int): Double {
    // Check the exponent is within bounds in debug builds.
    check(run {
        val (min, max) = floatExponentLimitDouble()
        n >= min && n <= max
    })
    return if (n > 0) {
        this * F64_POW10[n]
    } else {
        this / F64_POW10[-n]
    }
}

public fun floatFromBitsDouble(u: ULong): Double = Double.fromBits(u.toLong())

public fun Double.toBits(): ULong = this.toRawBits().toULong()

public fun Double.isSignPositive(): Boolean = this.coreNumIsSignPositive()
