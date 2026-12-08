package io.github.kotlinmania.serdejson.value

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.io.error.new
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.mem.replace
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.asArray
import io.github.kotlinmania.rustlang.core.str.fromUtf8Unchecked
import io.github.kotlinmania.serdejson.error.Error
import io.github.kotlinmania.serdejson.io.core.ErrorKind
import io.github.kotlinmania.serdejson.io.core.Write
import io.github.kotlinmania.serdejson.map.Map
import io.github.kotlinmania.serdejson.map.get
import io.github.kotlinmania.serdejson.map.getMut
import io.github.kotlinmania.serdejson.map.sortKeys
import io.github.kotlinmania.serdejson.map.valuesMut
import io.github.kotlinmania.serdejson.number.Number
import io.github.kotlinmania.serdejson.ser.toWriter
import io.github.kotlinmania.serdejson.ser.toWriterPretty
import io.github.kotlinmania.serdejson.value.index.Index

/**
 * Represents any valid JSON value.
 *
 * See the [`serdeJson.value` module documentation](self) for usage examples.
 */
public sealed class Value {
    /**
     * Represents a JSON null value.
     *
     * ```kotlin
     * val v = json(nullVal)
     * ```
     */
    public data object Null : Value()
    /**
     * Represents a JSON boolean.
     *
     * ```kotlin
     * val v = json(true)
     * ```
     */
    public data class Bool(public var value: Boolean) : Value()
    /**
     * Represents a JSON number, whether integer or floating point.
     *
     * ```kotlin
     * val v = json(12.5)
     * ```
     */
    public data class Number(public var value: io.github.kotlinmania.serdejson.number.Number) : Value()
    /**
     * Represents a JSON string.
     *
     * ```kotlin
     * val v = json("a string")
     * ```
     */
    public data class String(public var value: RustAllocString) : Value()
    /**
     * Represents a JSON array.
     *
     * ```kotlin
     * val v = json(listOf("an", "array"))
     * ```
     */
    public class Array internal constructor(valueCtorArg: Vec<Value, Global>) : Value() {
        public var value: Vec<Value, Global> = valueCtorArg
            internal set

        public operator fun component1(): Vec<Value, Global> = this.value

