// port-lint: source lexical/bignum.rs
package io.github.kotlinmania.serdejson.lexical.bignum

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.withCapacity
import io.github.kotlinmania.serdejson.lexical.math.Limb
import io.github.kotlinmania.serdejson.lexical.math.Math

// Big integer type definition.

/**
 * Storage for a big integer type.
 */
public open class Bigint(
    /**
     * Internal storage for the Bigint, in little-endian order.
     */
    internal var data: Vec<Limb, Global>,
) : Math<Bigint> {
    public open fun clone(): Bigint = Bigint(data)

    public override fun data(): Vec<Limb, Global> = this.data

    public override fun dataMut(): Vec<Limb, Global> = this.data

    public companion object {
        public fun default(): Bigint = Bigint(data = Vec.withCapacity(20))
    }
}
