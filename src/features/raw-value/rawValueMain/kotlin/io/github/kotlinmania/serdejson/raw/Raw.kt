// port-lint: source raw.rs
package io.github.kotlinmania.serdejson.raw

import io.github.kotlinmania.rustlang.alloc.borrow.ToOwned
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.core.fmt.DebugTuple
import io.github.kotlinmania.rustlang.core.mem.TransparentTypeLayout
import io.github.kotlinmania.rustlang.core.mem.TypeLayout
import io.github.kotlinmania.rustlang.core.mem.UnresolvedTypeLayout
import io.github.kotlinmania.rustlang.core.mem.allocateNativeCell
import io.github.kotlinmania.rustlang.core.mem.transmuteWithLayouts
import io.github.kotlinmania.rustlang.core.ptr.MutPtr
import io.github.kotlinmania.rustlang.core.ptr.mutptr.len
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.serdecore.de
import io.github.kotlinmania.serdecore.de.Deserialize
import io.github.kotlinmania.serdecore.de.DeserializeSeed
import io.github.kotlinmania.serdecore.de.Deserializer
import io.github.kotlinmania.serdecore.de.IntoDeserializer
import io.github.kotlinmania.serdecore.de.MapAccess
import io.github.kotlinmania.serdecore.de.Unexpected
import io.github.kotlinmania.serdecore.de.Visitor
import io.github.kotlinmania.serdecore.de.value.BorrowedStrDeserializer
import io.github.kotlinmania.serdecore.ser.Serialize
import io.github.kotlinmania.serdecore.ser.SerializeStruct
import io.github.kotlinmania.serdecore.ser.Serializer
import io.github.kotlinmania.serdejson.ToString
import io.github.kotlinmania.serdejson.de.deserializeAny
import io.github.kotlinmania.serdejson.de.deserializeBool
import io.github.kotlinmania.serdejson.de.deserializeByteBuf
import io.github.kotlinmania.serdejson.de.deserializeBytes
import io.github.kotlinmania.serdejson.de.deserializeChar
import io.github.kotlinmania.serdejson.de.deserializeEnum
import io.github.kotlinmania.serdejson.de.deserializeF32
import io.github.kotlinmania.serdejson.de.deserializeF64
import io.github.kotlinmania.serdejson.de.deserializeI128
import io.github.kotlinmania.serdejson.de.deserializeI16
import io.github.kotlinmania.serdejson.de.deserializeI32
import io.github.kotlinmania.serdejson.de.deserializeI64
import io.github.kotlinmania.serdejson.de.deserializeI8
import io.github.kotlinmania.serdejson.de.deserializeIdentifier
import io.github.kotlinmania.serdejson.de.deserializeIgnoredAny
import io.github.kotlinmania.serdejson.de.deserializeMap
import io.github.kotlinmania.serdejson.de.deserializeNewtypeStruct
import io.github.kotlinmania.serdejson.de.deserializeOption
import io.github.kotlinmania.serdejson.de.deserializeSeq
import io.github.kotlinmania.serdejson.de.deserializeStr
import io.github.kotlinmania.serdejson.de.deserializeString
import io.github.kotlinmania.serdejson.de.deserializeStruct
import io.github.kotlinmania.serdejson.de.deserializeTuple
import io.github.kotlinmania.serdejson.de.deserializeTupleStruct
import io.github.kotlinmania.serdejson.de.deserializeU128
import io.github.kotlinmania.serdejson.de.deserializeU16
import io.github.kotlinmania.serdejson.de.deserializeU32
import io.github.kotlinmania.serdejson.de.deserializeU64
import io.github.kotlinmania.serdejson.de.deserializeU8
import io.github.kotlinmania.serdejson.de.deserializeUnit
import io.github.kotlinmania.serdejson.de.deserializeUnitStruct
import io.github.kotlinmania.serdejson.de.fromStr
import io.github.kotlinmania.serdejson.de.nextValueSeed
import io.github.kotlinmania.serdejson.error.Error
import io.github.kotlinmania.serdejson.ser.serializeStruct

