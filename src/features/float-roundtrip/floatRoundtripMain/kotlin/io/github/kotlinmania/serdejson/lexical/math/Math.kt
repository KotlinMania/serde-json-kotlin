// port-lint: source lexical/math.rs
@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.serdejson.lexical.math

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.cmp.Ordering
import io.github.kotlinmania.rustlang.core.convert.AsRef
import io.github.kotlinmania.rustlang.core.num.leadingZeros
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.serdejson.lexical.math.large.compare
import io.github.kotlinmania.serdejson.lexical.math.small.bitLength
import io.github.kotlinmania.serdejson.lexical.math.small.iadd
import io.github.kotlinmania.serdejson.lexical.math.small.imul
import io.github.kotlinmania.serdejson.lexical.math.small.imulPow5
import io.github.kotlinmania.serdejson.lexical.math.small.ishl
import io.github.kotlinmania.serdejson.lexical.math.small.normalize
import io.github.kotlinmania.serdejson.lexical.num.Integer
import io.github.kotlinmania.serdejson.lexical.num.ZERO
import io.github.kotlinmania.serdejson.lexical.smallpowers.POW10_32
import io.github.kotlinmania.serdejson.lexical.smallpowers.POW10_64
import io.github.kotlinmania.serdejson.lexical.smallpowers.POW5_32
import io.github.kotlinmania.serdejson.lexical.smallpowers.POW5_64

// Building-blocks for arbitrary-precision math.
//
// These algorithms assume little-endian order for the large integer
// buffers, so for a `listOf(0, 1, 2, 3)`, `3` is the most significant limb,
// and `0` is the least significant limb.

// ALIASES
// -------
// Type for a single limb of the big integer.
//
// A limb is analogous to a digit in base10, except, it stores 32-bit
// or 64-bit numbers instead.
//
// This should be all-known 64-bit platforms supported by Rust.
// https://forge.rust-lang.org/platform-support.html
//
// Platforms where native 128-bit multiplication is explicitly supported:
// - x8664 (Supported via `MUL`).
// - mips64 (Supported via `DMULTU`, which `HI` and `LO` can be read-from).
//
// Platforms where native 64-bit multiplication is supported and
// you can extract hi-lo for 64-bit multiplications.
// aarch64 (Requires `UMULH` and `MUL` to capture high and low bits).
// powerpc64 (Requires `MULHDU` and `MULLD` to capture high and low bits).
//
// Platforms where native 128-bit multiplication is not supported,
// requiring software emulation.
// sparc64 (`UMUL` only supported double-word arguments).
// 32-BIT LIMB
public typealias Limb = UInt

public val POW5_LIMB: List<Limb> = POW5_32

public val POW10_LIMB: List<Limb> = POW10_32

public typealias Wide = ULong

public val POW5_LIMB1: List<Limb> = POW5_64

public val POW10_LIMB1: List<Limb> = POW10_64

/**
 * Cast to limb type.
 */
public fun <T : Integer<T>> asLimb(t: T): Limb = Limb.asCast(t)

/**
 * Cast to wide type.
 */
internal fun <T : Integer<T>> asWide(t: T): Wide = Wide.asCast(t)

// SPLIT
// -----

/**
 * Split u64 into limbs, in little-endian order.
 */
internal fun splitU64(x: ULong): UIntArray = uintArrayOf(asLimb(x), asLimb(x shr 32))

// HI64
// ----
// NONZERO

/**
 * Check if any of the remaining bits are non-zero.
 */
public fun <T : Integer<T>> nonzero(x: List<T>, rindex: Int, zeroTVal: T): Boolean {
    val len = x.size
    val slc = ((x).subList(0, len - rindex))
    return ArrayDeque(slc).asReversed().any({ x1 -> x1 != zeroTVal })
}

/**
 * Shift 64-bit integer to high 64-bits.
 */
internal fun u64ToHi641(r0: ULong): Pair<ULong, Boolean> {
    check(r0 != 0uL)
    val ls = r0.leadingZeros()
    return Pair(r0 shl ls.toInt(), false)
}

/**
 * Shift 2 64-bit integers to high 64-bits.
 */
internal fun u64ToHi642(r0: ULong, r1: ULong): Pair<ULong, Boolean> {
    check(r0 != 0uL)
    val ls = r0.leadingZeros()
    val rs = 64u - ls
    val v =
        when (ls) {
            0u -> r0
            else -> (r0 shl ls.toInt()) or (r1 shr rs.toInt())
        }
    val n = r1 shl ls.toInt() != 0uL
    return Pair(v, n)
}

