// port-lint: source value/ser.rs
package io.github.kotlinmania.serdejson.value.ser

import io.github.kotlinmania.itoa.Buffer
import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.withCapacity
import io.github.kotlinmania.rustlang.core.I128
import io.github.kotlinmania.rustlang.core.U128
import io.github.kotlinmania.serdecore.ser.Impossible
import io.github.kotlinmania.serdecore.ser.Serialize
import io.github.kotlinmania.serdecore.ser.SerializeSeq
import io.github.kotlinmania.serdecore.ser.SerializeStruct
import io.github.kotlinmania.serdecore.ser.SerializeTuple
import io.github.kotlinmania.serdecore.ser.SerializeTupleStruct
import io.github.kotlinmania.serdecore.ser.end
import io.github.kotlinmania.serdecore.ser.serializeElement
import io.github.kotlinmania.serdejson.error.Error
import io.github.kotlinmania.serdejson.error.ErrorCode
import io.github.kotlinmania.serdejson.error.Result
import io.github.kotlinmania.serdejson.map.Map
import io.github.kotlinmania.serdejson.map.insert
import io.github.kotlinmania.serdejson.map.new
import io.github.kotlinmania.serdejson.number.TOKEN
import io.github.kotlinmania.serdejson.ser.serializeBool
import io.github.kotlinmania.serdejson.ser.serializeI64
import io.github.kotlinmania.serdejson.ser.serializeMap
import io.github.kotlinmania.serdejson.ser.serializeSeq
import io.github.kotlinmania.serdejson.ser.serializeStr
import io.github.kotlinmania.serdejson.ser.serializeU64
import io.github.kotlinmania.serdejson.ser.serializeUnit
import io.github.kotlinmania.serdejson.value.Value
import io.github.kotlinmania.serdejson.value.toValue
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

public fun <S> Value.serialize(serializer: S): RustResult<Ok, Error> where S : io.github.kotlinmania.serdecore.Serializer {
    return when (this) {
        Value.Null -> serializer.serializeUnit()
        is Value.Bool -> {
            val (b) = this
            serializer.serializeBool(b)
        }
        is Value.Number -> {
            val (n) = this
            n.serialize(serializer)
        }
        is Value.String -> {
            val (s) = this
            serializer.serializeStr(s)
        }
        is Value.Array -> {
            val (v) = this
            v.serialize(serializer)
        }
        is Value.Object -> {
            val (m) = this
            var map =
                run {
                    val matchVal = serializer.serializeMap(m.size)
                    when (matchVal) { is RustResult.Ok -> {
                        val value = matchVal.okValue()
                        value
                    }; is RustResult.Err -> {
                        val err = matchVal.errValue()
                        return result.Result.Err(err)
                    } }
                }
            for ((k, v1) in m) {
                run {
                    val matchVal1 = map.serializeEntry(k, v1)
                    when (matchVal1) { is RustResult.Ok -> {
                        val value1 = matchVal1.okValue()
                        value1
                    }; is RustResult.Err -> {
                        val err1 = matchVal1.errValue()
                        return result.Result.Err(err1)
                    } }
                }
            }
            map.end()
        }
    }
}

/**
 * Serializer whose output is a `Value`.
 *
 * This is the serializer that backs [`serdeJson.toValue`][toValue].
 * Unlike the main serdeJson serializer which goes from some serializable
 * value of type `T` to JSON text, this one goes from `T` to
 * `serdeJson.Value`.
 *
 * The `toValue` function is implementable as:
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.core.result.Result
 * import serde.Serialize
 * import serdejson.Error
 * import serdejson.Value
 * import serdejson.value.Serializer
 *
 * fun <T> toValue(input: T): Result<Value, Error> where T : Serialize {
 *     return input.serialize(Serializer)
 * }
 * ```
 */
