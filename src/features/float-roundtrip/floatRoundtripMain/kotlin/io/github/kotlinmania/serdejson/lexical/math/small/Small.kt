// port-lint: source lexical/math.rs
package io.github.kotlinmania.serdejson.lexical.math.small

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.sizeOf
import io.github.kotlinmania.rustlang.core.num.checkedMul
import io.github.kotlinmania.rustlang.core.num.leadingZeros
import io.github.kotlinmania.rustlang.core.ops.range.Bound
import io.github.kotlinmania.rustlang.core.ops.range.RangeBounds
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.serdejson.lexical.largepowers32.POW5
import io.github.kotlinmania.serdejson.lexical.math.Limb
import io.github.kotlinmania.serdejson.lexical.math.POW5_LIMB
import io.github.kotlinmania.serdejson.lexical.math.large.KARATSUBA_CUTOFF
import io.github.kotlinmania.serdejson.lexical.math.scalar.isub

// ADDITION

/**
 * Implied AddAssign implementation for adding a small integer to bigint.
 *
 * Allows us to choose a start-index in x to store, to allow incrementing
 * from a non-zero start.
 */
public fun iaddImpl(x: Vec<Limb, Global>, y: Limb, xstart: Int) {
    if (x.len() <= xstart) {
        x.push(y)
    } else {
        // Initial add
        var carry = iadd(x.get(xstart), y)
        // Increment until overflow stops occurring.
        var size = xstart + 1
        while (carry && size < x.len()) {
            carry = iadd(x.get(size), 1u)
            size += 1
        }
        // If we overflowed the buffer entirely, need to add 1 to the end
        // of the buffer.
        if (carry) {
            x.push(1)
        }
    }
}

/**
 * AddAssign small integer to bigint.
 */
public fun iadd(x: Vec<Limb, Global>, y: Limb) {
    iaddImpl(x, y, 0)
}

// SUBTRACTION

/**
 * SubAssign small integer to bigint.
 * Does not do overflowing subtraction.
 */
public fun isubImpl(x: Vec<Limb, Global>, y: Limb, xstart: Int) {
    check(x.len() > xstart && (x.get(xstart) >= y || x.len() > xstart + 1))
    // Initial subtraction
    var carry = isub(x.get(xstart), y)
    // Increment until overflow stops occurring.
    var size = xstart + 1
    while (carry && size < x.len()) {
        carry = isub(x.get(size), 1u)
        size += 1
    }
    normalize(x)
}

// MULTIPLICATION

/**
 * MulAssign small integer to bigint.
 */
public fun imul(x: Vec<Limb, Global>, y: Limb) {
    // Multiply iteratively over all elements, adding the carry each time.
    var carry: Limb = 0u
    for (xi in x) {
        carry = imul(xi, y, carry)
    }
    // Overflow of value, add to end.
    if (carry != 0u) {
        x.push(carry)
    }
}

/**
 * Mul small integer to bigint.
 */
public fun mul(x: List<Limb>, y: Limb): Vec<Limb, Global> {
    val z: Vec<Limb, Global> = Vec.default()
    z.extendFromSlice(x)
    imul(z, y)
    return z
}

/**
 * MulAssign by a power.
 *
 * Theoretically...
 *
 * Use an exponentiation by squaring method, since it reduces the time
 * complexity of the multiplication to ~`O(log(n))` for the squaring,
 * and `O(n * m)` for the result. Since `m` is typically a lower-order
 * factor, this significantly reduces the number of multiplications
 * we need to do. Iteratively multiplying by small powers follows
 * the nth triangular number series, which scales as `O(p ^ 2)`, but
 * where `p` is `n + m`. In short, it scales very poorly.
 *
 * Practically....
 *
 * Exponentiation by Squaring:
 *     running 2 tests
 *     test bigcompF32Lexical ... bench:       1,018 ns/iter (+/- 78)
 *     test bigcompF64Lexical ... bench:       3,639 ns/iter (+/- 1,007)
 *
 * Exponentiation by Iterative Small Powers:
 *     running 2 tests
 *     test bigcompF32Lexical ... bench:         518 ns/iter (+/- 31)
 *     test bigcompF64Lexical ... bench:         583 ns/iter (+/- 47)
 *
 * Exponentiation by Iterative Large Powers (of 2):
 *     running 2 tests
 *     test bigcompF32Lexical ... bench:         671 ns/iter (+/- 31)
 *     test bigcompF64Lexical ... bench:       1,394 ns/iter (+/- 47)
 *
 * Even using worst-case scenarios, exponentiation by squaring is
 * significantly slower for our workloads. Just multiply by small powers,
 * in simple cases, and use precalculated large powers in other cases.
 */
