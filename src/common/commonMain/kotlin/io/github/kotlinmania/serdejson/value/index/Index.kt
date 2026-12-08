// port-lint: source value/index.rs
package io.github.kotlinmania.serdejson.value.index

import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.core.fmt.Error
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.serdejson.map.Map
import io.github.kotlinmania.serdejson.map.entry
import io.github.kotlinmania.serdejson.map.get
import io.github.kotlinmania.serdejson.map.new
import io.github.kotlinmania.serdejson.value.Value

/**
 * A type that can be used to index into a `serdeJson.Value`.
 *
 * The [get] and [getMut] methods of `Value` accept any type that
 * implements `Index`, as does the [square-bracket indexing operator]. This
 * trait is implemented for strings which are used as the index into a JSON
 * map, and for `Int` which is used as the index into a JSON array.
 *
 * [get]: Value.get
 * [getMut]: Value.getMut
 * [square-bracket indexing operator]: Value#impl-Index%3CI%3E-for-Value
 *
 * This trait is sealed and cannot be implemented for types outside of
 * `serdeJson`.
 *
 * # Examples
 *
 * ```kotlin
 * val data = json("inner", 1, 2, 3)
 * // Data is a JSON map so it can be indexed with a string.
 * val inner = data["inner"]
 * // Inner is a JSON array so it can be indexed with an integer.
 * val first = inner[0]
 * check(first == 1)
 * ```
 */
public interface Index {
    /**
     * Return None if the key is not already in the array or object.
     */
    public fun indexInto(v: Value): Value?

    /**
     * Return None if the key is not already in the array or object.
     */
    public fun indexIntoMut(v: Value): Value?

    /**
     * Panic if array index out of bounds. If key is not already in the object,
     * insert it with a value of null. Panic if Value is a type that cannot be
     * indexed into, except if Value is null then it can be treated as an empty
     * object.
     */
    public fun indexOrInsert(v: Value): Value
}

public fun Int.indexInto(v: Value): Value? =
    when (v) {
        is Value.Array -> {
            val (vec) = v
            vec.getChecked(this)
        }
        else -> null
    }

public fun Int.indexIntoMut(v: Value): Value? =
    when (v) {
        is Value.Array -> {
            val (vec) = v
            vec.getChecked(this)
        }
        else -> null
    }

public fun Int.indexOrInsert(v: Value): Value =
    when (v) {
        is Value.Array -> {
            val (vec) = v
            val len = vec.len()
            (vec.getChecked(this) ?: kotlin.error("cannot access index ${this} of JSON array of length $len"))
        }
        else -> kotlin.error("cannot access index ${this} of JSON ${Type(v)}")
    }

public fun String.indexInto(v: Value): Value? =
    when (v) {
        is Value.Object -> {
            val (map) = v
            map.get(this)
        }
        else -> null
    }

public fun String.indexIntoMut(v: Value): Value? =
    when (v) {
        is Value.Object -> {
            val (map) = v
            map.get(this)
        }
        else -> null
    }

public fun String.indexOrInsert(v: Value): Value {
    var v1 = v
    if (v1 == Value.Null) {
        v1 = Value.Object(Map.new())
    }
    return when (v1) {
        is Value.Object -> {
            val (map) = v1
            map.entry(RustAllocString.from(this)).orInsert(Value.Null)
        }
        else -> kotlin.error("cannot access key ${this} in JSON ${Type(v1)}")
    }
}

public fun RustAllocString.indexInto(v: Value): Value? = this.indexInto(v)

public fun RustAllocString.indexIntoMut(v: Value): Value? = this.indexIntoMut(v)

public fun RustAllocString.indexOrInsert(v: Value): Value = this.indexOrInsert(v)

/**
 * Used in panic messages.
 */
public open class Type(
    public var value: Value,
) {
    public var field0: Value
        get() = value
        set(v) {
            value = v
        }

    public open fun fmt(formatter: StringBuilder): Result<Unit, Error> =
        when (this.value) {
            Value.Null -> run { formatter.append("null"); Result.Ok<Unit, Error>(Unit) }
            is Value.Bool -> run { formatter.append("boolean"); Result.Ok<Unit, Error>(Unit) }
            is Value.Number -> run { formatter.append("number"); Result.Ok<Unit, Error>(Unit) }
            is Value.String -> run { formatter.append("string"); Result.Ok<Unit, Error>(Unit) }
            is Value.Array -> run { formatter.append("array"); Result.Ok<Unit, Error>(Unit) }
            is Value.Object -> run { formatter.append("object"); Result.Ok<Unit, Error>(Unit) }
        }

    public companion object
}

// The usual semantics of Index is to panic on invalid indexing.
//
// That said, the usual semantics are for things like Vec and BTreeMap which
// have different use cases than Value. If you are working with a Vec, you know
// that you are working with a Vec and you can get the len of the Vec and make
// sure your indices are within bounds. The Value use cases are more
// loosey-goosey. You got some JSON from an endpoint and you want to pull values
// out of it. Outside of this Index impl, you already have the option of using
// value.asArray() and working with the Vec directly, or matching on
// Value.Array and getting the Vec directly. The Index impl means you can skip
// that and index directly into the thing using a concise syntax. You don't have
// to check the type, you don't have to check the len, it is all about what you
// expect the Value to look like.
//
// Basically the use cases that would be well served by panicking here are
// better served by using one of the other approaches: get and getMut,
// asArray, or match. The value of this impl is that it adds a way of working
// with Value that is not well served by the existing approaches: concise and
// careless and sometimes that is exactly what you want.

/**
 * Index into a `serdeJson.Value` using the syntax `value[0]` or
 * `value["k"]`.
 *
 * Returns `Value.Null` if the type of `self` does not match the type of
 * the index, for example if the index is a string and `self` is an array
 * or a number. Also returns `Value.Null` if the given key does not exist
 * in the map or the given index is not within the bounds of the array.
 *
 * For retrieving deeply nested values, you should have a look at the
 * `Value.pointer` method.
 *
 * # Examples
 *
 * ```kotlin
 * val data = json("x", "y", "z", "zz")
 * check(data["x"]["y"] == json(listOf("z", "zz")))
 * check(data["x"]["y"][0] == json("z"))
 * check(data["a"] == json(nullVal))
 * // returns null for undefined values
 * check(data["a"]["b"] == json(nullVal))
 * // does not panic
 * ```
 */
public fun <I> Value.index(index: I): Value where I : Index {
    val NULL: Value = Value.Null
    return (index.indexInto(this) ?: NULL)
}

/**
 * Write into a `serdeJson.Value` using the syntax `value[0] = ...` or
 * `value["k"] = ...`.
 *
 * If the index is a number, the value must be an array of length bigger
 * than the index. Indexing into a value that is not an array or an array
 * that is too small will panic.
 *
 * If the index is a string, the value must be an object or null which is
 * treated like an empty object. If the key is not already present in the
 * object, it will be inserted with a value of null. Indexing into a value
 * that is neither an object nor null will panic.
 *
 * # Examples
 *
 * ```kotlin
 * var data = json("x", 0)
 * // replace an existing key
 * data["x"] = json(1)
 * // insert a new key
 * data["y"] = json(booleanArrayOf(false, false, false))
 * // replace an array value
 * data["y"][0] = json(true)
 * // inserted a deeply nested key
 * data["a"]["b"]["c"]["d"] = json(true)
 * println("$data")
 * ```
 */
public fun <I> Value.indexMut(index: I): Value where I : Index = index.indexOrInsert(this)