public open class Serializer : io.github.kotlinmania.serdecore.Serializer {
    public open fun serializeBool(value: Boolean): Result<Value> = RustResult.Ok<Value, Error>(Value.Bool(value))

    public open fun serializeI8(value: Byte): Result<Value> = this.serializeI64(value.toLong())

    public open fun serializeI16(value: Short): Result<Value> = this.serializeI64(value.toLong())

    public open fun serializeI32(value: Int): Result<Value> = this.serializeI64(value.toLong())

    public open fun serializeI64(value: Long): Result<Value> = RustResult.Ok<Value, Error>(Value.Number(Number.from(value)))

    public open fun serializeI128(value: I128): Result<Value> = RustResult.Ok<Value, Error>(Value.Number(Number.from(value)))

    public open fun serializeU8(value: UByte): Result<Value> = this.serializeU64(value.toULong())

    public open fun serializeU16(value: UShort): Result<Value> = this.serializeU64(value.toULong())

    public open fun serializeU32(value: UInt): Result<Value> = this.serializeU64(value.toULong())

    public open fun serializeU64(value: ULong): Result<Value> = RustResult.Ok<Value, Error>(Value.Number(Number.from(value)))

    public open fun serializeU128(value: U128): Result<Value> = RustResult.Ok<Value, Error>(Value.Number(Number.from(value)))

    public open fun serializeF32(float: Float): Result<Value> = RustResult.Ok<Value, Error>(Value.from(float))

    public open fun serializeF64(float: Double): Result<Value> = RustResult.Ok<Value, Error>(Value.from(float))

    public open fun serializeChar(value: Char): Result<Value> {
        val s = RustAllocString.new()
        s.push(value)
        return RustResult.Ok<Value, Error>(Value.String(s))
    }

    public open fun serializeStr(value: String): Result<Value> = RustResult.Ok<Value, Error>(Value.String(RustAllocString.from(value)))

    public open fun serializeBytes(value: List<UByte>): Result<Value> {
        val vec = value.map({ b -> Value.Number(Number.from(b)) }).collect()
        return RustResult.Ok<Value, Error>(Value.Array(vec))
    }

    public open fun serializeUnit(): Result<Value> = RustResult.Ok<Value, Error>(Value.Null)

    public open fun serializeUnitStruct(name: String): Result<Value> = this.serializeUnit()

    public open fun serializeUnitVariant(name: String, variantIndex: UInt, variant: String): Result<Value> = this.serializeStr(variant)

    public open fun <T> serializeNewtypeStruct(name: String, value: T): Result<Value> where T : Serialize = value.serialize(this)

    public open fun <T> serializeNewtypeVariant(name: String, variantIndex: UInt, variant: String, value: T): Result<Value> where T : Serialize {
        val values = Map.new()
        values.put(RustAllocString.from(variant), run {
            val matchVal = toValue(value)
            when (matchVal) { is RustResult.Ok -> {
                val value1 = matchVal.okValue()
                value1
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return result.Result.Err(err)
            } }
        })
        return RustResult.Ok<Value, Error>(Value.Object(values))
    }

    public open fun serializeNone(): Result<Value> = this.serializeUnit()

    public open fun <T> serializeSome(value: T): Result<Value> where T : Serialize = value.serialize(this)

    public open fun serializeSeq(len: Int?): Result<SerializeVec> = RustResult.Ok<SerializeVec, Error>(SerializeVec(vec = Vec.withCapacity((len ?: 0))))

    public open fun serializeTuple(len: Int): Result<SerializeVec> = this.serializeSeq(len)

    public open fun serializeTupleStruct(name: String, len: Int): Result<SerializeVec> = this.serializeSeq(len)

    public open fun serializeTupleVariant(name: String, variantIndex: UInt, variant: String, len: Int): Result<SerializeTupleVariant> = RustResult.Ok<SerializeTupleVariant, Error>(SerializeTupleVariant(name = RustAllocString.from(variant), vec = Vec.withCapacity(len)))

