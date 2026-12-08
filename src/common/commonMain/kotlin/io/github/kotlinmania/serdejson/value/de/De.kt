// port-lint: source value/de.rs
package io.github.kotlinmania.serdejson.value.de

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.collections.vecdeque.intoiter.IntoIter
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.I128
import io.github.kotlinmania.rustlang.core.U128
import io.github.kotlinmania.rustlang.core.mem.drop
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.serdecore.de
import io.github.kotlinmania.serdecore.de.Deserialize
import io.github.kotlinmania.serdecore.de.DeserializeSeed
import io.github.kotlinmania.serdecore.de.Deserializer
import io.github.kotlinmania.serdecore.de.EnumAccess
import io.github.kotlinmania.serdecore.de.Expected
import io.github.kotlinmania.serdecore.de.IntoDeserializer
import io.github.kotlinmania.serdecore.de.MapAccess
import io.github.kotlinmania.serdecore.de.SeqAccess
import io.github.kotlinmania.serdecore.de.Unexpected
import io.github.kotlinmania.serdecore.de.VariantAccess
import io.github.kotlinmania.serdecore.de.Visitor
import io.github.kotlinmania.serdecore.de.value.I128Deserializer
import io.github.kotlinmania.serdecore.de.value.U128Deserializer
import io.github.kotlinmania.serdejson.de.deserializeAny
import io.github.kotlinmania.serdejson.de.deserializeNumber
import io.github.kotlinmania.serdejson.de.deserializeStr
import io.github.kotlinmania.serdejson.de.doDeserializeI128
import io.github.kotlinmania.serdejson.de.doDeserializeU128
import io.github.kotlinmania.serdejson.de.fromStr
import io.github.kotlinmania.serdejson.de.nextKeySeed
import io.github.kotlinmania.serdejson.de.peek
import io.github.kotlinmania.serdejson.error.Error
import io.github.kotlinmania.serdejson.error.ErrorCode
import io.github.kotlinmania.serdejson.map.Map
import io.github.kotlinmania.serdejson.map.intoIter
import io.github.kotlinmania.serdejson.number.Number
import io.github.kotlinmania.serdejson.number.NumberFromString
import io.github.kotlinmania.serdejson.number.TOKEN
import io.github.kotlinmania.serdejson.value.Value

