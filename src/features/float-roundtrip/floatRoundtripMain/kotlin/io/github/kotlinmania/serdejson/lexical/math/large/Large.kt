// port-lint: source lexical/math.rs
package io.github.kotlinmania.serdejson.lexical.math.large

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.cmp.Ordering
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Equal
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Greater
import io.github.kotlinmania.rustlang.core.cmp.Ordering.Less
import io.github.kotlinmania.rustlang.core.cmp.max
import io.github.kotlinmania.rustlang.core.cmp.min
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.serdejson.lexical.math.Limb
import io.github.kotlinmania.serdejson.lexical.math.scalar.mul
import io.github.kotlinmania.serdejson.lexical.math.small.isubImpl
import io.github.kotlinmania.serdejson.lexical.math.small.normalize

// RELATIVE OPERATORS

/**
 * Compare `x` to `y`, in little-endian order.
 */
public fun compare(x: List<Limb>, y: List<Limb>): Ordering {
    return if (x.size > y.size) {
        Ordering.Greater
    } else if (x.size < y.size) {
        Ordering.Less
    } else {
        val iter = (ArrayDeque(x).asReversed().zip(ArrayDeque(y).asReversed()))
        for ((xi, yi) in iter) {
            if (xi > yi) {
                return Ordering.Greater
            } else if (xi < yi) {
                return Ordering.Less
            }
        }
        // Equal case.
        Ordering.Equal
    }
}

/**
 * Check if x is less than y.
 */
public fun less(x: List<Limb>, y: List<Limb>): Boolean = compare(x, y) == Ordering.Less

/**
 * Check if x is greater than or equal to y.
 */
public fun greaterEqual(x: List<Limb>, y: List<Limb>): Boolean = !less(x, y)

// ADDITION

/**
 * Implied AddAssign implementation for bigints.
 *
 * Allows us to choose a start-index in x to store, so we can avoid
 * padding the buffer with zeros when not needed, optimized for vectors.
 */
public fun iaddImpl(x: Vec<Limb, Global>, y: List<Limb>, xstart: Int) {
    // The effective x buffer is from `xstart .. x.len()`, so we need to treat
    // that as the current range. If the effective y buffer is longer, need
    // to resize to that, + the start index.
    if (y.size > x.len() - xstart) {
        x.resize(y.size + xstart, 0)
    }
    // Iteratively add elements from y to x.
    var carry = false
    for ((xi, yi) in (((x).asSlice().subList(xstart, (x).len())).zip(y))) {
        // Only one op of the two can overflow, since we added at max
        // Limb.maxValue() + Limb.maxValue(). Add the previous carry,
        // and store the current carry for the next.
        var tmp = iadd(xi, yi)
        if (carry) {
            tmp = tmp or iadd(xi, 1)
        }
        carry = tmp
    }
    // Overflow from the previous bit.
    if (carry) {
        iaddImpl(x, 1, y.size + xstart)
    }
}

/**
 * AddAssign bigint to bigint.
 */
public fun iadd(x: Vec<Limb, Global>, y: List<Limb>) {
    iaddImpl(x, y, 0)
}

/**
 * Add bigint to bigint.
 */
public fun add(x: List<Limb>, y: List<Limb>): Vec<Limb, Global> {
    val z: Vec<Limb, Global> = Vec.default()
    z.extendFromSlice(x)
    iadd(z, y)
    return z
}

// SUBTRACTION

/**
 * SubAssign bigint to bigint.
 */
public fun isub(x: Vec<Limb, Global>, y: List<Limb>) {
    // Basic underflow checks.
    check(greaterEqual(x, y))
    // Iteratively add elements from y to x.
    var carry = false
    for ((xi, yi) in (x.zip(y))) {
        // Only one op of the two can overflow, since we added at max
        // Limb.maxValue() + Limb.maxValue(). Add the previous carry,
        // and store the current carry for the next.
        var tmp = isub(xi, yi)
        if (carry) {
            tmp = tmp or isub(xi, 1)
        }
        carry = tmp
    }
    if (carry) {
        isubImpl(x, 1u, y.size)
    } else {
        normalize(x)
    }
}

// MULTIPLICATION

/**
 * Number of digits to bottom-out to asymptotically slow algorithms.
 *
 * Karatsuba tends to out-perform long-multiplication at ~320-640 bits,
 * so we go halfway, while Newton division tends to out-perform
 * Algorithm D at ~1024 bits. We can toggle this for optimal performance.
 */
public val KARATSUBA_CUTOFF: Int = 32