    public open fun serializeMap(len: Int?): Result<SerializeMap> = RustResult.Ok<SerializeMap, Error>(SerializeMap.Map(map = Map.withCapacity((len ?: 0)), nextKey = null))

    public open fun serializeStruct(name: String, len: Int): Result<SerializeMap> =
        when (name) {
            TOKEN -> RustResult.Ok<SerializeMap, Error>(SerializeMap.Number(outValue = null))
            else -> this.serializeMap(len)
        }

    public open fun serializeStructVariant(name: String, variantIndex: UInt, variant: String, len: Int): Result<SerializeStructVariant> = RustResult.Ok<SerializeStructVariant, Error>(SerializeStructVariant(name = RustAllocString.from(variant), map = Map.new()))

    public open fun <T> collectStr(value: T): Result<Value> = RustResult.Ok<Value, Error>(Value.String(value.toString()))

    public companion object
}

public open class SerializeVec internal constructor(
    vecCtorArg: Vec<Value, Global>,
) : SerializeSeq, SerializeTuple, SerializeTupleStruct {
    public var vec: Vec<Value, Global> = vecCtorArg
        internal set

    public open fun <T> serializeElement(value: T): Result<Unit> where T : Serialize {
        this.vec.push(run {
            val matchVal = toValue(value)
            when (matchVal) { is RustResult.Ok -> {
                val value1 = matchVal.okValue()
                value1
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return result.Result.Err(err)
            } }
        })
        return RustResult.Ok<Unit, Error>(Unit)
    }

    public open fun end(): Result<Value> = RustResult.Ok<Value, Error>(Value.Array(this.vec))

    public open fun <T> serializeElementSerializeTuple(value: T): Result<Unit> where T : Serialize = this.serializeElement(value)

    public open fun endSerializeTuple(): Result<Value> = this.end()

    public open fun <T> serializeField(value: T): Result<Unit> where T : Serialize = this.serializeElement(value)

    public open fun endSerializeTupleStruct(): Result<Value> = this.end()

    public companion object {
        public operator fun invoke(
            vec: Vec<Value, Global>,
        ): SerializeVec = SerializeVec(
            vecCtorArg = vec,
        )
    }
}

public open class SerializeTupleVariant internal constructor(
    public var name: RustAllocString,
    vecCtorArg: Vec<Value, Global>,
) : io.github.kotlinmania.serdecore.ser.SerializeTupleVariant {
    public var vec: Vec<Value, Global> = vecCtorArg
        internal set

    public open fun <T> serializeField(value: T): Result<Unit> where T : Serialize {
        this.vec.push(run {
            val matchVal = toValue(value)
            when (matchVal) { is RustResult.Ok -> {
                val value1 = matchVal.okValue()
                value1
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return result.Result.Err(err)
            } }
        })
        return RustResult.Ok<Unit, Error>(Unit)
    }

    public open fun end(): Result<Value> {
        val obj = Map.new()
        obj.put(this.name, Value.Array(this.vec))
        return RustResult.Ok<Value, Error>(Value.Object(obj))
    }

    public companion object {
        public operator fun invoke(
            name: RustAllocString,
            vec: Vec<Value, Global>,
        ): SerializeTupleVariant = SerializeTupleVariant(
            name = name,
            vecCtorArg = vec,
        )
    }
}

public sealed class SerializeMap : io.github.kotlinmania.serdecore.ser.SerializeMap, SerializeStruct {
    public data class Map(public var map: io.github.kotlinmania.serdejson.map.Map<RustAllocString, Value>, public var nextKey: RustAllocString?) : SerializeMap()
    public data class Number(public var outValue: Value?) : SerializeMap()