public fun imulPow5(x: Vec<Limb, Global>, n: UInt) {
    val n1 = n
    val smallPowers = POW5_LIMB
    val largePowers = POW5
    if (n1 == 0u) {
        // No exponent, just return.
        // The 0-index of the large powers is `2 ^ 0`, which is 1, so we want
        // to make sure we don't take that path with a literal 0.
        return
    }
    // We want to use the asymptotically faster algorithm if we're going
    // to be using Karabatsu multiplication sometime during the result,
    // otherwise, just use exponentiation by squaring.
    val bitLength = 32 - n1.leadingZeros().toInt()
    check(bitLength != 0 && bitLength <= largePowers.len())
    if (x.len() + largePowers[bitLength - 1].len() < 2 * KARATSUBA_CUTOFF) {
        // We can use iterative small powers to make this faster for the
        // easy cases.
        // Multiply by the largest small power until n < step.
        val step = smallPowers.size - 1
        val power = smallPowers[step]
        var n2 = n1.toInt()
        while (n2 >= step) {
            imul(x, power)
            n2 -= step
        }
        // Multiply by the remainder.
        imul(x, smallPowers[n2])
    } else {
        // In theory, this code should be asymptotically a lot faster,
        // in practice, our small.imul seems to be the limiting step,
        // and large imul is slow as well.
        // Multiply by higher order powers.
        var idx: Int = 0
        var bit: Int = 1
        var n3 = n1.toInt()
        while (n3 != 0) {
            if (n3 and bit != 0) {
                check(idx < largePowers.len())
                imul(x, largePowers[idx])
                n3 = n3 xor bit
            }
            idx += 1
            bit = bit shl 1
        }
    }
}

// BIT LENGTH

/**
 * Get number of leading zero bits in the storage.
 */
public fun leadingZeros(x: List<Limb>): Int = (x.last()?.let({ x1 -> x1.leadingZeros().toInt() }) ?: 0)

/**
 * Calculate the bit-length of the big-integer.
 */
public fun bitLength(x: List<Limb>): Int {
    val bits = sizeOf<Limb>(typeLayoutT = PrimitiveLayouts.U32) * 8
    // Avoid overflowing, calculate via total number of bits
    // minus leading zero bits.
    val nlz = leadingZeros(x)
    return (bits.checkedMul(x.size)?.let({ v -> v - nlz }) ?: Int.maxValue())
}

// SHL

/**
 * Shift-left bits inside a buffer.
 *
 * Assumes `n<Limb.BITS`, IE, internally shifting bits.
 */
public fun ishlBits(x: Vec<Limb, Global>, n: Int) {
    // Need to shift by the number of `bits % Limb.Bits)`.
    val bits = sizeOf<Limb>(typeLayoutT = PrimitiveLayouts.U32) * 8
    check(n < bits)
    if (n == 0) {
        return
    }
    // Internally, for each item, we shift left by n, and add the previous
    // right shifted limb-bits.
    // For example, we transform (for u8) shifted left 2, to:
    // b10100100 b01000010
    // b10 b10010001 b00001000
    val rshift = bits - n
    val lshift = n
    var prev: Limb = 0u
    for (idx in x.indices) {
        val tmp = x[idx]
        x[idx] = x[idx] shl lshift
        x[idx] = x[idx] or (prev shr rshift)
        prev = tmp
    }
    // Always push the carry, even if it creates a non-normal result.
    val carry = prev shr rshift
    if (carry != 0u) {
        x.push(carry)
    }
}

/**
 * Shift-left `n` digits inside a buffer.
 *
 * Assumes `n` is not 0.
 */
public fun ishlLimbs(x: Vec<Limb, Global>, n: Int) {
    check(n != 0)
    if (!x.isEmpty()) {
        x.reserve(n)
        x.splice(run { val rEnd: Int = 0; object : RangeBounds<Int> { override fun startBound(): Bound<Int> = Bound.Unbounded(); override fun endBound(): Bound<Int> = Bound.Excluded(rEnd) } }, List(n) { 0 })
    }
}

/**
 * Shift-left buffer by n bits.
 */
public fun ishl(x: Vec<Limb, Global>, n: Int) {
    val bits = sizeOf<Limb>(typeLayoutT = PrimitiveLayouts.U32) * 8
    // Need to pad with zeros for the number of `bits / Limb.BITS`,
    // and shift-left with carry for `bits % Limb.BITS`.
    val rem = n % bits
    val div = n / bits
    ishlBits(x, rem)
    if (div != 0) {
        ishlLimbs(x, div)
    }
}

// NORMALIZE

/**
 * Normalize the container by popping any leading zeros.
 */
public fun normalize(x: Vec<Limb, Global>) {
    // Remove leading zero if we cause underflow. Since we're dividing
    // by a small power, we have at max 1 int removed.
    while (x.last() == 0) {
        x.pop()
    }
}