/**
 * Grade-school multiplication algorithm.
 *
 * Slow, naive algorithm, using limb-bit bases and just shifting left for
 * each iteration. This could be optimized with numerous other algorithms,
 * but it's extremely simple, and works in O(n*m) time, which is fine
 * by me. Each iteration, of which there are `m` iterations, requires
 * `n` multiplications, and `n` additions, or grade-school multiplication.
 */
internal fun longMul(x: List<Limb>, y: List<Limb>): Vec<Limb, Global> {
    // Using the immutable value, multiply by all the scalars in y, using
    // the algorithm defined above. Use a single buffer to avoid
    // frequent reallocations. Handle the first case to avoid a redundant
    // addition, since we know y.len() >= 1.
    val z: Vec<Limb, Global> = mul(x, y[0])
    z.resize(x.size + y.size, 0)
    // Handle the iterative cases.
    for ((i, yi) in ((y).subList(1, (y).size)).mapIndexed { index, item -> Pair(index, item) }) {
        val zi: Vec<Limb, Global> = mul(x, yi)
        iaddImpl(z, zi, i + 1)
    }
    normalize(z)
    return z
}

/**
 * Split two buffers into halfway, into (lo, hi).
 */
public fun karatsubaSplit(z: List<Limb>, m: Int): Pair<List<Limb>, List<Limb>> = Pair(((z).subList(0, m)), ((z).subList(m, (z).size)))

/**
 * Karatsuba multiplication algorithm with roughly equal input sizes.
 *
 * Assumes `y.len() >= x.len()`.
 */
internal fun karatsubaMul(x: List<Limb>, y: List<Limb>): Vec<Limb, Global> =
    if (y.size <= KARATSUBA_CUTOFF) {
        // Bottom-out to long division for small cases.
        longMul(x, y)
    } else if (x.size < y.size / 2) {
        karatsubaUnevenMul(x, y)
    } else {
        // Do our 3 multiplications.
        val m = y.size / 2
        val (xl, xh) = karatsubaSplit(x, m)
        val (yl, yh) = karatsubaSplit(y, m)
        val sumx = add(xl, xh)
        val sumy = add(yl, yh)
        val z0 = karatsubaMul(xl, yl)
        val z1 = karatsubaMul(sumx, sumy)
        val z2 = karatsubaMul(xh, yh)
        // Properly scale z1, which is `z1 - z2 - zo`.
        isub(z1, z2)
        isub(z1, z0)
        // Create our result, which is equal to, in little-endian order:
        // [z0, z1 - z2 - z0, z2]
        // z1 must be shifted m digits (2^(32m)) over.
        // z2 must be shifted 2*m digits (2^(64m)) over.
        val len = z0.len().max(m + z1.len()).max(2 * m + z2.len())
        val result = z0
        result.reserveExact(len - result.len())
        iaddImpl(result, z1, m)
        iaddImpl(result, z2, 2 * m)
        result
    }

/**
 * Karatsuba multiplication algorithm where y is substantially larger than x.
 *
 * Assumes `y.len() >= x.len()`.
 */
internal fun karatsubaUnevenMul(x: List<Limb>, y: List<Limb>): Vec<Limb, Global> {
    var y1 = y
    val result: Vec<Limb, Global> = Vec.default()
    result.resize(x.size + y1.size, 0)
    // This effectively is like grade-school multiplication between
    // two numbers, except we're using splits on `y`, and the intermediate
    // step is a Karatsuba multiplication.
    var start = 0
    while (!y1.isEmpty()) {
        val m = x.size.min(y1.size)
        val (yl, yh) = karatsubaSplit(y1, m)
        val prod = karatsubaMul(x, yl)
        iaddImpl(result, prod, start)
        y1 = yh
        start += m
    }
    normalize(result)
    return result
}

/**
 * Forwarder to the proper Karatsuba algorithm.
 */
internal fun karatsubaMulFwd(x: List<Limb>, y: List<Limb>): Vec<Limb, Global> =
    if (x.size < y.size) {
        karatsubaMul(x, y)
    } else {
        karatsubaMul(y, x)
    }

/**
 * MulAssign bigint to bigint.
 */
public fun imul(x: Vec<Limb, Global>, y: List<Limb>) {
    var x1 = x
    if (y.size == 1) {
        imul(x1, y[0])
    } else {
        // We're not really in a condition where using Karatsuba
        // multiplication makes sense, so we're just going to use long
        // division. ~20% speedup compared to:
        // *x = karatsubaMulFwd(x, y);
        x1 = karatsubaMulFwd(x1, y)
    }
}