    public open fun <T> serializeKey(key: T): Result<Unit> where T : Serialize {
        return when (this) {
            is SerializeMap.Map -> {
                var nextKey = this.nextKey
                nextKey = run {
                    val matchVal = key.serialize(MapKeySerializer())
                    when (matchVal) { is RustResult.Ok -> {
                        val value = matchVal.okValue()
                        value
                    }; is RustResult.Err -> {
                        val err = matchVal.errValue()
                        return result.Result.Err(err)
                    } }
                }
                RustResult.Ok<Unit, Error>(Unit)
            }
            is SerializeMap.Number -> kotlin.error("unreachable")
        }
    }

    public open fun <T> serializeValue(value: T): Result<Unit> where T : Serialize {
        return when (this) {
            is SerializeMap.Map -> {
                var map = this.map
                var nextKey = this.nextKey
                val key = nextKey.take()
                // Panic because this indicates a bug in the program rather than an
                // expected failure.
                val key1 = key.expect("serialize_value called before serialize_key")
                map.insert(key1, run {
                    val matchVal = toValue(value)
                    when (matchVal) { is RustResult.Ok -> {
                        val value1 = matchVal.okValue()
                        value1
                    }; is RustResult.Err -> {
                        val err = matchVal.errValue()
                        return result.Result.Err(err)
                    } }
                })
                RustResult.Ok<Unit, Error>(Unit)
            }
            is SerializeMap.Number -> kotlin.error("unreachable")
        }
    }

    public open fun end(): Result<Value> =
        when (this) {
            is SerializeMap.Map -> {
                val map = this.map
                RustResult.Ok<Value, Error>(Value.Object(map))
            }
            is SerializeMap.Number -> kotlin.error("unreachable")
        }

    public open fun <T> serializeField(key: String, value: T): Result<Unit> where T : Serialize {
        return when (this) {
            is SerializeMap.Map -> io.github.kotlinmania.serdecore.ser.SerializeMap.serializeEntry(this, key, value)
            is SerializeMap.Number -> {
                var outValue = this.outValue
                if (key == TOKEN) {
                    outValue = run {
                        val matchVal = value.serialize(NumberValueEmitter())
                        when (matchVal) { is RustResult.Ok -> {
                            val value1 = matchVal.okValue()
                            value1
                        }; is RustResult.Err -> {
                            val err = matchVal.errValue()
                            return result.Result.Err(err)
                        } }
                    }
                    RustResult.Ok<Unit, Error>(Unit)
                } else {
                    RustResult.Err<Unit, Error>(invalidNumber())
                }
            }
        }
    }

    public open fun endSerializeStruct(): Result<Value> =
        when (this) {
            is SerializeMap.Map -> this.end()
            is SerializeMap.Number -> {
                val outValue = this.outValue
                RustResult.Ok<Value, Error>(outValue.expect("number value was not emitted"))
            }
        }
}

public open class SerializeStructVariant(
    public var name: RustAllocString,
    public var map: Map<RustAllocString, Value>,
) : io.github.kotlinmania.serdecore.ser.SerializeStructVariant {
    public open fun <T> serializeField(key: String, value: T): Result<Unit> where T : Serialize {
        this.map.put(RustAllocString.from(key), run {
            val matchVal = toValue(value)
            when (matchVal) { is RustResult.Ok -> {
                val value1 = matchVal.okValue()
                value1
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return result.Result.Err(err)
            } }
        })
        return RustResult.Ok<Unit, Error>(Unit)
    }

    public open fun end(): Result<Value> {
        val obj = Map.new()
        obj.put(this.name, Value.Object(this.map))
        return RustResult.Ok<Value, Error>(Value.Object(obj))
    }

    public companion object
}

public open class MapKeySerializer : io.github.kotlinmania.serdecore.Serializer {
    public open fun serializeUnitVariant(name: String, variantIndex: UInt, variant: String): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(RustAllocString.from(variant))

    public open fun <T> serializeNewtypeStruct(name: String, value: T): Result<RustAllocString> where T : Serialize = value.serialize(this)