public typealias Owned = RawValue

/**
 * Reference to a range of bytes encompassing a single valid JSON value in the
 * input data.
 *
 * A `RawValue` can be used to defer parsing parts of a payload until later,
 * or to avoid parsing it at all in the case that part of the payload just
 * needs to be transferred verbatim into a different output object.
 *
 * When serializing, a value of this type will retain its original formatting
 * and will not be minified or pretty-printed.
 *
 * # Note
 *
 * `RawValue` is only available if serde\_json is built with the `"rawValue"`
 * feature.
 *
 * ```toml
 * [dependencies]
 * serdeJson = { version = "1.0", features = ["rawValue"] }
 * ```
 *
 * # Example
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
 * import io.github.kotlinmania.rustlang.core.result.Result as RustResult
 * import serde.Deserialize
 * import serde.Serialize
 * import serdejson.Result
 * import serdejson.fromStr
 * import serdejson.toString
 * import serdejson.value.RawValue
 *
 * open class Input(
 *     public var code: UInt,
 *     @serde(borrow)
 *     public var payload: RawValue,
 * )
 * open class Output(public var info: Pair<UInt, RawValue>)
 * // Efficiently rearrange JSON input containing separate "code" and "payload"
 * // keys into a single "info" key holding an array of code and payload.
 * //
 * // This could be done equivalently using serdeJson.Value as the type for
 * // payload, but &RawValue will perform better because it does not require
 * // memory allocation. The correct range of bytes is borrowed from the input
 * // data and pasted verbatim into the output.
 * fun rearrange(input: String): Result<RustAllocString> {
 *     val input1: Input = when (val tryResult = fromStr(input)) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err(tryResult.errValue()) }
 *     val output = Output(info = Pair(input1.code, input1.payload))
 *     return toString(output)
 * }
 * fun main(): Result<Unit> {
 *     val out = when (val tryResult = rearrange(" {\"code\": 200, \"payload\": {}} ")) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err(tryResult.errValue()) }
 *     check(out == "{\"info\":[200,{}]}")
 *     return RustResult.Ok(Unit)
 * }
 * return RustResult.Ok(Unit)
 * ```
 *
 * # Ownership
 *
 * The typical usage of `RawValue` will be in the borrowed form:
 *
 * ```kotlin
 * open class SomeStruct(
 *     @serde(borrow)
 *     public var rawValue: RawValue,
 * )
 * ```
 *
 * The borrowed form is suitable when deserializing through
 * [serdeJson.fromStr] and [serdeJson.fromSlice] which support
 * borrowing from the input data without memory allocation.
 *
 * When deserializing through [serdeJson.fromReader] you will need to use
 * the boxed form of `RawValue` instead. This is almost as efficient but
 * involves buffering the raw value from the I/O stream into memory.
 *
 * ```kotlin
 * open class SomeStruct(public var rawValue: RawValue)
 * ```
 */