        public fun copy(value: Vec<Value, Global> = this.value): Array = Array(valueCtorArg = value)

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Array) return false
            if (this.value != other.value) return false
            return true
        }

        override fun hashCode(): Int = this.value.hashCode()

        public companion object {
            public operator fun invoke(
                value: Vec<Value, Global>,
            ): Array = Array(
                valueCtorArg = value,
            )
        }
    }
    /**
     * Represents a JSON object.
     *
     * By default the map is backed by a BTreeMap. Enable the `preserveOrder`
     * feature of serdeJson to use IndexMap instead, which preserves
     * entries in the order they are inserted into the map. In particular, this
     * allows JSON data to be deserialized into a Value and serialized to a
     * string while retaining the order of map keys in the input.
     *
     * ```kotlin
     * val v = json("an", "object")
     * ```
     */
    public data class Object(public var value: Map<RustAllocString, Value>) : Value()

    public fun rustEquals(other: Value): Boolean = this == other

    public open fun fmt(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> {
        return when (this) {
            Value.Null -> run { formatter.append("Null"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            is Value.Bool -> {
                val (boolean) = this
                run { formatter.append("Bool($boolean)"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            is Value.Number -> {
                val (number) = this
                run { formatter.append((number).toString()); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            is Value.String -> {
                val (string) = this
                run { formatter.append("String($string)"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            is Value.Array -> {
                val (vec) = this
                run {
                    val matchVal = formatter.append("Array ")
                    when (matchVal) { is Result.Ok -> {
                        val value = matchVal.okValue()
                        value
                    }; is Result.Err -> {
                        val err = matchVal.errValue()
                        return Result.Result.Err(err)
                    } }
                }
                run { formatter.append((vec).toString()); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            is Value.Object -> {
                val (map) = this
                run {
                    val matchVal1 = formatter.append("Object ")
                    when (matchVal1) { is Result.Ok -> {
                        val value1 = matchVal1.okValue()
                        value1
                    }; is Result.Err -> {
                        val err1 = matchVal1.errValue()
                        return Result.Result.Err(err1)
                    } }
                }
                run { formatter.append((map).toString()); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
        }
    }

    /**
     * Display a JSON value as a string.
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
     *
     * val json = json("city", "London", "street", "10 Downing Street")
     * // Compact format:
     * //
     * // ("city":"London","street":"10 Downing Street")
     * val compact = RustAllocString.from("$json")
     * check(compact == "{\"city\":\"London\",\"street\":\"10 Downing Street\"}")
     * // Pretty format:
     * //
     * // (
     * // "city": "London",
     * // "street": "10 Downing Street"
     * // )
     * val pretty = RustAllocString.from("$json")
     * check(pretty == "{\n  \"city\": \"London\",\n  \"street\": \"10 Downing Street\"\n}")
     * ```
     */
    public open fun fmtDisplay(f: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> {
        fun ioError(arg0: io.github.kotlinmania.rustlang.core.fmt.Error): Error {
            // Error value does not matter because Display impl just maps it
            // back to fmt.Error.
            return Error.new(ErrorKind.Other, "fmt error")
        }
        open class WriterFormatter(
            public var inner: StringBuilder,
        ) : Write<WriterFormatter> {
            public override fun write(buf: List<UByte>): io.github.kotlinmania.serdejson.error.Result<Int> {
                // Safety: the serializer below only emits valid utf8 when using
                // the default formatter.
                val s = fromUtf8Unchecked(buf)
                run {
                    val matchVal = this.inner.append(s).mapErr(::ioError)
                    when (matchVal) { is Result.Ok -> {
                        val value = matchVal.okValue()
                        value
                    }; is Result.Err -> {
                        val err = matchVal.errValue()
                        return Result.Result.Err(err)
                    } }
                }
                return Result.Ok<Int, Error>(buf.size)
            }

            public override fun flush(): io.github.kotlinmania.serdejson.error.Result<Unit> = Result.Ok<Unit, Error>(Unit)
        }
        val alternate = f.alternate()
        val wr = WriterFormatter(inner = f)
        return if (alternate) {
            // (:#)
            toWriterPretty(wr, this).mapErr({ io.github.kotlinmania.rustlang.core.fmt.Error() })
        } else {
            // ()
            toWriter(wr, this).mapErr({ io.github.kotlinmania.rustlang.core.fmt.Error() })
        }
    }

    /**
     * Index into a JSON array or map. A string index can be used to access a
     * value in a map, and a Int index can be used to access an element of an
     * array.
     *
     * Returns `None` if the type of `self` does not match the type of the
     * index, for example if the index is a string and `self` is an array or a
     * number. Also returns `None` if the given key does not exist in the map
     * or the given index is not within the bounds of the array.
     *
     * ```kotlin
     * val obj = json("A", 65, "B", 66, "C", 67)
     * check(obj.get("A")!! == json(65))
     * val array = json(listOf("A", "B", "C"))
     * check(array.get(2)!! == json("C"))
     * check(array.get("A") == null)
     * ```
     *
     * Square brackets can also be used to index into a value in a more concise
     * way. This returns `Value.Null` in cases where `get` would have returned
     * `None`.
     *
     * ```kotlin
     * val obj = json("A", "a", "á", "à", "B", "b", "b́", "C", "c", "ć", "ć̣", "ḉ")
     * check(obj["B"][0] == json("b"))
     * check(obj["D"] == json(nullVal))
     * check(obj[0]["x"]["y"]["z"] == json(nullVal))
     * ```
     */
    public open fun <I : Index> get(index: I): Value? = index.indexInto(this)

    /**
     * Mutably index into a JSON array or map. A string index can be used to
     * access a value in a map, and a Int index can be used to access an
     * element of an array.
     *
     * Returns `None` if the type of `self` does not match the type of the
     * index, for example if the index is a string and `self` is an array or a
     * number. Also returns `None` if the given key does not exist in the map
     * or the given index is not within the bounds of the array.
     *
     * ```kotlin
     * var obj = json("A", 65, "B", 66, "C", 67)
     * obj.getMut("A")!! = json(69)
     * var array = json(listOf("A", "B", "C"))
     * array.getMut(2)!! = json("D")
     * ```
     */
    public open fun <I : Index> getMut(index: I): Value? = index.indexIntoMut(this)

    /**
     * Returns true if the `Value` is an Object. Returns false otherwise.
     *
     * For any Value on which `isObject` returns true, `asObject` and
     * `asObjectMut` are guaranteed to return the map representation of the
     * object.
     *
     * ```kotlin
     * val obj = json("a", "nested", true, "b", "an", "array")
     * check(obj.isObject())
     * check(obj["a"].isObject())
     * // array, not an object
     * check(!obj["b"].isObject())
     * ```
     */
    public open fun isObject(): Boolean = this.asObject() != null

    /**
     * If the `Value` is an Object, returns the associated Map. Returns None
     * otherwise.
     *
     * ```kotlin
     * val v = json("a", "nested", true, "b", "an", "array")
     * // The length of `( "nested": true )` is 1 entry.
     * check(v["a"].asObject().unwrap().len() == 1)
     * // The array `["an", "array"]` is not an object.
     * check(v["b"].asObject() == null)
     * ```
     */
    public open fun asObject(): Map<RustAllocString, Value>? =
        when (this) {
            is Value.Object -> {
                val (map) = this
                map
            }
            else -> null
        }

    /**
     * If the `Value` is an Object, returns the associated mutable Map.
     * Returns None otherwise.
     *
     * ```kotlin
     * var v = json("a", "nested", true)
     * v["a"].asObjectMut().unwrap().clear()
     * check(v == json("a"))
     * ```
     */
    public open fun asObjectMut(): Map<RustAllocString, Value>? =
        when (this) {
            is Value.Object -> {
                val (map) = this
                map
            }
            else -> null
        }

    /**
     * Returns true if the `Value` is an Array. Returns false otherwise.
     *
     * For any Value on which `isArray` returns true, `asArray` and
     * `asArrayMut` are guaranteed to return the vector representing the
     * array.
     *
     * ```kotlin
     * val obj = json("a", "an", "array", "b", "an", "object")
     * check(obj["a"].isArray())
     * // an object, not an array
     * check(!obj["b"].isArray())
     * ```
     */
    public open fun isArray(): Boolean = this.asArray() != null

    /**
     * If the `Value` is an Array, returns the associated vector. Returns None
     * otherwise.
     *
     * ```kotlin
     * val v = json("a", "an", "array", "b", "an", "object")
     * // The length of `["an", "array"]` is 2 elements.
     * check(v["a"].asArray()!!.len() == 2)
     * // The object `( "an": "object" )` is not an array.
     * check(v["b"].asArray() == null)
     * ```
     */
    public open fun asArray(): Vec<Value, Global>? =
        when (this) {
            is Value.Array -> {
                val (array) = this
                array
            }
            else -> null
        }

    /**
     * If the `Value` is an Array, returns the associated mutable vector.
     * Returns None otherwise.
     *
     * ```kotlin
     * var v = json("a", "an", "array")
     * v["a"].asArrayMut().unwrap().clear()
     * check(v == json("a"))
     * ```
     */
    public open fun asArrayMut(): Vec<Value, Global>? =
        when (this) {
            is Value.Array -> {
                val (list) = this
                list
            }
            else -> null
        }

    /**
     * Returns true if the `Value` is a String. Returns false otherwise.
     *
     * For any Value on which `isString` returns true, `asStr` is guaranteed
     * to return the string slice.
     *
     * ```kotlin
     * val v = json("a", "some string", "b", false)
     * check(v["a"].isString())
     * // The boolean `false` is not a string.
     * check(!v["b"].isString())
     * ```
     */
    public open fun isString(): Boolean = this.asStr() != null

    /**
     * If the `Value` is a String, returns the associated str. Returns None
     * otherwise.
     *
     * ```kotlin
     * val v = json("a", "some string", "b", false)
     * check(v["a"].asStr() == "some string")
     * // The boolean `false` is not a string.
     * check(v["b"].asStr() == null)
     * // JSON values are printed in JSON representation, so strings are in quotes.
     * //
     * // The value is: "some string"
     * println("The value is: " + (v["a"]))
     * // Rust strings are printed without quotes.
     * //
     * // The value is: some string
     * println("The value is: " + (v["a"].asStr().unwrap()))
     * ```
     */
    public open fun asStr(): kotlin.String? =
        when (this) {
            is Value.String -> {
                val (s) = this
                s
            }
            else -> null
        }

    /**
     * Returns true if the `Value` is a Number. Returns false otherwise.
     *
     * ```kotlin
     * val v = json("a", 1, "b", "2")
     * check(v["a"].isNumber())
     * // The string `"2"` is a string, not a number.
     * check(!v["b"].isNumber())
     * ```
     */
    public open fun isNumber(): Boolean =
        when (this) {
            is Value.Number -> true
            else -> false
        }

    /**
     * If the `Value` is a Number, returns the associated [Number]. Returns
     * None otherwise.
     *
     * ```kotlin
     * import number.Number
     *
     * val v = json("a", 1, "b", 2.2, "c", 3, "d", "4")
     * check(v["a"].asNumber() == Number.from(1uL))
     * check(v["b"].asNumber() == Number.fromF64(2.2).unwrap())
     * check(v["c"].asNumber() == Number.from(-3L))
     * // The string `"4"` is not a number.
     * check(v["d"].asNumber() == null)
     * ```
     */
    public open fun asNumber(): io.github.kotlinmania.serdejson.number.Number? =
        when (this) {
            is Value.Number -> {
                val (number) = this
                number
            }
            else -> null
        }

    /**
     * Returns true if the `Value` is an integer between `Long.MIN` and
     * `Long.MAX`.
     *
     * For any Value on which `isI64` returns true, `asI64` is guaranteed to
     * return the integer value.
     *
     * ```kotlin
     * val big = Long.maxValue().toULong() + 10uL
     * val v = json("a", 64, "b", big, "c", 256.0)
     * check(v["a"].isI64())
     * // Greater than i64.Max.
     * check(!v["b"].isI64())
     * // Numbers with a decimal point are not considered integers.
     * check(!v["c"].isI64())
     * ```
     */
    public open fun isI64(): Boolean =
        when (this) {
            is Value.Number -> {
                val (n) = this
                n.isI64()
            }
            else -> false
        }

    /**
     * Returns true if the `Value` is an integer between zero and `ULong.MAX`.
     *
     * For any Value on which `isU64` returns true, `asU64` is guaranteed to
     * return the integer value.
     *
     * ```kotlin
     * val v = json("a", 64, "b", 64, "c", 256.0)
     * check(v["a"].isU64())
     * // Negative integer.
     * check(!v["b"].isU64())
     * // Numbers with a decimal point are not considered integers.
     * check(!v["c"].isU64())
     * ```
     */
    public open fun isU64(): Boolean =
        when (this) {
            is Value.Number -> {
                val (n) = this
                n.isU64()
            }
            else -> false
        }

    /**
     * Returns true if the `Value` is a number that can be represented by f64.
     *
     * For any Value on which `isF64` returns true, `asF64` is guaranteed to
     * return the floating point value.
     *
     * Currently this function returns true if and only if both `isI64` and
     * `isU64` return false but this is not a guarantee in the future.
     *
     * ```kotlin
     * val v = json("a", 256.0, "b", 64, "c", 64)
     * check(v["a"].isF64())
     * // Integers.
     * check(!v["b"].isF64())
     * check(!v["c"].isF64())
     * ```
     */
    public open fun isF64(): Boolean =
        when (this) {
            is Value.Number -> {
                val (n) = this
                n.isF64()
            }
            else -> false
        }

    /**
     * If the `Value` is an integer, represent it as i64 if possible. Returns
     * None otherwise.
     *
     * ```kotlin
     * val big = Long.maxValue().toULong() + 10uL
     * val v = json("a", 64, "b", big, "c", 256.0)
     * check(v["a"].asI64() == 64)
     * check(v["b"].asI64() == null)
     * check(v["c"].asI64() == null)
     * ```
     */
    public open fun asI64(): Long? =
        when (this) {
            is Value.Number -> {
                val (n) = this
                n.asI64()
            }
            else -> null
        }

    /**
     * If the `Value` is an integer, represent it as u64 if possible. Returns
     * None otherwise.
     *
     * ```kotlin
     * val v = json("a", 64, "b", 64, "c", 256.0)
     * check(v["a"].asU64() == 64)
     * check(v["b"].asU64() == null)
     * check(v["c"].asU64() == null)
     * ```
     */
    public open fun asU64(): ULong? =
        when (this) {
            is Value.Number -> {
                val (n) = this
                n.asU64()
            }
            else -> null
        }

    /**
     * If the `Value` is a number, represent it as f64 if possible. Returns
     * None otherwise.
     *
     * ```kotlin
     * val v = json("a", 256.0, "b", 64, "c", 64)
     * check(v["a"].asF64() == 256.0)
     * check(v["b"].asF64() == 64.0)
     * check(v["c"].asF64() == -64.0)
     * ```
     */
    public open fun asF64(): Double? =
        when (this) {
            is Value.Number -> {
                val (n) = this
                n.asF64()
            }
            else -> null
        }

    /**
     * Returns true if the `Value` is a Boolean. Returns false otherwise.
     *
     * For any Value on which `isBoolean` returns true, `asBool` is
     * guaranteed to return the boolean value.
     *
     * ```kotlin
     * val v = json("a", false, "b", "false")
     * check(v["a"].isBoolean())
     * // The string `"false"` is a string, not a boolean.
     * check(!v["b"].isBoolean())
     * ```
     */
    public open fun isBoolean(): Boolean = this.asBool() != null

    /**
     * If the `Value` is a Boolean, returns the associated bool. Returns None
     * otherwise.
     *
     * ```kotlin
     * val v = json("a", false, "b", "false")
     * check(v["a"].asBool() == false)
     * // The string `"false"` is a string, not a boolean.
     * check(v["b"].asBool() == null)
     * ```
     */
    public open fun asBool(): Boolean? =
        when (this) {
            is Value.Bool -> {
                val (b) = this
                b
            }
            else -> null
        }

    /**
     * Returns true if the `Value` is a Null. Returns false otherwise.
     *
     * For any Value on which `isNull` returns true, `asNull` is guaranteed
     * to return `Some(())`.
     *
     * ```kotlin
     * val v = json("a", nullVal, "b", false)
     * check(v["a"].isNull())
     * // The boolean `false` is not null.
     * check(!v["b"].isNull())
     * ```
     */
    public open fun isNull(): Boolean = this.asNull() != null

    /**
     * If the `Value` is a Null, returns (). Returns None otherwise.
     *
     * ```kotlin
     * val v = json("a", nullVal, "b", false)
     * check(v["a"].asNull() == Unit)
     * // The boolean `false` is not null.
     * check(v["b"].asNull() == null)
     * ```
     */
    public open fun asNull(): Unit? =
        when (this) {
            Value.Null -> Unit
            else -> null
        }

    /**
     * Looks up a value by a JSON Pointer.
     *
     * JSON Pointer defines a string syntax for identifying a specific value
     * within a JavaScript Object Notation (JSON) document.
     *
     * A Pointer is a Unicode string with the reference tokens separated by `/`.
     * Inside tokens `/` is replaced by `~ 1` and `~` is replaced by `~ 0`. The
     * addressed value is returned and if there is no such value `None` is
     * returned.
     *
     * For more information read [RFC6901](https://tools.ietf.org/html/rfc6901).
     *
     * # Examples
     *
     * ```kotlin
     * val data = json("x", "y", "z", "zz")
     * check(data.pointer("/x/y/1").unwrap() == json("zz"))
     * check(data.pointer("/a/b/c") == null)
     * ```
     */
    public open fun pointer(pointer: kotlin.String): Value? {
        if (pointer.isEmpty()) {
            return this
        }
        if (!pointer.startsWith('/')) {
            return null
        }
        return pointer.split('/').skip(1).map({ x -> x.replace("~1", "/").replace("~0", "~") }).tryFold(this, { target, token -> when (target) {
            is Value.Object -> {
                val (map) = target
                map.get(token)
            }
            is Value.Array -> {
                val (list) = target
                parseIndex(token)?.let({ x -> list.getChecked(x) })
            }
            else -> null
        } })
    }

    /**
     * Looks up a value by a JSON Pointer and returns a mutable reference to
     * that value.
     *
     * JSON Pointer defines a string syntax for identifying a specific value
     * within a JavaScript Object Notation (JSON) document.
     *
     * A Pointer is a Unicode string with the reference tokens separated by `/`.
     * Inside tokens `/` is replaced by `~ 1` and `~` is replaced by `~ 0`. The
     * addressed value is returned and if there is no such value `None` is
     * returned.
     *
     * For more information read [RFC6901](https://tools.ietf.org/html/rfc6901).
     *
     * # Example of Use
     *
     * ```kotlin
     * import serdejson.fromStr
     *
     * fun main() {
     *     val s = "{\"x\": 1.0, \"y\": 2.0}"
     *     var value: Value = fromStr(s).unwrap()
     *     // Check value using read-only pointer
     *     check(value.pointer("/x") == 1.0.into())
     *     // Change value with direct assignment
     *     value.pointerMut("/x")!! = 1.5.into()
     *     // Check that new value was written
     *     check(value.pointer("/x") == 1.5.into())
     *     // Or change the value only if it exists
     *     value.pointerMut("/x")?.let({ v -> v = 1.5.into() })
     *     // "Steal" ownership of a value. Can replace with any valid Value.
     *     val oldX = value.pointerMut("/x")?.let({ it.take() })!!
     *     check(oldX == 1.5)
     *     check(value.pointer("/x")!! == Value.Null)
     * }
     * ```
     */
    public open fun pointerMut(pointer: kotlin.String): Value? {
        if (pointer.isEmpty()) {
            return this
        }
        if (!pointer.startsWith('/')) {
            return null
        }
        return pointer.split('/').skip(1).map({ x -> x.replace("~1", "/").replace("~0", "~") }).tryFold(this, { target, token -> when (target) {
            is Value.Object -> {
                val (map) = target
                map.get(token)
            }
            is Value.Array -> {
                val (list) = target
                parseIndex(token)?.let({ x -> list.getChecked(x) })
            }
            else -> null
        } })
    }

    /**
     * Takes the value out of the `Value`, leaving a `Null` in its place.
     *
     * ```kotlin
     * var v = json("x", "y")
     * check(v["x"].take() == json("y"))
     * check(v == json("x", nullVal))
     * ```
     */
    public open fun take(): Value = replace(this, Value.Null)

    /**
     * Reorders the entries of all `Value.Object` nested within this JSON
     * value according to `String`s usual ordering.
     *
     * If serdeJson's "preserveOrder" feature is not enabled, this method
     * does no work because all JSON maps are always kept in a sorted state.
     *
     * If serdeJson's "preserveOrder" feature is enabled, this method
     * destroys the original source order or insertion order of the JSON
     * objects in favor of an alphanumerical order that matches how a BTreeMap
     * with the same contents would be ordered.
     */
    public open fun sortAllObjects() {
        when (this) {
            is Value.Object -> {
                val (map) = this
                map.sortKeys()
                map.valuesMut().forEach({ it.sortAllObjects() })
            }
            is Value.Array -> {
                val (list) = this
                list.forEach({ it.sortAllObjects() })
            }
            else -> {}
        }
    }

    public companion object {
        /**
         * The default value is `Value.Null`.
         *
         * This is useful for handling omitted `Value` fields when deserializing.
         *
         * # Examples
         *
         * ```kotlin
         * import io.github.kotlinmania.rustlang.core.result.Result
         * import serdejson.fromStr
         *
         * open class Settings(
         *     public var level: Int,
         *     @serde(default)
         *     public var extras: Value,
         * )
         * val data = " { \"level\": 42 } "
         * val s: Settings = when (val tryResult = fromStr(data)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err(tryResult.errValue()) }
         * check(s.level == 42)
         * check(s.extras == Value.Null)
         * return Result.Ok(Unit)
         * ```
         */
        public fun default(): Value = Value.Null
    }
}