    public open fun serializeBool(value: Boolean): Result<RustAllocString> =
        RustResult.Ok<RustAllocString, Error>(RustAllocString.from(if (value) {
            "true"
        } else {
            "false"
        }))

    public open fun serializeI8(value: Byte): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(Buffer.new().format(value).toOwned())

    public open fun serializeI16(value: Short): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(Buffer.new().format(value).toOwned())

    public open fun serializeI32(value: Int): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(Buffer.new().format(value).toOwned())

    public open fun serializeI64(value: Long): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(Buffer.new().format(value).toOwned())

    public open fun serializeI128(value: I128): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(Buffer.new().format(value).toOwned())

    public open fun serializeU8(value: UByte): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(Buffer.new().format(value).toOwned())

    public open fun serializeU16(value: UShort): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(Buffer.new().format(value).toOwned())

    public open fun serializeU32(value: UInt): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(Buffer.new().format(value).toOwned())

    public open fun serializeU64(value: ULong): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(Buffer.new().format(value).toOwned())

    public open fun serializeU128(value: U128): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(Buffer.new().format(value).toOwned())

    public open fun serializeF32(value: Float): Result<RustAllocString> =
        if (value.isFinite()) {
            RustResult.Ok<RustAllocString, Error>(io.github.kotlinmania.zmij.Buffer.new().formatFinite(value).toOwned())
        } else {
            RustResult.Err<RustAllocString, Error>(floatKeyMustBeFinite())
        }

    public open fun serializeF64(value: Double): Result<RustAllocString> =
        if (value.isFinite()) {
            RustResult.Ok<RustAllocString, Error>(io.github.kotlinmania.zmij.Buffer.new().formatFinite(value).toOwned())
        } else {
            RustResult.Err<RustAllocString, Error>(floatKeyMustBeFinite())
        }

    public open fun serializeChar(value: Char): Result<RustAllocString> =
        RustResult.Ok<RustAllocString, Error>(run {
            val s = RustAllocString.new()
            s.push(value)
            s
        })

    public open fun serializeStr(value: String): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(RustAllocString.from(value))

    public open fun serializeBytes(value: List<UByte>): Result<RustAllocString> = RustResult.Err<RustAllocString, Error>(keyMustBeAString())

    public open fun serializeUnit(): Result<RustAllocString> = RustResult.Err<RustAllocString, Error>(keyMustBeAString())

    public open fun serializeUnitStruct(name: String): Result<RustAllocString> = RustResult.Err<RustAllocString, Error>(keyMustBeAString())

    public open fun <T> serializeNewtypeVariant(name: String, variantIndex: UInt, variant: String, value: T): Result<RustAllocString> where T : Serialize = RustResult.Err<RustAllocString, Error>(keyMustBeAString())

    public open fun serializeNone(): Result<RustAllocString> = RustResult.Err<RustAllocString, Error>(keyMustBeAString())

    public open fun <T> serializeSome(value: T): Result<RustAllocString> where T : Serialize = RustResult.Err<RustAllocString, Error>(keyMustBeAString())

    public open fun serializeSeq(len: Int?): Result<Impossible<RustAllocString, Error>> = RustResult.Err<Impossible<RustAllocString, Error>, Error>(keyMustBeAString())

    public open fun serializeTuple(len: Int): Result<Impossible<RustAllocString, Error>> = RustResult.Err<Impossible<RustAllocString, Error>, Error>(keyMustBeAString())

    public open fun serializeTupleStruct(name: String, len: Int): Result<Impossible<RustAllocString, Error>> = RustResult.Err<Impossible<RustAllocString, Error>, Error>(keyMustBeAString())

    public open fun serializeTupleVariant(name: String, variantIndex: UInt, variant: String, len: Int): Result<Impossible<RustAllocString, Error>> = RustResult.Err<Impossible<RustAllocString, Error>, Error>(keyMustBeAString())