public open class RawValue internal constructor(
    public val fieldStorage: MutPtr,
    public val fieldLayout: TypeLayout<String> = UnresolvedTypeLayout(),
) : ToOwned, Serialize, Deserialize, IntoDeserializer<Error>, Deserializer {
    public var json: String
        get() = fieldLayout.readNative(fieldStorage.rawAddress)
        set(value) { fieldLayout.writeNative(fieldStorage.rawAddress, value) }

    internal constructor(json: String, fieldLayout: TypeLayout<String> = UnresolvedTypeLayout()) : this(allocateNativeCell(json, fieldLayout), fieldLayout)

    public fun pointerLayout(): TypeLayout<RawValue> = TransparentTypeLayout(fieldLayout, { ptr, layout -> RawValue(ptr, layout) }, { it.json })

    public open fun clone(): RawValue = RawValue(this.json).toOwned()

    public open fun toOwned(): RawValue = RawValue.fromOwned(RustAllocString.from(this.json).intoBoxedStr().asStr())

    public open fun fmt(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { DebugTuple(formatter, "RawValue").field("${this.json}").finish(); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public open fun fmtDisplay(f: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { f.append(this.json); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    /**
     * Access the JSON text underlying a raw value.
     *
     * # Example
     *
     * ```kotlin
     * import io.github.kotlinmania.rustlang.core.result.Result as RustResult
     * import serde.Deserialize
     * import serdejson.Result
     * import serdejson.fromStr
     * import serdejson.value.RawValue
     *
     * open class Response(
     *     public var code: UInt,
     *     @serde(borrow)
     *     public var payload: RawValue,
     * )
     * fun process(input: String): Result<Unit> {
     *     val response: Response = when (val tryResult = fromStr(input)) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err(tryResult.errValue()) }
     *     val payload = response.payload.get()
     *     if (payload.startsWith('{')) {
     *         // handle a payload which is a JSON map
     *     } else {
     *         // handle any other type
     *     }
     *     return RustResult.Ok(Unit)
     * }
     * fun main(): Result<Unit> {
     *     when (val tryResult = process(" {\"code\": 200, \"payload\": {}} ")) { is RustResult.Ok -> tryResult.okValue(); is RustResult.Err -> return RustResult.Err(tryResult.errValue()) }
     *     return RustResult.Ok(Unit)
     * }
     * return RustResult.Ok(Unit)
     * ```
     */
    public open fun get(): String = this.json.asStr()

    public open fun <S> serialize(serializer: S): Result<Ok, Error> where S : Serializer {
        var s =
            run {
                val matchVal = serializer.serializeStruct(TOKEN, 1)
                when (matchVal) { is Result.Ok -> {
                    val value = matchVal.okValue()
                    value
                }; is Result.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }
        run {
            val matchVal1 = s.serializeField(TOKEN, this.json)
            when (matchVal1) { is Result.Ok -> {
                val value1 = matchVal1.okValue()
                value1
            }; is Result.Err -> {
                val err1 = matchVal1.errValue()
                return Result.Result.Err(err1)
            } }
        }
        return s.end()
    }

    public open fun intoDeserializer(): RawValue = this

    public open fun <V> deserializeAny(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeAny(visitor)

    public open fun <V> deserializeBool(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeBool(visitor)

    public open fun <V> deserializeI8(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeI8(visitor)

    public open fun <V> deserializeI16(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeI16(visitor)

    public open fun <V> deserializeI32(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeI32(visitor)

    public open fun <V> deserializeI64(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeI64(visitor)

    public open fun <V> deserializeI128(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeI128(visitor)

    public open fun <V> deserializeU8(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeU8(visitor)

    public open fun <V> deserializeU16(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeU16(visitor)

    public open fun <V> deserializeU32(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeU32(visitor)

    public open fun <V> deserializeU64(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeU64(visitor)

    public open fun <V> deserializeU128(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeU128(visitor)

    public open fun <V> deserializeF32(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeF32(visitor)

    public open fun <V> deserializeF64(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeF64(visitor)

    public open fun <V> deserializeChar(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeChar(visitor)

    public open fun <V> deserializeStr(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeStr(visitor)

    public open fun <V> deserializeString(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeString(visitor)

    public open fun <V> deserializeBytes(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeBytes(visitor)

    public open fun <V> deserializeByteBuf(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeByteBuf(visitor)

    public open fun <V> deserializeOption(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeOption(visitor)

    public open fun <V> deserializeUnit(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeUnit(visitor)

    public open fun <V> deserializeUnitStruct(name: String, visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeUnitStruct(name, visitor)

    public open fun <V> deserializeNewtypeStruct(name: String, visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeNewtypeStruct(name, visitor)

    public open fun <V> deserializeSeq(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeSeq(visitor)

    public open fun <V> deserializeTuple(len: Int, visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeTuple(len, visitor)

    public open fun <V> deserializeTupleStruct(name: String, len: Int, visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeTupleStruct(name, len, visitor)

    public open fun <V> deserializeMap(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeMap(visitor)

    public open fun <V> deserializeStruct(name: String, fields: List<String>, visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeStruct(name, fields, visitor)

    public open fun <V> deserializeEnum(name: String, variants: List<String>, visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeEnum(name, variants, visitor)

    public open fun <V> deserializeIdentifier(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeIdentifier(visitor)

    public open fun <V> deserializeIgnoredAny(visitor: V): Result<Value, Error> where V : Visitor = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.json.asStr()).deserializeIgnoredAny(visitor)

    public companion object {
        public operator fun invoke(json: String, fieldLayout: TypeLayout<String> = UnresolvedTypeLayout()): RawValue = RawValue(json, fieldLayout)

        public fun fromFieldStorage(fieldStorage: MutPtr, fieldLayout: TypeLayout<String> = UnresolvedTypeLayout()): RawValue = RawValue(fieldStorage, fieldLayout)

        public fun fromBorrowed(json: String): RawValue = transmuteWithLayouts<String, RawValue>(json, UnresolvedTypeLayout<String>(), UnresolvedTypeLayout<RawValue>())

        public fun fromOwned(json: String): RawValue = transmuteWithLayouts<String, RawValue>(json, UnresolvedTypeLayout<String>(), UnresolvedTypeLayout<RawValue>())

        public fun intoOwned(rawValue: RawValue): String = (transmuteWithLayouts<RawValue, String>(rawValue, UnresolvedTypeLayout<RawValue>(), UnresolvedTypeLayout<String>())).asStr()

        public fun default(): RawValue = RawValue.NULL.toOwned()

        /**
         * A constant RawValue with the JSON value `null`.
         */
        public val NULL: RawValue = RawValue.fromBorrowed("null")

        /**
         * A constant RawValue with the JSON value `true`.
         */
        public val TRUE: RawValue = RawValue.fromBorrowed("true")

        /**
         * A constant RawValue with the JSON value `false`.
         */
        public val FALSE: RawValue = RawValue.fromBorrowed("false")

        /**
         * Convert an owned `String` of JSON data to an owned `RawValue`.
         *
         * This function is equivalent to `serdeJson.fromStr<Holder<RawValue >>`
         * except that we avoid an allocation and memcpy if both of the following
         * are true:
         *
         * - the input has no leading or trailing whitespace, and
         * - the input has capacity equal to its length.
         */
        public fun fromString(json: RustAllocString): Result<RawValue, Error> {
            val borrowed =
                run {
                    val matchVal = fromStr<RawValue>(json.asStr())
                    when (matchVal) { is Result.Ok -> {
                        val value = matchVal.okValue()
                        value
                    }; is Result.Err -> {
                        val err = matchVal.errValue()
                        return Result.Result.Err(err)
                    } }
                }
            if (borrowed.json.length < json.len()) {
                return Result.Ok<RawValue, Error>(borrowed.toOwned())
            }
            return Result.Ok<RawValue, Error>(RawValue.fromOwned(json.intoBoxedStr().asStr()))
        }

        public fun <D> deserialize(deserializer: D): Result<RawValue, Error> where D : Deserializer {
            open class ReferenceVisitor : Visitor {
                public open fun expecting(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { formatter.append("any valid JSON value"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

                public open fun <V> visitMap(visitor: V): Result<RawValue, Error> where V : MapAccess {
                    val value1 =
                        run {
                            val matchVal = visitor.nextKey<RawKey>()
                            when (matchVal) { is Result.Ok -> {
                                val value = matchVal.okValue()
                                value
                            }; is Result.Err -> {
                                val err = matchVal.errValue()
                                return Result.Result.Err(err)
                            } }
                        }
                    if (value1 == null) {
                        return Result.Err<RawValue, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Map, this))
                    }
                    return visitor.nextValueSeed(ReferenceFromString())
                }
            }
            return deserializer.deserializeNewtypeStruct(TOKEN, ReferenceVisitor())
        }
    }
}

public fun String.Companion.from(rawValue: RawValue): String = RawValue.intoOwned(rawValue).asStr()

/**
 * Convert a `T` into a boxed `RawValue`.
 *
 * # Example
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
 * import serde.Serialize
 * import serdejson.value.RawValue
 * import serdejson.value.toRawValue
 *
 * // Upstream crate
 * open class Thing(
 *     public var foo: RustAllocString,
 *     public var bar: RustAllocString?,
 *     public var extraData: RawValue,
 * )
 * open class MyExtraData(public var a: UInt, public var b: UInt)
 * val myThing = Thing(foo = "FooVal", bar = null, extraData = toRawValue(MyExtraData(a = 1u, b = 2u)).unwrap())
 * ```
 *
 * # Errors
 *
 * This conversion can fail if `T`s implementation of `Serialize` decides to
 * fail, or if `T` contains a map with non-string keys.
 *
 * ```kotlin
 * import io.github.kotlinmania.btree.BTreeMap
 * import serdejson.value.toRawValue
 *
 * // The keys in this map are vectors, not strings.
 * var map = BTreeMap.new()
 * map.insert(Vec.from(listOf(32, 64)), "x86")
 * println("${toRawValue(map).unwrapErr()}")
 * ```
 */
public fun <T> toRawValue(value: T): Result<RawValue, Error> where T : Serialize {
    val jsonString =
        run {
            val matchVal = ToString(value)
            when (matchVal) { is Result.Ok -> {
                val value1 = matchVal.okValue()
                value1
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    return Result.Ok<RawValue, Error>(RawValue.fromOwned(jsonString.intoBoxedStr().asStr()))
}

public val TOKEN: String = "\$serde_json::private::RawValue"

public open class RawKey : Deserialize {
    public companion object {
        public fun typeLayout(): TypeLayout<RawKey> =
            object : TypeLayout<RawKey> {
                override val alignBytes: Long = 1L
                override val sizeBytes: Long = 0L
                override fun readNative(addr: Long): RawKey =
                    RawKey()
                override fun writeNative(addr: Long, value: RawKey) {
                }
                override fun readBytes(buf: ByteArray, offset: Int): RawKey =
                    RawKey()
                override fun writeBytes(buf: ByteArray, offset: Int, value: RawKey) {
                }
            }

        public fun <D> deserialize(deserializer: D): Result<RawKey, Error> where D : Deserializer {
            open class FieldVisitor : Visitor {
                public open fun expecting(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { formatter.append("raw value"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

                public open fun <E> visitStr(s: String): Result<Unit, E> where E : io.github.kotlinmania.serdecore.de.Error =
                    if (s == TOKEN) {
                        Result.Ok<Unit, Error>(Unit)
                    } else {
                        Result.Err<Unit, Error>(io.github.kotlinmania.serdecore.de.Error.custom("unexpected raw value"))
                    }
            }
            run {
                val matchVal = deserializer.deserializeIdentifier(FieldVisitor())
                when (matchVal) { is Result.Ok -> {
                    val value = matchVal.okValue()
                    value
                }; is Result.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }
            return Result.Ok<RawKey, Error>(RawKey())
        }
    }
}

public open class ReferenceFromString : DeserializeSeed, Visitor {
    public open fun <D> deserialize(deserializer: D): Result<RawValue, Error> where D : Deserializer = deserializer.deserializeStr(this)

    public open fun expecting(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { formatter.append("raw value"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public open fun <E> visitBorrowedStr(s: String): Result<RawValue, E> where E : io.github.kotlinmania.serdecore.de.Error = Result.Ok<RawValue, E>(RawValue.fromBorrowed(s.asStr()))

    public companion object {
        public fun typeLayout(): TypeLayout<ReferenceFromString> =
            object : TypeLayout<ReferenceFromString> {
                override val alignBytes: Long = 1L
                override val sizeBytes: Long = 0L
                override fun readNative(addr: Long): ReferenceFromString =
                    ReferenceFromString()
                override fun writeNative(addr: Long, value: ReferenceFromString) {
                }
                override fun readBytes(buf: ByteArray, offset: Int): ReferenceFromString =
                    ReferenceFromString()
                override fun writeBytes(buf: ByteArray, offset: Int, value: ReferenceFromString) {
                }
            }
    }
}

public open class BoxedFromString : DeserializeSeed, Visitor {
    public open fun <D> deserialize(deserializer: D): Result<RawValue, Error> where D : Deserializer = deserializer.deserializeStr(this)

    public open fun expecting(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { formatter.append("raw value"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public open fun <E> visitStr(s: String): Result<RawValue, E> where E : io.github.kotlinmania.serdecore.de.Error = Result.Ok<RawValue, E>(RawValue.fromOwned(RustAllocString.from(s).intoBoxedStr().asStr()))

    public companion object {
        public fun typeLayout(): TypeLayout<BoxedFromString> =
            object : TypeLayout<BoxedFromString> {
                override val alignBytes: Long = 1L
                override val sizeBytes: Long = 0L
                override fun readNative(addr: Long): BoxedFromString =
                    BoxedFromString()
                override fun writeNative(addr: Long, value: BoxedFromString) {
                }
                override fun readBytes(buf: ByteArray, offset: Int): BoxedFromString =
                    BoxedFromString()
                override fun writeBytes(buf: ByteArray, offset: Int, value: BoxedFromString) {
                }
            }
    }
}

public open class RawKeyDeserializer : Deserializer {
    public open fun <V> deserializeAny(visitor: V): Result<Value, Error> where V : Visitor = visitor.visitBorrowedStr(TOKEN)

    public open fun <V : Visitor> deserializeBool(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeU8(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeU16(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeU32(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeU64(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeU128(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeI8(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeI16(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeI32(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeI64(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeI128(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeF32(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeF64(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeChar(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeStr(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeString(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeSeq(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeBytes(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeByteBuf(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeMap(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeStruct(name: String, fields: List<String>, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeOption(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeUnit(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeNewtypeStruct(name: String, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeIgnoredAny(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeUnitStruct(name: String, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeTupleStruct(name: String, len: Int, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeTuple(len: Int, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeEnum(name: String, variants: List<String>, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeIdentifier(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public companion object {
        public fun typeLayout(): TypeLayout<RawKeyDeserializer> =
            object : TypeLayout<RawKeyDeserializer> {
                override val alignBytes: Long = 1L
                override val sizeBytes: Long = 0L
                override fun readNative(addr: Long): RawKeyDeserializer =
                    RawKeyDeserializer()
                override fun writeNative(addr: Long, value: RawKeyDeserializer) {
                }
                override fun readBytes(buf: ByteArray, offset: Int): RawKeyDeserializer =
                    RawKeyDeserializer()
                override fun writeBytes(buf: ByteArray, offset: Int, value: RawKeyDeserializer) {
                }
            }
    }
}

public open class OwnedRawDeserializer(
    public var rawValue: RustAllocString?,
) : MapAccess {
    public open fun <K> nextKeySeed(seed: K): Result<Value?, Error> where K : DeserializeSeed {
        if (this.rawValue == null) {
            return Result.Ok<Value?, Error>(null)
        }
        return seed.deserialize(RawKeyDeserializer()).map({ it })
    }

    public open fun <V> nextValueSeed(seed: V): Result<Value, Error> where V : DeserializeSeed = seed.deserialize((this.rawValue.also { this.rawValue = null })!!.intoDeserializer())

    public companion object
}

public open class BorrowedRawDeserializer(
    public var rawValue: String?,
) : MapAccess {
    public open fun <K> nextKeySeed(seed: K): Result<Value?, Error> where K : DeserializeSeed {
        if (this.rawValue == null) {
            return Result.Ok<Value?, Error>(null)
        }
        return seed.deserialize(RawKeyDeserializer()).map({ it })
    }

    public open fun <V> nextValueSeed(seed: V): Result<Value, Error> where V : DeserializeSeed = seed.deserialize(BorrowedStrDeserializer.new((this.rawValue.also { this.rawValue = null })!!))

    public companion object
}