public fun <D> deserializeValue(deserializer: D): Result<Value, Error> where D : io.github.kotlinmania.serdecore.Deserializer {
    open class ValueVisitor : Visitor {
        public open fun expecting(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { formatter.append("any valid JSON value"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

        public open fun <E> visitBool(value: Boolean): Result<Value, E> = Result.Ok<Value, E>(Value.Bool(value))

        public open fun <E> visitI64(value: Long): Result<Value, E> = Result.Ok<Value, E>(Value.Number(Number.from(value)))

        public open fun <E> visitI128(value: I128): Result<Value, E> where E : io.github.kotlinmania.serdecore.de.Error {
            val de = I128Deserializer.new(value)
            return Number.deserialize(de).map({ Value.Number(it) })
        }

        public open fun <E> visitU64(value: ULong): Result<Value, E> = Result.Ok<Value, E>(Value.Number(Number.from(value)))

        public open fun <E> visitU128(value: U128): Result<Value, E> where E : io.github.kotlinmania.serdecore.de.Error {
            val de = U128Deserializer.new(value)
            return Number.deserialize(de).map({ Value.Number(it) })
        }

        public open fun <E> visitF64(value: Double): Result<Value, E> = Result.Ok<Value, E>((Number.fromF64(value)?.let({ Value.Number(it) }) ?: Value.Null))

        public open fun <E> visitStr(value: String): Result<Value, E> where E : io.github.kotlinmania.serdecore.de.Error = this.visitString(RustAllocString.from(value.asStr()))

        public open fun <E> visitString(value: RustAllocString): Result<Value, E> = Result.Ok<Value, E>(Value.String(value))

        public open fun <E> visitNone(): Result<Value, E> = Result.Ok<Value, E>(Value.Null)

        public open fun <D> visitSome(deserializer1: D): Result<Value, Error> where D : io.github.kotlinmania.serdecore.Deserializer = Deserialize.deserialize(deserializer1)

        public open fun <E> visitUnit(): Result<Value, E> = Result.Ok<Value, E>(Value.Null)

        public open fun <V> visitSeq(visitor: V): Result<Value, Error> where V : SeqAccess {
            val vec = Vec.new()
            while (true) {
                val matchVal1 = run {
                    val matchVal = visitor.nextElement()
                    when (matchVal) { is Result.Ok -> {
                        val value = matchVal.okValue()
                        value
                    }; is Result.Err -> {
                        val err = matchVal.errValue()
                        return Result.Result.Err(err)
                    } }
                }
                if (matchVal1 == null) break
                val elem = matchVal1
                vec.push(elem)
            }
            return Result.Ok<Value, Error>(Value.Array(vec))
        }

        public open fun <V> visitMap(visitor: V): Result<Value, Error> where V : MapAccess {
            return when (val matchVal1 = run {
                val matchVal = visitor.nextKeySeed(KeyClassifier())
                when (matchVal) { is Result.Ok -> {
                    val value = matchVal.okValue()
                    value
                }; is Result.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }) {
                KeyClass.Number -> {
                    val number: NumberFromString =
                        run {
                            val matchVal2 = visitor.nextValue()
                            when (matchVal2) { is Result.Ok -> {
                                val value1 = matchVal2.okValue()
                                value1
                            }; is Result.Err -> {
                                val err1 = matchVal2.errValue()
                                return Result.Result.Err(err1)
                            } }
                        }
                    Result.Ok<Value, Error>(Value.Number(number.value))
                }
                is KeyClass.Map -> {
                    val (firstKey) = matchVal1 as KeyClass.Map
                    var values = Map.new()
                    values.put(firstKey, run {
                        val matchVal3 = visitor.nextValue()
                        when (matchVal3) { is Result.Ok -> {
                            val value2 = matchVal3.okValue()
                            value2
                        }; is Result.Err -> {
                            val err2 = matchVal3.errValue()
                            return Result.Result.Err(err2)
                        } }
                    })
                    while (true) {
                        val matchVal5 = run {
                            val matchVal4 = visitor.nextEntry()
                            when (matchVal4) { is Result.Ok -> {
                                val value3 = matchVal4.okValue()
                                value3
                            }; is Result.Err -> {
                                val err3 = matchVal4.errValue()
                                return Result.Result.Err(err3)
                            } }
                        }
                        if (matchVal5 == null) break
                        val key = matchVal5.first
                        val value4 = matchVal5.second
                        values.put(key, value4)
                    }
                    Result.Ok<Value, Error>(Value.Object(values))
                }
                null -> Result.Ok<Value, Error>(Value.Object(Map.new()))
            }
        }
    }
    return deserializer.deserializeAny(ValueVisitor())
}

public fun fromStrValue(s: String): Result<Value, Error> = io.github.kotlinmania.serdejson.de.fromStr(s.asStr())

public fun fromStrMapStringValue(s: String): Result<Map<RustAllocString, Value>, Error> = io.github.kotlinmania.serdejson.de.fromStr(s.asStr())

internal fun <V> visitArray(array: Vec<Value, Global>, visitor: V): Result<Value, Error> where V : Visitor {
    val len = array.len()
    val deserializer = SeqDeserializer.new(array)
    val seq =
        run {
            val matchVal = visitor.visitSeq(deserializer)
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    val remaining = deserializer.iter.size
    return if (remaining == 0) {
        Result.Ok<Value, Error>(seq)
    } else {
        Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidLength(len, "fewer elements in array"))
    }
}

public fun <V> Map<RustAllocString, Value>.deserializeAny(visitor: V): Result<Value, Error> where V : Visitor {
    val len = this.size
    val deserializer = MapDeserializer.new(this)
    val map =
        run {
            val matchVal = visitor.visitMap(deserializer)
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    val remaining = deserializer.iter.len()
    return if (remaining == 0) {
        Result.Ok<Value, Error>(map)
    } else {
        Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidLength(len, "fewer elements in map"))
    }
}

public fun <V> Map<RustAllocString, Value>.deserializeEnum(name: String, variants: List<String>, visitor: V): Result<Value, Error> where V : Visitor {
    val iter = this.intoIter()
    val (variant, value) =
        when (val matchVal = iter.next()) {
            null -> {
                return Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidValue(Unexpected.Map, "map with a single key"))
            }
            else -> {
                val v = matchVal
                v
            }
        }
    // enums are encoded in json as maps with a single key:value pair
    if (iter.next() != null) {
        return Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidValue(Unexpected.Map, "map with a single key"))
    }
    return visitor.visitEnum(EnumDeserializer(variant = variant, value = value))
}

public fun <V> Map<RustAllocString, Value>.deserializeIgnoredAny(visitor: V): Result<Value, Error> where V : Visitor {
    drop(this)
    return visitor.visitUnit()
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeBool(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeI8(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeI16(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeI32(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeI64(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeI128(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeU8(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeU16(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeU32(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeU64(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeU128(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeF32(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeF64(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeChar(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeStr(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeString(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeBytes(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeByteBuf(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeOption(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeUnit(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeUnitStruct(name: String, visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeNewtypeStruct(name: String, visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeSeq(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeTuple(len: Int, visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeTupleStruct(name: String, len: Int, visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeMap(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeStruct(name: String, fields: List<String>, visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V : Visitor> Map<RustAllocString, Value>.deserializeIdentifier(visitor: V): Result<Any?, Error> {
    return this.deserializeAny(visitor)
}

public fun <V> Value.deserializeAny(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        Value.Null -> visitor.visitUnit()
        is Value.Bool -> {
            val (v) = this
            visitor.visitBool(v)
        }
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        is Value.String -> {
            val (v1) = this
            visitor.visitString(v1)
        }
        is Value.Array -> {
            val (v2) = this
            visitArray(v2, visitor)
        }
        is Value.Object -> {
            val (v3) = this
            v3.deserializeAny(visitor)
        }
    }

public fun <V> Value.deserializeI8(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeI16(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeI32(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeI64(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeI128(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeU8(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeU16(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeU32(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeU64(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeU128(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeF32(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeF64(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Number -> {
            val (n) = this
            n.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeOption(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        Value.Null -> visitor.visitNone()
        else -> visitor.visitSome(this)
    }

public fun <V> Value.deserializeEnum(name: String, variants: List<String>, visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Object -> {
            val (value) = this
            value.deserializeEnum(name, variants, visitor)
        }
        is Value.String -> {
            val (variant) = this
            visitor.visitEnum(EnumDeserializer(variant = variant, value = null))
        }
        else -> {
            val other = this
            Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(other.unexpected(), "string or map"))
        }
    }

public fun <V> Value.deserializeNewtypeStruct(name: String, visitor: V): Result<Value, Error> where V : Visitor = visitor.visitNewtypeStruct(this)

public fun <V> Value.deserializeBool(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Bool -> {
            val (v) = this
            visitor.visitBool(v)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeChar(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeString(visitor)

public fun <V> Value.deserializeStr(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeString(visitor)

public fun <V> Value.deserializeString(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.String -> {
            val (v) = this
            visitor.visitString(v)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeBytes(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeByteBuf(visitor)

public fun <V> Value.deserializeByteBuf(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.String -> {
            val (v) = this
            visitor.visitString(v)
        }
        is Value.Array -> {
            val (v1) = this
            visitArray(v1, visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeUnit(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        Value.Null -> visitor.visitUnit()
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeUnitStruct(name: String, visitor: V): Result<Value, Error> where V : Visitor = this.deserializeUnit(visitor)

public fun <V> Value.deserializeSeq(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Array -> {
            val (v) = this
            visitArray(v, visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeTuple(len: Int, visitor: V): Result<Value, Error> where V : Visitor = this.deserializeSeq(visitor)

public fun <V> Value.deserializeTupleStruct(name: String, len: Int, visitor: V): Result<Value, Error> where V : Visitor = this.deserializeSeq(visitor)

public fun <V> Value.deserializeMap(visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Object -> {
            val (v) = this
            v.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeStruct(name: String, fields: List<String>, visitor: V): Result<Value, Error> where V : Visitor =
    when (this) {
        is Value.Array -> {
            val (v) = this
            visitArray(v, visitor)
        }
        is Value.Object -> {
            val (v1) = this
            v1.deserializeAny(visitor)
        }
        else -> Result.Err<Value, Error>(this.invalidType(visitor))
    }

public fun <V> Value.deserializeIdentifier(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeString(visitor)

public fun <V> Value.deserializeIgnoredAny(visitor: V): Result<Value, Error> where V : Visitor {
    drop(this)
    return visitor.visitUnit()
}

public open class EnumDeserializer(
    public var variant: RustAllocString,
    public var value: Value?,
) : EnumAccess {
    public open fun <V> variantSeed(seed: V): Result<Pair<Value, VariantDeserializer>, Error> where V : DeserializeSeed {
        val variant = this.variant.intoDeserializer()
        val visitor = VariantDeserializer(value = this.value)
        return seed.deserialize(variant).map({ v -> Pair(v, visitor) })
    }

    public companion object
}

public fun Value.intoDeserializer(): Value = this

public fun Value.intoDeserializerError(): Value = this

public open class VariantDeserializer(
    public var value: Value?,
) : VariantAccess {
    public open fun unitVariant(): Result<Unit, Error> =
        when (val matchVal = this.value) {
            null -> Result.Ok<Unit, Error>(Unit)
            else -> {
                val value = matchVal
                Deserialize.deserialize(value)
            }
        }

    public open fun <T> newtypeVariantSeed(seed: T): Result<Value, Error> where T : DeserializeSeed =
        when (val matchVal = this.value) {
            null -> Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.UnitVariant, "newtype variant"))
            else -> {
                val value = matchVal
                seed.deserialize(value)
            }
        }

    public open fun <V> tupleVariant(len: Int, visitor: V): Result<Value, Error> where V : Visitor =
        run {
            val matchVal = this.value
            when {
                matchVal != null && matchVal is Value.Array -> {
                    val (v) = matchVal as Value.Array
                    if (v.isEmpty()) {
                        visitor.visitUnit()
                    } else {
                        visitArray(v, visitor)
                    }
                }
                matchVal != null -> {
                    val other = matchVal
                    Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(other.unexpected(), "tuple variant"))
                }
                else -> Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.UnitVariant, "tuple variant"))
            }
        }

    public open fun <V> structVariant(fields: List<String>, visitor: V): Result<Value, Error> where V : Visitor =
        run {
            val matchVal = this.value
            when {
                matchVal != null && matchVal is Value.Object -> {
                    val (v) = matchVal as Value.Object
                    v.deserializeAny(visitor)
                }
                matchVal != null -> {
                    val other = matchVal
                    Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(other.unexpected(), "struct variant"))
                }
                else -> Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.UnitVariant, "struct variant"))
            }
        }

    public companion object
}

public open class SeqDeserializer(
    public var iter: ArrayDeque<Value>,
) : SeqAccess {
    public open fun <T> nextElementSeed(seed: T): Result<Value?, Error> where T : DeserializeSeed =
        when (val matchVal = this.iter.removeFirstOrNull()) {
            null -> Result.Ok<Value?, Error>(null)
            else -> {
                val value = matchVal
                seed.deserialize(value).map({ it })
            }
        }

    public open fun sizeHint(): Int? =
        run {
            val matchVal = run { val n = this.iter.size; Pair(n, n) }
            when {
                matchVal.second != null && matchVal.first == matchVal.second -> {
                    val upper = matchVal.second!!
                    upper
                }
                else -> null
            }
        }

    public companion object {
        public fun new(vec: Vec<Value, Global>): SeqDeserializer = SeqDeserializer(iter = ArrayDeque(vec.asSlice()))
    }
}

public open class MapDeserializer(
    public var iter: io.github.kotlinmania.serdejson.map.IntoIter,
    public var value: Value?,
) : MapAccess {
    public open fun <T> nextKeySeed(seed: T): Result<Value?, Error> where T : DeserializeSeed =
        when (val matchVal = this.iter.next()) {
            null -> Result.Ok<Value?, Error>(null)
            else -> {
                val key = matchVal.first
                val value = matchVal.second
                this.value = value
                val keyDe = MapKeyDeserializer(key = key)
                seed.deserialize(keyDe).map({ it })
            }
        }

    public open fun <T> nextValueSeed(seed: T): Result<Value, Error> where T : DeserializeSeed =
        when (val matchVal = this.value.also { this.value = null }) {
            null -> Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.custom("value is missing"))
            else -> {
                val value = matchVal
                seed.deserialize(value)
            }
        }

    public open fun sizeHint(): Int? =
        run {
            val matchVal = this.iter.sizeHint()
            when {
                matchVal.second != null && matchVal.first == matchVal.second -> {
                    val upper = matchVal.second!!
                    upper
                }
                else -> null
            }
        }

    public companion object {
        public fun new(map: Map<RustAllocString, Value>): MapDeserializer = MapDeserializer(iter = map.intoIter(), value = null)
    }
}

internal fun <V> visitArrayRef(array: List<Value>, visitor: V): Result<Value, Error> where V : Visitor {
    val len = array.size
    val deserializer = SeqRefDeserializer.new(array)
    val seq =
        run {
            val matchVal = visitor.visitSeq(deserializer)
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    val remaining = deserializer.iter.size
    return if (remaining == 0) {
        Result.Ok<Value, Error>(seq)
    } else {
        Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidLength(len, "fewer elements in array"))
    }
}

public open class EnumRefDeserializer(
    public var variant: String,
    public var value: Value?,
) : EnumAccess {
    public open fun <V> variantSeed(seed: V): Result<Pair<Value, VariantRefDeserializer>, Error> where V : DeserializeSeed {
        val variant = this.variant.intoDeserializer()
        val visitor = VariantRefDeserializer(value = this.value)
        return seed.deserialize(variant).map({ v -> Pair(v, visitor) })
    }

    public companion object
}

public open class VariantRefDeserializer(
    public var value: Value?,
) : VariantAccess {
    public open fun unitVariant(): Result<Unit, Error> =
        when (val matchVal = this.value) {
            null -> Result.Ok<Unit, Error>(Unit)
            else -> {
                val value = matchVal
                Deserialize.deserialize(value)
            }
        }

    public open fun <T> newtypeVariantSeed(seed: T): Result<Value, Error> where T : DeserializeSeed =
        when (val matchVal = this.value) {
            null -> Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.UnitVariant, "newtype variant"))
            else -> {
                val value = matchVal
                seed.deserialize(value)
            }
        }

    public open fun <V> tupleVariant(len: Int, visitor: V): Result<Value, Error> where V : Visitor =
        run {
            val matchVal = this.value
            when {
                matchVal != null && matchVal is Value.Array -> {
                    val (v) = matchVal as Value.Array
                    if (v.isEmpty()) {
                        visitor.visitUnit()
                    } else {
                        visitArrayRef(v, visitor)
                    }
                }
                matchVal != null -> {
                    val other = matchVal
                    Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(other.unexpected(), "tuple variant"))
                }
                else -> Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.UnitVariant, "tuple variant"))
            }
        }

    public open fun <V> structVariant(fields: List<String>, visitor: V): Result<Value, Error> where V : Visitor =
        run {
            val matchVal = this.value
            when {
                matchVal != null && matchVal is Value.Object -> {
                    val (v) = matchVal as Value.Object
                    v.deserializeAny(visitor)
                }
                matchVal != null -> {
                    val other = matchVal
                    Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(other.unexpected(), "struct variant"))
                }
                else -> Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.UnitVariant, "struct variant"))
            }
        }

    public companion object
}

public open class SeqRefDeserializer(
    public var iter: ArrayDeque<Value>,
) : SeqAccess {
    public open fun <T> nextElementSeed(seed: T): Result<Value?, Error> where T : DeserializeSeed =
        when (val matchVal = this.iter.removeFirstOrNull()) {
            null -> Result.Ok<Value?, Error>(null)
            else -> {
                val value = matchVal
                seed.deserialize(value).map({ it })
            }
        }

    public open fun sizeHint(): Int? =
        run {
            val matchVal = run { val n = this.iter.size; Pair(n, n) }
            when {
                matchVal.second != null && matchVal.first == matchVal.second -> {
                    val upper = matchVal.second!!
                    upper
                }
                else -> null
            }
        }

    public companion object {
        public fun new(slice: List<Value>): SeqRefDeserializer = SeqRefDeserializer(iter = ArrayDeque(slice))
    }
}

public open class MapRefDeserializer(
    public var iter: io.github.kotlinmania.serdejson.map.IntoIter,
    public var value: Value?,
) : MapAccess {
    public open fun <T> nextKeySeed(seed: T): Result<Value?, Error> where T : DeserializeSeed =
        when (val matchVal = this.iter.next()) {
            null -> Result.Ok<Value?, Error>(null)
            else -> {
                val key = matchVal.first
                val value = matchVal.second
                this.value = value
                val keyDe = MapKeyDeserializer(key = key)
                seed.deserialize(keyDe).map({ it })
            }
        }

    public open fun <T> nextValueSeed(seed: T): Result<Value, Error> where T : DeserializeSeed =
        when (val matchVal = this.value.also { this.value = null }) {
            null -> Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.custom("value is missing"))
            else -> {
                val value = matchVal
                seed.deserialize(value)
            }
        }

    public open fun sizeHint(): Int? =
        run {
            val matchVal = this.iter.sizeHint()
            when {
                matchVal.second != null && matchVal.first == matchVal.second -> {
                    val upper = matchVal.second!!
                    upper
                }
                else -> null
            }
        }

    public companion object {
        public fun new(map: Map<RustAllocString, Value>): MapRefDeserializer = MapRefDeserializer(iter = map.intoIter(), value = null)
    }
}

public open class MapKeyDeserializer(
    public var key: String,
) : io.github.kotlinmania.serdecore.Deserializer {
    public open fun <V> deserializeAny(visitor: V): Result<Value, Error> where V : Visitor = BorrowedCowStrDeserializer.new(this.key.asStr()).deserializeAny(visitor)

    public open fun <V> deserializeI8(visitor: V): Result<Value, Error> where V : Visitor {
        val de = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.key.asStr())
        when (run {
            val matchVal = de.peek()
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
            else -> { return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0)) }
        }
        val number =
            run {
                val matchVal2 = de.deserializeNumber(visitor)
                when (matchVal2) { is Result.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is Result.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        if (run {
            val matchVal3 = de.peek()
            when (matchVal3) { is Result.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is Result.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        } != null) {
            return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0))
        }
        return Result.Ok<Value, Error>(number)
    }

    public open fun <V> deserializeI16(visitor: V): Result<Value, Error> where V : Visitor {
        val de = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.key.asStr())
        when (run {
            val matchVal = de.peek()
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
            else -> { return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0)) }
        }
        val number =
            run {
                val matchVal2 = de.deserializeNumber(visitor)
                when (matchVal2) { is Result.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is Result.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        if (run {
            val matchVal3 = de.peek()
            when (matchVal3) { is Result.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is Result.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        } != null) {
            return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0))
        }
        return Result.Ok<Value, Error>(number)
    }

    public open fun <V> deserializeI32(visitor: V): Result<Value, Error> where V : Visitor {
        val de = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.key.asStr())
        when (run {
            val matchVal = de.peek()
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
            else -> { return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0)) }
        }
        val number =
            run {
                val matchVal2 = de.deserializeNumber(visitor)
                when (matchVal2) { is Result.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is Result.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        if (run {
            val matchVal3 = de.peek()
            when (matchVal3) { is Result.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is Result.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        } != null) {
            return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0))
        }
        return Result.Ok<Value, Error>(number)
    }

    public open fun <V> deserializeI64(visitor: V): Result<Value, Error> where V : Visitor {
        val de = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.key.asStr())
        when (run {
            val matchVal = de.peek()
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
            else -> { return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0)) }
        }
        val number =
            run {
                val matchVal2 = de.deserializeNumber(visitor)
                when (matchVal2) { is Result.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is Result.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        if (run {
            val matchVal3 = de.peek()
            when (matchVal3) { is Result.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is Result.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        } != null) {
            return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0))
        }
        return Result.Ok<Value, Error>(number)
    }

    public open fun <V> deserializeU8(visitor: V): Result<Value, Error> where V : Visitor {
        val de = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.key.asStr())
        when (run {
            val matchVal = de.peek()
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
            else -> { return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0)) }
        }
        val number =
            run {
                val matchVal2 = de.deserializeNumber(visitor)
                when (matchVal2) { is Result.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is Result.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        if (run {
            val matchVal3 = de.peek()
            when (matchVal3) { is Result.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is Result.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        } != null) {
            return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0))
        }
        return Result.Ok<Value, Error>(number)
    }

    public open fun <V> deserializeU16(visitor: V): Result<Value, Error> where V : Visitor {
        val de = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.key.asStr())
        when (run {
            val matchVal = de.peek()
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
            else -> { return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0)) }
        }
        val number =
            run {
                val matchVal2 = de.deserializeNumber(visitor)
                when (matchVal2) { is Result.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is Result.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        if (run {
            val matchVal3 = de.peek()
            when (matchVal3) { is Result.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is Result.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        } != null) {
            return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0))
        }
        return Result.Ok<Value, Error>(number)
    }

    public open fun <V> deserializeU32(visitor: V): Result<Value, Error> where V : Visitor {
        val de = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.key.asStr())
        when (run {
            val matchVal = de.peek()
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
            else -> { return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0)) }
        }
        val number =
            run {
                val matchVal2 = de.deserializeNumber(visitor)
                when (matchVal2) { is Result.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is Result.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        if (run {
            val matchVal3 = de.peek()
            when (matchVal3) { is Result.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is Result.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        } != null) {
            return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0))
        }
        return Result.Ok<Value, Error>(number)
    }

    public open fun <V> deserializeU64(visitor: V): Result<Value, Error> where V : Visitor {
        val de = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.key.asStr())
        when (run {
            val matchVal = de.peek()
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
            else -> { return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0)) }
        }
        val number =
            run {
                val matchVal2 = de.deserializeNumber(visitor)
                when (matchVal2) { is Result.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is Result.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        if (run {
            val matchVal3 = de.peek()
            when (matchVal3) { is Result.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is Result.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        } != null) {
            return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0))
        }
        return Result.Ok<Value, Error>(number)
    }

    public open fun <V> deserializeF32(visitor: V): Result<Value, Error> where V : Visitor {
        val de = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.key.asStr())
        when (run {
            val matchVal = de.peek()
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
            else -> { return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0)) }
        }
        val number =
            run {
                val matchVal2 = de.deserializeNumber(visitor)
                when (matchVal2) { is Result.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is Result.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        if (run {
            val matchVal3 = de.peek()
            when (matchVal3) { is Result.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is Result.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        } != null) {
            return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0))
        }
        return Result.Ok<Value, Error>(number)
    }

    public open fun <V> deserializeF64(visitor: V): Result<Value, Error> where V : Visitor {
        val de = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.key.asStr())
        when (run {
            val matchVal = de.peek()
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
            else -> { return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0)) }
        }
        val number =
            run {
                val matchVal2 = de.deserializeNumber(visitor)
                when (matchVal2) { is Result.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is Result.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        if (run {
            val matchVal3 = de.peek()
            when (matchVal3) { is Result.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is Result.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        } != null) {
            return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0))
        }
        return Result.Ok<Value, Error>(number)
    }

    public open fun <V> deserializeI128(visitor: V): Result<Value, Error> where V : Visitor {
        val de = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.key.asStr())
        when (run {
            val matchVal = de.peek()
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
            else -> { return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0)) }
        }
        val number =
            run {
                val matchVal2 = de.doDeserializeI128(visitor)
                when (matchVal2) { is Result.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is Result.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        if (run {
            val matchVal3 = de.peek()
            when (matchVal3) { is Result.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is Result.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        } != null) {
            return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0))
        }
        return Result.Ok<Value, Error>(number)
    }

    public open fun <V> deserializeU128(visitor: V): Result<Value, Error> where V : Visitor {
        val de = io.github.kotlinmania.serdejson.de.Deserializer.fromStr(this.key.asStr())
        when (run {
            val matchVal = de.peek()
            when (matchVal) { is Result.Ok -> {
                val value = matchVal.okValue()
                value
            }; is Result.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
            else -> { return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0)) }
        }
        val number =
            run {
                val matchVal2 = de.doDeserializeU128(visitor)
                when (matchVal2) { is Result.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is Result.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        if (run {
            val matchVal3 = de.peek()
            when (matchVal3) { is Result.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is Result.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        } != null) {
            return Result.Err<Value, Error>(Error.syntax(ErrorCode.ExpectedNumericKey, 0, 0))
        }
        return Result.Ok<Value, Error>(number)
    }

    public open fun <V> deserializeBool(visitor: V): Result<Value, Error> where V : Visitor =
        if (this.key == "true") {
            visitor.visitBool(true)
        } else if (this.key == "false") {
            visitor.visitBool(false)
        } else {
            Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Str(this.key), visitor))
        }

    public open fun <V> deserializeOption(visitor: V): Result<Value, Error> where V : Visitor {
        // Map keys cannot be null.
        return visitor.visitSome(this)
    }

    public open fun <V> deserializeNewtypeStruct(name: String, visitor: V): Result<Value, Error> where V : Visitor = visitor.visitNewtypeStruct(this)

    public open fun <V> deserializeEnum(name: String, variants: List<String>, visitor: V): Result<Value, Error> where V : Visitor = this.key.intoDeserializer().deserializeEnum(name, variants, visitor)

    public open fun <V : Visitor> deserializeChar(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeStr(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeString(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeBytes(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeByteBuf(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeUnit(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeUnitStruct(name: String, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeSeq(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeTuple(len: Int, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeTupleStruct(name: String, len: Int, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeMap(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeStruct(name: String, fields: List<String>, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeIdentifier(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeIgnoredAny(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public companion object
}

public open class KeyClassifier : DeserializeSeed, Visitor {
    public open fun <D> deserialize(deserializer: D): Result<KeyClass, Error> where D : io.github.kotlinmania.serdecore.Deserializer = deserializer.deserializeStr(this)

    public open fun expecting(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { formatter.append("a string key"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public open fun <E> visitStr(s: String): Result<KeyClass, E> where E : io.github.kotlinmania.serdecore.de.Error =
        when (s) {
            TOKEN -> Result.Ok<KeyClass, E>(KeyClass.Number)
            else -> Result.Ok<KeyClass, E>(KeyClass.Map(RustAllocString.from(s)))
        }

    public open fun <E> visitString(s: RustAllocString): Result<KeyClass, E> where E : io.github.kotlinmania.serdecore.de.Error =
        when (s.asStr()) {
            TOKEN -> Result.Ok<KeyClass, E>(KeyClass.Number)
            else -> Result.Ok<KeyClass, E>(KeyClass.Map(s))
        }

    public companion object
}

public sealed class KeyClass {
    public data class Map(public var value: RustAllocString) : KeyClass()
    public data object Number : KeyClass()
}

public fun <E> Value.invalidType(exp: Expected): E where E : io.github.kotlinmania.serdecore.de.Error = io.github.kotlinmania.serdecore.de.Error.invalidType(this.unexpected(), exp)

public fun Value.unexpected(): Unexpected =
    when (this) {
        Value.Null -> Unexpected.Unit
        is Value.Bool -> {
            val (b) = this
            Unexpected.Bool(b)
        }
        is Value.Number -> {
            val (n) = this
            n.unexpected()
        }
        is Value.String -> {
            val (s) = this
            Unexpected.Str(s)
        }
        is Value.Array -> Unexpected.Seq
        is Value.Object -> Unexpected.Map
    }

public open class BorrowedCowStrDeserializer(
    public var value: String,
) : Deserializer, EnumAccess {
    public open fun <V> deserializeAny(visitor: V): Result<Value, Error> where V : Visitor =
        when (val matchVal = this.value) {
            is Cow.Borrowed -> {
                val (string) = matchVal
                visitor.visitBorrowedStr(string)
            }
            is Cow.Owned -> {
                val (string1) = matchVal
                visitor.visitString(string1)
            }
        }

    public open fun <V> deserializeEnum(name: String, variants: List<String>, visitor: V): Result<Value, Error> where V : Visitor = visitor.visitEnum(this)

    public open fun <V : Visitor> deserializeBool(visitor: V): Result<Any?, Error> {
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

    public open fun <V : Visitor> deserializeBytes(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeByteBuf(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeOption(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeUnit(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeUnitStruct(name: String, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeNewtypeStruct(name: String, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeSeq(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeTuple(len: Int, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeTupleStruct(name: String, len: Int, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeMap(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeStruct(name: String, fields: List<String>, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeIdentifier(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeIgnoredAny(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <T> variantSeed(seed: T): Result<Pair<Value, UnitOnly>, Error> where T : DeserializeSeed {
        val value1 =
            run {
                val matchVal = seed.deserialize(this)
                when (matchVal) { is Result.Ok -> {
                    val value = matchVal.okValue()
                    value
                }; is Result.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }
        return Result.Ok<Pair<Value, UnitOnly>, Error>(Pair(value1, UnitOnly()))
    }

    public companion object {
        public fun new(value: String): BorrowedCowStrDeserializer = BorrowedCowStrDeserializer(value = value.asStr())
    }
}

public open class UnitOnly : VariantAccess {
    public open fun unitVariant(): Result<Unit, Error> = Result.Ok<Unit, Error>(Unit)

    public open fun <T> newtypeVariantSeed(seed: T): Result<Value, Error> where T : DeserializeSeed = Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.UnitVariant, "newtype variant"))

    public open fun <V> tupleVariant(len: Int, visitor: V): Result<Value, Error> where V : Visitor = Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.UnitVariant, "tuple variant"))

    public open fun <V> structVariant(fields: List<String>, visitor: V): Result<Value, Error> where V : Visitor = Result.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.UnitVariant, "struct variant"))

    public companion object
}
