// port-lint: source lexical/math.rs
package io.github.kotlinmania.serdejson.lexical.math.scalar

import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.sizeOf
import io.github.kotlinmania.rustlang.core.num.overflowingAdd
import io.github.kotlinmania.rustlang.core.num.overflowingSub
import io.github.kotlinmania.serdejson.lexical.math.Limb
import io.github.kotlinmania.serdejson.lexical.math.Wide
import io.github.kotlinmania.serdejson.lexical.math.asLimb
import io.github.kotlinmania.serdejson.lexical.math.asWide

// ADDITION

/**
 * Add two small integers and return the resulting value and if overflow happens.
 */
public fun add(x: Limb, y: Limb): Pair<Limb, Boolean> = x.overflowingAdd(y)

/**
 * AddAssign two small integers and return if overflow happens.
 */
public fun iadd(x: Limb, y: Limb): Boolean {
    var x1 = x
    val t = add(x1, y)
    x1 = t.first
    return t.second
}

// SUBTRACTION

/**
 * Subtract two small integers and return the resulting value and if overflow happens.
 */
public fun sub(x: Limb, y: Limb): Pair<Limb, Boolean> = x.overflowingSub(y)

/**
 * SubAssign two small integers and return if overflow happens.
 */
public fun isub(x: Limb, y: Limb): Boolean {
    var x1 = x
    val t = sub(x1, y)
    x1 = t.first
    return t.second
}

// MULTIPLICATION

/**
 * Multiply two small integers (with carry) (and return the overflow contribution).
 *
 * Returns the (low, high) components.
 */
public fun mul(x: Limb, y: Limb, carry: Limb): Pair<Limb, Limb> {
    // Cannot overflow, as long as wide is 2x as wide. This is because
    // the following is always true:
    // `Wide.maxValue() - (Narrow.maxValue() * Narrow.maxValue()) >= Narrow.maxValue()`
    val z: Wide = asWide(x) * asWide(y) + asWide(carry)
    val bits = sizeOf<Limb>(typeLayoutT = PrimitiveLayouts.U32) * 8
    return Pair(asLimb(z), asLimb(z shr bits))
}

/**
 * Multiply two small integers (with carry) (and return if overflow happens).
 */
public fun imul(x: Limb, y: Limb, carry: Limb): Limb {
    var x1 = x
    val t = mul(x1, y, carry)
    x1 = t.first
    return t.second
}
