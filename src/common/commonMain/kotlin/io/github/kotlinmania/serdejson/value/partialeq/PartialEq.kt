// port-lint: source value/partial_eq.rs
package io.github.kotlinmania.serdejson.value.partialeq

import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.serdejson.value.Value

internal fun eqI64(value: Value, other: Long): Boolean = value.asI64() == other

internal fun eqU64(value: Value, other: ULong): Boolean = value.asU64() == other

internal fun eqF32(value: Value, other: Float): Boolean =
    when (value) {
        is Value.Number -> {
            val (n) = value
            n.asF32() == other
        }
        else -> false
    }

internal fun eqF64(value: Value, other: Double): Boolean = value.asF64() == other

internal fun eqBool(value: Value, other: Boolean): Boolean = value.asBool() == other

internal fun eqStr(value: Value, other: String): Boolean = value.asStr() == other

public fun Value.eq(other: String): Boolean = eqStr(this, other.asStr())

public fun Value.eqString(other: String): Boolean = eqStr(this, other.asStr())

public fun String.eq(other: Value): Boolean = eqStr(other, this.asStr())

public fun String.eqValue(other: Value): Boolean = eqStr(other, this.asStr())

public fun Value.eq(other: RustAllocString): Boolean = eqStr(this, other.asStr().asStr())

public fun RustAllocString.eq(other: Value): Boolean = eqStr(other, this.asStr().asStr())

public fun Value.eq(other: Byte): Boolean = eqI64(this, other.toLong())

public fun Byte.eq(other: Value): Boolean = eqI64(other, this.toLong())

public fun Value.eqByte(other: Byte): Boolean = eqI64(this, other.toLong())

public fun Value.eq(other: Short): Boolean = eqI64(this, other.toLong())

public fun Short.eq(other: Value): Boolean = eqI64(other, this.toLong())

public fun Value.eqShort(other: Short): Boolean = eqI64(this, other.toLong())

public fun Value.eq(other: Int): Boolean = eqI64(this, other.toLong())

public fun Int.eq(other: Value): Boolean = eqI64(other, this.toLong())

public fun Value.eqInt(other: Int): Boolean = eqI64(this, other.toLong())

public fun Value.eq(other: Long): Boolean = eqI64(this, other)

public fun Long.eq(other: Value): Boolean = eqI64(other, this)

public fun Value.eqLong(other: Long): Boolean = eqI64(this, other)

public fun Int.eqValue(other: Value): Boolean = eqI64(other, this.toLong())

public fun Value.eq(other: UByte): Boolean = eqU64(this, other.toULong())

public fun UByte.eq(other: Value): Boolean = eqU64(other, this.toULong())

public fun Value.eqUByte(other: UByte): Boolean = eqU64(this, other.toULong())

public fun Value.eq(other: UShort): Boolean = eqU64(this, other.toULong())

public fun UShort.eq(other: Value): Boolean = eqU64(other, this.toULong())

public fun Value.eqUShort(other: UShort): Boolean = eqU64(this, other.toULong())

public fun Value.eq(other: UInt): Boolean = eqU64(this, other.toULong())

public fun UInt.eq(other: Value): Boolean = eqU64(other, this.toULong())

public fun Value.eqUInt(other: UInt): Boolean = eqU64(this, other.toULong())

public fun Value.eq(other: ULong): Boolean = eqU64(this, other)

public fun ULong.eq(other: Value): Boolean = eqU64(other, this)

public fun Value.eqULong(other: ULong): Boolean = eqU64(this, other)

public fun Value.eq(other: Float): Boolean = eqF32(this, other)

public fun Float.eq(other: Value): Boolean = eqF32(other, this)

public fun Value.eqFloat(other: Float): Boolean = eqF32(this, other)

public fun Value.eq(other: Double): Boolean = eqF64(this, other)

public fun Double.eq(other: Value): Boolean = eqF64(other, this)

public fun Value.eqDouble(other: Double): Boolean = eqF64(this, other)

public fun Value.eq(other: Boolean): Boolean = eqBool(this, ((other as Any?) as Boolean))

public fun Boolean.eq(other: Value): Boolean = eqBool(other, ((this as Any?) as Boolean))

public fun Value.eqBoolean(other: Boolean): Boolean = eqBool(this, ((other as Any?) as Boolean))
