// port-lint: source lexical/cached.rs
package io.github.kotlinmania.serdejson.lexical.cached

import io.github.kotlinmania.serdejson.lexical.float.ExtendedFloat

// Cached powers trait for extended-precision floats.

// POWERS

/**
 * Precalculated powers that uses two-separate arrays for memory-efficiency.
 */
public open class ExtendedFloatArray(
    // Pre-calculated mantissa for the powers.
    public var mant: List<ULong>,
    // Pre-calculated binary exponents for the powers.
    public var exp: List<Int>,
) {
    /**
     * Allow indexing of values without bounds checking
     */
    public open fun getExtendedFloat(index: Int): ExtendedFloat {
        val mant = this.mant[index]
        val exp = this.exp[index]
        return ExtendedFloat(mant = mant, exp = exp)
    }

    public open fun len(): Int = this.mant.size

    public companion object
}

// MODERATE PATH POWERS

/**
 * Precalculated powers of base N for the moderate path.
 */
public open class ModeratePathPowers(
    // Pre-calculated small powers.
    @get:kotlin.jvm.JvmName("smallField") public var small: ExtendedFloatArray,
    // Pre-calculated large powers.
    @get:kotlin.jvm.JvmName("largeField") public var large: ExtendedFloatArray,
    /**
     * Pre-calculated small powers as 64-bit integers
     */
    @get:kotlin.jvm.JvmName("smallIntField") public var smallInt: List<ULong>,
    // Step between large powers and number of small powers.
    public var step: Int,
    // Exponent bias for the large powers.
    public var bias: Int,
) {
    /**
     * Allow indexing of values without bounds checking
     */
    public open fun getSmall(index: Int): ExtendedFloat = this.small.getExtendedFloat(index)

    public open fun getLarge(index: Int): ExtendedFloat = this.large.getExtendedFloat(index)

    public open fun getSmallInt(index: Int): ULong = this.smallInt[index]

    public companion object
}

// CACHED EXTENDED POWERS

/**
 * Cached powers as a trait for a floating-point type.
 */
public interface ModeratePathCache {
    /**
     * Get cached powers.
     */
    public fun getPowers(): ModeratePathPowers

    public companion object {
        public fun getPowers(): ModeratePathPowers = moderatePathCacheGetPowersExtendedFloat()
    }
}

public fun moderatePathCacheGetPowersExtendedFloat(): ModeratePathPowers = io.github.kotlinmania.serdejson.lexical.cachedfloat80.getPowers()
