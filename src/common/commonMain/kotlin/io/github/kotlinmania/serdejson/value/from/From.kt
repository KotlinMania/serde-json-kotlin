// port-lint: source value/from.rs
package io.github.kotlinmania.serdejson.value.from

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.I128
import io.github.kotlinmania.rustlang.core.U128
import io.github.kotlinmania.serdejson.map.Map
import io.github.kotlinmania.serdejson.number.Number
import io.github.kotlinmania.serdejson.value.Value

public fun fromValue(n: Byte): Value = Value.Number(Number.from(n))

public fun fromValue(n: Short): Value = Value.Number(Number.from(n))

public fun fromValue(n: Int): Value = Value.Number(Number.from(n))

public fun fromValue(n: Long): Value = Value.Number(Number.from(n))

public fun fromValueInt(n: Int): Value = Value.Number(Number.from(n))

public fun fromValue(n: UByte): Value = Value.Number(Number.from(n))

public fun fromValue(n: UShort): Value = Value.Number(Number.from(n))

public fun fromValue(n: UInt): Value = Value.Number(Number.from(n))

public fun fromValue(n: ULong): Value = Value.Number(Number.from(n))

public fun fromValue(n: I128): Value = Value.Number(Number.from(n))

public fun fromValue(n: U128): Value = Value.Number(Number.from(n))

/**
 * Convert 32-bit floating point number to `Value.Number`, or
 * `Value.Null` if infinite or NaN.
 *
 * # Examples
 *
 * ```kotlin
 * import serdejson.Value
 *
 * val f: Float = 13.37f
 * val x: Value = f.into()
 * ```
 */
public fun fromValue(f: Float): Value = (Number.fromF32(f)?.let({ Value.Number(it) }) ?: Value.Null)

/**
 * Convert 64-bit floating point number to `Value.Number`, or
 * `Value.Null` if infinite or NaN.
 *
 * # Examples
 *
 * ```kotlin
 * import serdejson.Value
 *
 * val f: Double = 13.37
 * val x: Value = f.into()
 * ```
 */
public fun fromValue(f: Double): Value = (Number.fromF64(f)?.let({ Value.Number(it) }) ?: Value.Null)

/**
 * Convert boolean to `Value.Bool`.
 *
 * # Examples
 *
 * ```kotlin
 * import serdejson.Value
 *
 * val b = false
 * val x: Value = b.into()
 * ```
 */
public fun fromValue(f: Boolean): Value = Value.Bool(f)

/**
 * Convert `String` to `Value.String`.
 *
 * # Examples
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
 * import serdejson.Value
 *
 * val s: RustAllocString = RustAllocString.from("lorem")
 * val x: Value = s.into()
 * ```
 */
public fun fromValue(f: RustAllocString): Value = Value.String(f)

/**
 * Convert string slice to `Value.String`.
 *
 * # Examples
 *
 * ```kotlin
 * import serdejson.Value
 *
 * val s: String = "lorem"
 * val x: Value = s
 * ```
 */
public fun fromValue(f: String): Value = Value.String(RustAllocString.from(f))

/**
 * Convert copy-on-write string to `Value.String`.
 *
 * # Examples
 *
 * ```kotlin
 * import serdejson.Value
 *
 * val s: String = "lorem"
 * val x: Value = s
 * ```
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
 * import serdejson.Value
 *
 * val s: String = RustAllocString.from("lorem")
 * val x: Value = s
 * ```
 */
public fun fromValueCowString(f: String): Value = Value.String(f.intoOwned())

/**
 * Convert `Number` to `Value.Number`.
 *
 * # Examples
 *
 * ```kotlin
 * import serdejson.Number
 * import serdejson.Value
 *
 * val n = Number.from(7)
 * val x: Value = n.into()
 * ```
 */
public fun fromValue(f: Number): Value = Value.Number(f)

/**
 * Convert map (with string keys) to `Value.Object`.
 *
 * # Examples
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
 * import serdejson.Map
 * import serdejson.Value
 *
 * var m = Map.new()
 * m.insert(RustAllocString.from("Lorem"), "ipsum")
 * val x: Value = m.into()
 * ```
 */
public fun fromValue(f: Map<RustAllocString, Value>): Value = Value.Object(f)

/**
 * Convert a `Vec` to `Value.Array`.
 *
 * # Examples
 *
 * ```kotlin
 * import serdejson.Value
 *
 * val v = Vec.from(listOf("lorem", "ipsum", "dolor"))
 * val x: Value = v.into()
 * ```
 */
public fun fromValue(f: Vec<Value, Global>): Value = Value.Array(Vec.from(f.map(Into::into).toList()))

public fun fromValue(array: List<Value>, n: Int = array.size): Value = Value.Array(Vec.from(array.map(Into::into).toList()))

/**
 * Convert a slice to `Value.Array`.
 *
 * # Examples
 *
 * ```kotlin
 * import serdejson.Value
 *
 * val v: List<String> = listOf("lorem", "ipsum", "dolor")
 * val x: Value = v.into()
 * ```
 */
public fun <T> fromValue(f: List<T>): Value = Value.Array(Vec.from(ArrayDeque((ArrayDeque(f)).map(Into::into)).toList()))

/**
 * Create a `Value.Array` by collecting an iterator of array elements.
 *
 * # Examples
 *
 * ```kotlin
 * import serdejson.Value
 *
 * val v = List(5) { 42 }
 * val x: Value = v.collect()
 * ```
 *
 * ```kotlin
 * import serdejson.Value
 *
 * val v = Vec.from(listOf("lorem", "ipsum", "dolor"))
 * val x: Value = ArrayDeque(v.asSlice()).collect()
 * ```
 *
 * ```kotlin
 * import serdejson.Value
 *
 * val x: Value = Value.fromIter(Vec.from(listOf("lorem", "ipsum", "dolor")))
 * ```
 */
public fun <I : Iterable<Value>> fromIteratorFromIterValue(iter: I): Value = Value.Array(Vec.from(iter.map(Into::into).toList()))

/**
 * Create a `Value.Object` by collecting an iterator of key-value pairs.
 *
 * # Examples
 *
 * ```kotlin
 * import serdejson.Value
 *
 * val v = Vec.from(listOf(Pair("lorem", 40), Pair("ipsum", 2)))
 * val x: Value = ArrayDeque(v.asSlice()).collect()
 * ```
 */
public fun <I : Iterable<Pair<RustAllocString, Value>>> fromIteratorFromIterValueKV(iter: I): Value = Value.Object(iter.map({ (k, v) -> Pair(k.into(), v.into()) }).toMap(LinkedHashMap()))

/**
 * Convert `()` to `Value.Null`.
 *
 * # Examples
 *
 * ```kotlin
 * import serdejson.Value
 *
 * val u = Unit
 * val x: Value = u.into()
 * ```
 */
public fun fromValue(tupleArg0: Unit): Value = Value.Null

public fun fromValue(opt: Value?): Value =
    when (opt) {
        null -> Value.Null
        else -> {
            val value = opt
            value
        }
    }