/**
 * Trait to export the high 64-bits from a little-endian slice.
 */
public interface Hi64<T> : AsRef<List<T>> {
    /**
     * Get the hi64 bits from a 1-limb slice.
     */
    public fun hi641(): Pair<ULong, Boolean>

    /**
     * Get the hi64 bits from a 2-limb slice.
     */
    public fun hi642(): Pair<ULong, Boolean>

    /**
     * Get the hi64 bits from a 3-limb slice.
     */
    public fun hi643(): Pair<ULong, Boolean>

    /**
     * High-level exporter to extract the high 64 bits from a little-endian slice.
     */
    public fun hi64(): Pair<ULong, Boolean> =
        when (this.asRef().len()) {
            0 -> Pair(0uL, false)
            1 -> this.hi641()
            2 -> this.hi642()
            else -> this.hi643()
        }
}

public fun List<UInt>.hi641(): Pair<ULong, Boolean> {
    check(this.size == 1)
    val r0 = this[0].toULong()
    return u64ToHi641(r0)
}

public fun List<UInt>.hi642(): Pair<ULong, Boolean> {
    check(this.size == 2)
    val r0 = (this[1].toULong()) shl 32
    val r1 = this[0].toULong()
    return u64ToHi641(r0 or r1)
}

public fun List<UInt>.hi643(): Pair<ULong, Boolean> {
    check(this.size >= 3)
    val r0 = this[this.size - 1].toULong()
    val r1 = (this[this.size - 2].toULong()) shl 32
    val r2 = this[this.size - 3].toULong()
    val (v, n) = u64ToHi642(r0, r1 or r2)
    return Pair(v, n || nonzero(this, 3, UInt.ZERO))
}

public fun List<ULong>.hi641ULong(): Pair<ULong, Boolean> {
    check(this.size == 1)
    val r0 = this[0]
    return u64ToHi641(r0)
}

public fun List<ULong>.hi642ULong(): Pair<ULong, Boolean> {
    check(this.size >= 2)
    val r0 = this[this.size - 1]
    val r1 = this[this.size - 2]
    val (v, n) = u64ToHi642(r0, r1)
    return Pair(v, n || nonzero(this, 2, ULong.ZERO))
}

public fun List<ULong>.hi643ULong(): Pair<ULong, Boolean> = this.hi642()

// large
// TRAITS
// ------

/**
 * Traits for shared operations for big integers.
 *
 * None of these are implemented using normal traits, since these
 * are very expensive operations, and we want to deliberately
 * and explicitly use these functions.
 */
public interface Math<T> {
    /**
     * Get access to the underlying data
     */
    public fun data(): Vec<Limb, Global>

    /**
     * Get access to the underlying data
     */
    public fun dataMut(): Vec<Limb, Global>

    /**
     * Compare self to y.
     */
    public fun compare(y: T): Ordering = compare(this.data(), (y as Math<*>).data())

    /**
     * Get the high 64-bits from the bigint and if there are remaining bits.
     */
    public fun hi64(): Pair<ULong, Boolean> = this.data().asSlice().hi64()

    /**
     * Calculate the bit-length of the big-integer.
     * Returns usize.maxValue() if the value overflows,
     * IE, if `self.data().len()> Int.maxValue() / 8`.
     */
    public fun bitLength(): Int = bitLength(this.data())

    /**
     * Create new big integer from u64.
     */
    public fun fromU64(x: ULong): T

    /**
     * Normalize the integer, so any leading zero values are removed.
     */
    public fun normalize() {
        normalize(this.dataMut())
    }

    /**
     * AddAssign small integer.
     */
    public fun iaddSmall(y: Limb) {
        iadd(this.dataMut(), y)
    }

    /**
     * MulAssign small integer.
     */
    public fun imulSmall(y: Limb) {
        imul(this.dataMut(), y)
    }

    /**
     * Multiply by a power of 2.
     */
    public fun imulPow2(n: UInt) {
        this.ishl(n.toInt())
    }

    /**
     * Multiply by a power of 5.
     */
    public fun imulPow5(n: UInt) {
        imulPow5(this.dataMut(), n)
    }

    /**
     * MulAssign by a power of 10.
     */
    public fun imulPow10(n: UInt) {
        this.imulPow5(n)
        this.imulPow2(n)
    }

    /**
     * Shift-left the entire buffer n bits.
     */
    public fun ishl(n: Int) {
        ishl(this.dataMut(), n)
    }
}
