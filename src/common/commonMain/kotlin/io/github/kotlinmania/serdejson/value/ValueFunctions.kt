package io.github.kotlinmania.serdejson.value

import io.github.kotlinmania.rustlang.core.num.rustFromStrRadixInt
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.serdecore.de.DeserializeOwned
import io.github.kotlinmania.serdecore.ser.Serialize
import io.github.kotlinmania.serdejson.error.Error
import io.github.kotlinmania.serdejson.value.ser.Serializer

internal fun parseIndex(s: String): Int? {
    if (s.asStr().startsWith('+') || (s.asStr().startsWith('0') && s.length != 1)) {
        return null
    }
    return rustFromStrRadixInt(s.asStr(), 10u).ok()
}

// Taking by value is more friendly to iterator adapters, option and result
// consumers, etc. See https://github.com/serde-rs/json/pull/149.

/**
 * Convert a `T` into `serdeJson.Value` which is an enum that can represent
 * any valid JSON data.
 *
 * # Example
 *
 * ```kotlin
 * import error.Error
 * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
 * import io.github.kotlinmania.rustlang.core.result.Result
 * import serdejson.json
 *
 * open class User(public var fingerprint: RustAllocString, public var location: RustAllocString)
 * fun compareJsonValues(): Result<Unit, Error> {
 *     val u = User(fingerprint = RustAllocString.from("0xF9BA143B95FF6D82"), location = RustAllocString.from("Menlo Park, CA"))
 *     // The type of `expected` is `serdeJson.Value`
 *     val expected = json("fingerprint", "0xF9BA143B95FF6D82", "location", "Menlo Park, CA")
 *     val v = serdejson.toValue(u).unwrap()
 *     check(v == expected)
 *     return Result.Ok<Unit, Error>(Unit)
 * }
 * ```
 *
 * # Errors
 *
 * This conversion can fail if `T`s implementation of `Serialize` decides to
 * fail, or if `T` contains a map with non-string keys.
 *
 * ```kotlin
 * import io.github.kotlinmania.btree.BTreeMap
 * import io.github.kotlinmania.rustlang.alloc.vec.Vec
 *
 * fun main() {
 *     // The keys in this map are vectors, not strings.
 *     var map = BTreeMap.new()
 *     map.insert(Vec.from(listOf(32, 64)), "x86")
 *     println("${serdejson.toValue(map).unwrapErr()}")
 * }
 * ```
 */
public fun <T> toValue(value: T): Result<Value, Error> where T : Serialize = value.serialize(Serializer())

/**
 * Interpret a `serdeJson.Value` as an instance of type `T`.
 *
 * # Example
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
 * import serdejson.json
 *
 * open class User(public var fingerprint: RustAllocString, public var location: RustAllocString)
 * fun main() {
 *     // The type of `j` is `serdeJson.Value`
 *     val j = json("fingerprint", "0xF9BA143B95FF6D82", "location", "Menlo Park, CA")
 *     val u: User = serdejson.fromValue(j).unwrap()
 *     println("$u")
 * }
 * ```
 *
 * # Errors
 *
 * This conversion can fail if the structure of the Value does not match the
 * structure expected by `T`, for example if `T` is a struct type but the Value
 * contains something other than a JSON map. It can also fail if the structure
 * is correct but `T`s implementation of `Deserialize` decides that something
 * is wrong with the data, for example required struct fields are missing from
 * the JSON map or some number is too big to fit in the expected primitive
 * type.
 */
public fun <T> fromValue(value: Value, deserializeTFn: (Value) -> Result<T, Error>): Result<T, Error> where T : DeserializeOwned = deserializeTFn(value)