    public open fun serializeMap(len: Int?): Result<Impossible<RustAllocString, Error>> = RustResult.Err<Impossible<RustAllocString, Error>, Error>(keyMustBeAString())

    public open fun serializeStruct(name: String, len: Int): Result<Impossible<RustAllocString, Error>> = RustResult.Err<Impossible<RustAllocString, Error>, Error>(keyMustBeAString())

    public open fun serializeStructVariant(name: String, variantIndex: UInt, variant: String, len: Int): Result<Impossible<RustAllocString, Error>> = RustResult.Err<Impossible<RustAllocString, Error>, Error>(keyMustBeAString())

    public open fun <T> collectStr(value: T): Result<RustAllocString> = RustResult.Ok<RustAllocString, Error>(value.toString())

    public companion object
}

internal fun keyMustBeAString(): Error = Error.syntax(ErrorCode.KeyMustBeAString, 0, 0)

internal fun floatKeyMustBeFinite(): Error = Error.syntax(ErrorCode.FloatKeyMustBeFinite, 0, 0)

public open class NumberValueEmitter : io.github.kotlinmania.serdecore.ser.Serializer {
    public open fun serializeBool(v: Boolean): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeI8(v: Byte): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeI16(v: Short): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeI32(v: Int): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeI64(v: Long): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeU8(v: UByte): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeU16(v: UShort): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeU32(v: UInt): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeU64(v: ULong): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeF32(v: Float): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeF64(v: Double): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeChar(v: Char): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeStr(value: String): Result<Value> {
        val n =
            run {
                val matchVal = RustAllocString.from(value).parse()
                when (matchVal) { is RustResult.Ok -> {
                    val value1 = matchVal.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err = matchVal.errValue()
                    return result.Result.Err(err)
                } }
            }
        return RustResult.Ok<Value, Error>(Value.Number(n))
    }

    public open fun serializeBytes(value: List<UByte>): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeNone(): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun <T> serializeSome(value: T): Result<Value> where T : Serialize = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeUnit(): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeUnitStruct(name: String): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeUnitVariant(name: String, variantIndex: UInt, variant: String): Result<Value> = RustResult.Err<Value, Error>(invalidNumber())

    public open fun <T> serializeNewtypeStruct(name: String, value: T): Result<Value> where T : Serialize = RustResult.Err<Value, Error>(invalidNumber())

    public open fun <T> serializeNewtypeVariant(name: String, variantIndex: UInt, variant: String, value: T): Result<Value> where T : Serialize = RustResult.Err<Value, Error>(invalidNumber())

    public open fun serializeSeq(len: Int?): Result<Impossible<Value, Error>> = RustResult.Err<Impossible<Value, Error>, Error>(invalidNumber())

    public open fun serializeTuple(len: Int): Result<Impossible<Value, Error>> = RustResult.Err<Impossible<Value, Error>, Error>(invalidNumber())

    public open fun serializeTupleStruct(name: String, len: Int): Result<Impossible<Value, Error>> = RustResult.Err<Impossible<Value, Error>, Error>(invalidNumber())

    public open fun serializeTupleVariant(name: String, variantIndex: UInt, variant: String, len: Int): Result<Impossible<Value, Error>> = RustResult.Err<Impossible<Value, Error>, Error>(invalidNumber())

    public open fun serializeMap(len: Int?): Result<Impossible<Value, Error>> = RustResult.Err<Impossible<Value, Error>, Error>(invalidNumber())

    public open fun serializeStruct(name: String, len: Int): Result<Impossible<Value, Error>> = RustResult.Err<Impossible<Value, Error>, Error>(invalidNumber())

    public open fun serializeStructVariant(name: String, variantIndex: UInt, variant: String, len: Int): Result<Impossible<Value, Error>> = RustResult.Err<Impossible<Value, Error>, Error>(invalidNumber())

    public companion object
}

internal fun invalidNumber(): Error = Error.syntax(ErrorCode.InvalidNumber, 0, 0)
