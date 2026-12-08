// port-lint: source ser.rs
@file:OptIn(ExperimentalUnsignedTypes::class)

package io.github.kotlinmania.serdejson.ser

import io.github.kotlinmania.itoa.Buffer
import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.withCapacity
import io.github.kotlinmania.rustlang.core.I128
import io.github.kotlinmania.rustlang.core.U128
import io.github.kotlinmania.rustlang.core.hint.unreachableUnchecked
import io.github.kotlinmania.rustlang.core.num.FpCategory
import io.github.kotlinmania.rustlang.core.num.f32.classify
import io.github.kotlinmania.rustlang.core.num.f64.classify
import io.github.kotlinmania.rustlang.core.slice.splitAt
import io.github.kotlinmania.rustlang.core.slice.splitFirst
import io.github.kotlinmania.rustlang.core.str.fromUtf8Unchecked
import io.github.kotlinmania.serdecore.ser
import io.github.kotlinmania.serdecore.ser.Impossible
import io.github.kotlinmania.serdecore.ser.Serialize
import io.github.kotlinmania.serdecore.ser.SerializeMap
import io.github.kotlinmania.serdecore.ser.serializeElement
import io.github.kotlinmania.serdejson.error.Error
import io.github.kotlinmania.serdejson.error.ErrorCode
import io.github.kotlinmania.serdejson.error.Result
import io.github.kotlinmania.serdejson.number.TOKEN
import io.github.kotlinmania.serdejson.ser.fmt.Write
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

// Serialize a Rust data structure into JSON data.

/**
 * A structure for serializing Rust values into JSON.
 */
public open class Serializer<W, F>(
    public var writer: W,
    public var formatter: F,
) {
    public companion object {
        /**
         * Creates a new JSON serializer.
         */
        public fun <W> new(writer: W): Serializer<W, CompactFormatter> where W : io.github.kotlinmania.serdejson.io.core.Write = Serializer.withFormatter(writer, CompactFormatter())

        /**
         * Creates a new JSON visitor whose output will be written to the writer
         * specified.
         */
        public fun <W, F> withFormatter(writer: W, formatter: F): Serializer<W, F> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = Serializer(writer = writer, formatter = formatter)
    }
}

/**
 * Creates a new JSON pretty print serializer.
 */
public fun <W> Serializer.Companion.pretty(writer: W): Serializer<W, PrettyFormatter> where W : io.github.kotlinmania.serdejson.io.core.Write = Serializer.withFormatter(writer, PrettyFormatter.new())

/**
 * Unwrap the `Writer` from the `Serializer`.
 */
public fun <W, F> Serializer<W, F>.intoInner(): W where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.writer

public fun <W, F> Serializer<W, F>.serializeBool(value: Boolean): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeBool(this.writer, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeI8(value: Byte): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeI8(this.writer, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeI16(value: Short): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeI16(this.writer, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeI32(value: Int): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeI32(this.writer, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeI64(value: Long): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeI64(this.writer, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeI128(value: I128): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeI128(this.writer, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeU8(value: UByte): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeU8(this.writer, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeU16(value: UShort): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeU16(this.writer, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeU32(value: UInt): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeU32(this.writer, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeU64(value: ULong): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeU64(this.writer, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeU128(value: U128): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeU128(this.writer, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeF32(value: Float): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter =
    when (value.classify()) {
        FpCategory.Nan, FpCategory.Infinite -> this.formatter.writeNull(this.writer).mapErr({ Error.io(it) })
        else -> this.formatter.writeF32(this.writer, value).mapErr({ Error.io(it) })
    }

public fun <W, F> Serializer<W, F>.serializeF64(value: Double): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter =
    when (value.classify()) {
        FpCategory.Nan, FpCategory.Infinite -> this.formatter.writeNull(this.writer).mapErr({ Error.io(it) })
        else -> this.formatter.writeF64(this.writer, value).mapErr({ Error.io(it) })
    }

public fun <W, F> Serializer<W, F>.serializeChar(value: Char): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    // A char encoded as UTF-8 takes 4 bytes at most.
    val buf = MutableList(4) { 0 }
    return this.serializeStr(value.encodeUtf8(buf))
}

public fun <W, F> Serializer<W, F>.serializeStr(value: String): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = formatEscapedStr(this.writer, this.formatter, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeBytes(value: List<UByte>): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeByteArray(this.writer, value).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeUnit(): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.formatter.writeNull(this.writer).mapErr({ Error.io(it) })

public fun <W, F> Serializer<W, F>.serializeUnitStruct(name: String): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.serializeUnit()

public fun <W, F> Serializer<W, F>.serializeUnitVariant(name: String, variantIndex: UInt, variant: String): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.serializeStr(variant)

/**
 * Serialize newtypes without an object wrapper.
 */
public fun <W, F, T> Serializer<W, F>.serializeNewtypeStruct(name: String, value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter, T : Serialize = value.serialize(this)

public fun <W, F, T> Serializer<W, F>.serializeNewtypeVariant(name: String, variantIndex: UInt, variant: String, value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter, T : Serialize {
    run {
        val matchVal = this.formatter.beginObject(this.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.formatter.beginObjectKey(this.writer, true).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    run {
        val matchVal2 = this.serializeStr(variant)
        when (matchVal2) { is RustResult.Ok -> {
            val value3 = matchVal2.okValue()
            value3
        }; is RustResult.Err -> {
            val err2 = matchVal2.errValue()
            return Result.Result.Err(err2)
        } }
    }
    run {
        val matchVal3 = this.formatter.endObjectKey(this.writer).mapErr({ Error.io(it) })
        when (matchVal3) { is RustResult.Ok -> {
            val value4 = matchVal3.okValue()
            value4
        }; is RustResult.Err -> {
            val err3 = matchVal3.errValue()
            return Result.Result.Err(err3)
        } }
    }
    run {
        val matchVal4 = this.formatter.beginObjectValue(this.writer).mapErr({ Error.io(it) })
        when (matchVal4) { is RustResult.Ok -> {
            val value5 = matchVal4.okValue()
            value5
        }; is RustResult.Err -> {
            val err4 = matchVal4.errValue()
            return Result.Result.Err(err4)
        } }
    }
    run {
        val matchVal5 = value.serialize(this)
        when (matchVal5) { is RustResult.Ok -> {
            val value6 = matchVal5.okValue()
            value6
        }; is RustResult.Err -> {
            val err5 = matchVal5.errValue()
            return Result.Result.Err(err5)
        } }
    }
    run {
        val matchVal6 = this.formatter.endObjectValue(this.writer).mapErr({ Error.io(it) })
        when (matchVal6) { is RustResult.Ok -> {
            val value7 = matchVal6.okValue()
            value7
        }; is RustResult.Err -> {
            val err6 = matchVal6.errValue()
            return Result.Result.Err(err6)
        } }
    }
    return this.formatter.endObject(this.writer).mapErr({ Error.io(it) })
}

public fun <W, F> Serializer<W, F>.serializeNone(): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.serializeUnit()

public fun <W, F, T> Serializer<W, F>.serializeSome(value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter, T : Serialize = value.serialize(this)

public fun <W, F> Serializer<W, F>.serializeSeq(len: Int?): Result<Compound<W, F>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.formatter.beginArray(this.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    return if (len == 0) {
        run {
            val matchVal1 = this.formatter.endArray(this.writer).mapErr({ Error.io(it) })
            when (matchVal1) { is RustResult.Ok -> {
                val value1 = matchVal1.okValue()
                value1
            }; is RustResult.Err -> {
                val err1 = matchVal1.errValue()
                return Result.Result.Err(err1)
            } }
        }
        RustResult.Ok(Compound.Map(ser = this, state = State.Empty))
    } else {
        RustResult.Ok(Compound.Map(ser = this, state = State.First))
    }
}

public fun <W, F> Serializer<W, F>.serializeTuple(len: Int): Result<Compound<W, F>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.serializeSeq(len)

public fun <W, F> Serializer<W, F>.serializeTupleStruct(name: String, len: Int): Result<Compound<W, F>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.serializeSeq(len)

public fun <W, F> Serializer<W, F>.serializeTupleVariant(name: String, variantIndex: UInt, variant: String, len: Int): Result<Compound<W, F>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.formatter.beginObject(this.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.formatter.beginObjectKey(this.writer, true).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value1 = matchVal1.okValue()
            value1
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    run {
        val matchVal2 = this.serializeStr(variant)
        when (matchVal2) { is RustResult.Ok -> {
            val value2 = matchVal2.okValue()
            value2
        }; is RustResult.Err -> {
            val err2 = matchVal2.errValue()
            return Result.Result.Err(err2)
        } }
    }
    run {
        val matchVal3 = this.formatter.endObjectKey(this.writer).mapErr({ Error.io(it) })
        when (matchVal3) { is RustResult.Ok -> {
            val value3 = matchVal3.okValue()
            value3
        }; is RustResult.Err -> {
            val err3 = matchVal3.errValue()
            return Result.Result.Err(err3)
        } }
    }
    run {
        val matchVal4 = this.formatter.beginObjectValue(this.writer).mapErr({ Error.io(it) })
        when (matchVal4) { is RustResult.Ok -> {
            val value4 = matchVal4.okValue()
            value4
        }; is RustResult.Err -> {
            val err4 = matchVal4.errValue()
            return Result.Result.Err(err4)
        } }
    }
    return this.serializeSeq(len)
}

public fun <W, F> Serializer<W, F>.serializeMap(len: Int?): Result<Compound<W, F>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.formatter.beginObject(this.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    return if (len == 0) {
        run {
            val matchVal1 = this.formatter.endObject(this.writer).mapErr({ Error.io(it) })
            when (matchVal1) { is RustResult.Ok -> {
                val value1 = matchVal1.okValue()
                value1
            }; is RustResult.Err -> {
                val err1 = matchVal1.errValue()
                return Result.Result.Err(err1)
            } }
        }
        RustResult.Ok(Compound.Map(ser = this, state = State.Empty))
    } else {
        RustResult.Ok(Compound.Map(ser = this, state = State.First))
    }
}

public fun <W, F> Serializer<W, F>.serializeStruct(name: String, len: Int): Result<Compound<W, F>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter =
    when (name) {
        TOKEN -> RustResult.Ok(Compound.Number(ser = this))
        else -> this.serializeMap(len)
    }

public fun <W, F> Serializer<W, F>.serializeStructVariant(name: String, variantIndex: UInt, variant: String, len: Int): Result<Compound<W, F>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.formatter.beginObject(this.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.formatter.beginObjectKey(this.writer, true).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value1 = matchVal1.okValue()
            value1
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    run {
        val matchVal2 = this.serializeStr(variant)
        when (matchVal2) { is RustResult.Ok -> {
            val value2 = matchVal2.okValue()
            value2
        }; is RustResult.Err -> {
            val err2 = matchVal2.errValue()
            return Result.Result.Err(err2)
        } }
    }
    run {
        val matchVal3 = this.formatter.endObjectKey(this.writer).mapErr({ Error.io(it) })
        when (matchVal3) { is RustResult.Ok -> {
            val value3 = matchVal3.okValue()
            value3
        }; is RustResult.Err -> {
            val err3 = matchVal3.errValue()
            return Result.Result.Err(err3)
        } }
    }
    run {
        val matchVal4 = this.formatter.beginObjectValue(this.writer).mapErr({ Error.io(it) })
        when (matchVal4) { is RustResult.Ok -> {
            val value4 = matchVal4.okValue()
            value4
        }; is RustResult.Err -> {
            val err4 = matchVal4.errValue()
            return Result.Result.Err(err4)
        } }
    }
    return this.serializeMap(len)
}

public fun <W, F, T> Serializer<W, F>.collectStr(value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    open class Adapter<W, F>(
        public var writer: W,
        public var formatter: F,
        public var error: Error?,
    )
    fun <W, F> Adapter<W, F>.writeStr(s: String): RustResult<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
        check(this.error == null)
        return run {
            val matchVal = formatEscapedStrContents(this.writer, this.formatter, s)
            when (matchVal) { is RustResult.Ok -> {
                RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit)
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                this.error = err
                RustResult.Err<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(io.github.kotlinmania.rustlang.core.fmt.Error())
            } }
        }
    }
    run {
        val matchVal = this.formatter.beginString(this.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    val adapter = Adapter(writer = this.writer, formatter = this.formatter, error = null)
    run {
        val matchVal1 = adapter.append("$value")
        when {
            matchVal1 is RustResult.Ok -> check(adapter.error == null)
            matchVal1 is RustResult.Err && matchVal1.errValue() == io.github.kotlinmania.rustlang.core.fmt.Error() -> {
                return RustResult.Err<Unit, Error>(Error.io((adapter.error ?: error("there should be an error"))))
            }
            else -> error("unreachable")
        }
    }
    return this.formatter.endString(this.writer).mapErr({ Error.io(it) })
}

// Not public API. Should be pub(crate).
public sealed class State {
    public data object Empty : State()
    public data object First : State()
    public data object Rest : State()

    public fun rustEquals(other: State): Boolean = this == other

    private fun kmDiscriminant(): Int =
        when (this) {
        Empty -> 0
        First -> 1
        Rest -> 2
        }

    public fun toByte(): Byte = kmDiscriminant().toByte()

    public fun toUByte(): UByte = kmDiscriminant().toUByte()

    public fun toShort(): Short = kmDiscriminant().toShort()

    public fun toUShort(): UShort = kmDiscriminant().toUShort()

    public fun toInt(): Int = kmDiscriminant()

    public fun toUInt(): UInt = kmDiscriminant().toUInt()

    public fun toLong(): Long = kmDiscriminant().toLong()

    public fun toULong(): ULong = kmDiscriminant().toULong()
}

// Not public API. Should be pub(crate).
public sealed class Compound<W, F> {
    public data class Map<W, F>(public var ser: Serializer<W, F>, public var state: State) : Compound<W, F>()
    public data class Number<W, F>(public var ser: Serializer<W, F>) : Compound<W, F>()
}

public fun <W, F, T> Compound<W, F>.serializeElement(value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter, T : Serialize {
    return when (this) {
        is Compound.Map -> {
            val ser = this.ser
            var state = this.state
            run {
                val matchVal = ser.formatter.beginArrayValue(ser.writer, state == State.First).mapErr({ Error.io(it) })
                when (matchVal) { is RustResult.Ok -> {
                    val value1 = matchVal.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }
            state = State.Rest
            run {
                val matchVal1 = value.serialize(ser)
                when (matchVal1) { is RustResult.Ok -> {
                    val value2 = matchVal1.okValue()
                    value2
                }; is RustResult.Err -> {
                    val err1 = matchVal1.errValue()
                    return Result.Result.Err(err1)
                } }
            }
            ser.formatter.endArrayValue(ser.writer).mapErr({ Error.io(it) })
        }
        is Compound.Number -> kotlin.error("unreachable")
    }
}

public fun <W, F> Compound<W, F>.end(): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter =
    when (this) {
        is Compound.Map -> {
            val ser = this.ser
            val state = this.state
            when (state) {
                State.Empty -> RustResult.Ok<Unit, Error>(Unit)
                else -> ser.formatter.endArray(ser.writer).mapErr({ Error.io(it) })
            }
        }
        is Compound.Number -> kotlin.error("unreachable")
    }

public fun <W, F, T> Compound<W, F>.serializeField(value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter, T : Serialize = this.serializeElement(value)

public fun <W, F, T> Compound<W, F>.serializeKey(key: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter, T : Serialize {
    return when (this) {
        is Compound.Map -> {
            val ser = this.ser
            var state = this.state
            run {
                val matchVal = ser.formatter.beginObjectKey(ser.writer, state == State.First).mapErr({ Error.io(it) })
                when (matchVal) { is RustResult.Ok -> {
                    val value = matchVal.okValue()
                    value
                }; is RustResult.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }
            state = State.Rest
            run {
                val matchVal1 = key.serialize(MapKeySerializer(ser = ser))
                when (matchVal1) { is RustResult.Ok -> {
                    val value1 = matchVal1.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err1 = matchVal1.errValue()
                    return Result.Result.Err(err1)
                } }
            }
            ser.formatter.endObjectKey(ser.writer).mapErr({ Error.io(it) })
        }
        is Compound.Number -> kotlin.error("unreachable")
    }
}

public fun <W, F, T> Compound<W, F>.serializeValue(value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter, T : Serialize {
    return when (this) {
        is Compound.Map -> {
            val ser = this.ser
            run {
                val matchVal = ser.formatter.beginObjectValue(ser.writer).mapErr({ Error.io(it) })
                when (matchVal) { is RustResult.Ok -> {
                    val value1 = matchVal.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }
            run {
                val matchVal1 = value.serialize(ser)
                when (matchVal1) { is RustResult.Ok -> {
                    val value2 = matchVal1.okValue()
                    value2
                }; is RustResult.Err -> {
                    val err1 = matchVal1.errValue()
                    return Result.Result.Err(err1)
                } }
            }
            ser.formatter.endObjectValue(ser.writer).mapErr({ Error.io(it) })
        }
        is Compound.Number -> kotlin.error("unreachable")
    }
}

public fun <W, F, T> Compound<W, F>.serializeField(key: String, value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter, T : Serialize =
    when (this) {
        is Compound.Map -> SerializeMap.serializeEntry(this, key, value)
        is Compound.Number -> {
            val ser = this.ser
            if (key == TOKEN) {
                value.serialize(NumberStrEmitter(ser))
            } else {
                RustResult.Err<Unit, Error>(invalidNumber())
            }
        }
    }

public open class MapKeySerializer<W, F>(
    public var ser: Serializer<W, F>,
) {
    public companion object
}

internal fun invalidNumber(): Error = Error.syntax(ErrorCode.InvalidNumber, 0, 0)

internal fun keyMustBeAString(): Error = Error.syntax(ErrorCode.KeyMustBeAString, 0, 0)

internal fun floatKeyMustBeFinite(): Error = Error.syntax(ErrorCode.FloatKeyMustBeFinite, 0, 0)

public fun <W, F> MapKeySerializer<W, F>.serializeStr(value: String): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.ser.serializeStr(value)

public fun <W, F> MapKeySerializer<W, F>.serializeUnitVariant(name: String, variantIndex: UInt, variant: String): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.ser.serializeStr(variant)

public fun <W, F, T> MapKeySerializer<W, F>.serializeNewtypeStruct(name: String, value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter, T : Serialize = value.serialize(this)

public fun <W, F> MapKeySerializer<W, F>.serializeBool(value: Boolean): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeBool(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeI8(value: Byte): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeI8(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeI16(value: Short): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeI16(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeI32(value: Int): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeI32(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeI64(value: Long): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeI64(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeI128(value: I128): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeI128(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeU8(value: UByte): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeU8(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeU16(value: UShort): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeU16(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeU32(value: UInt): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeU32(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeU64(value: ULong): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeU64(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeU128(value: U128): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeU128(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeF32(value: Float): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    if (!value.isFinite()) {
        return RustResult.Err<Unit, Error>(floatKeyMustBeFinite())
    }
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeF32(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeF64(value: Double): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    if (!value.isFinite()) {
        return RustResult.Err<Unit, Error>(floatKeyMustBeFinite())
    }
    run {
        val matchVal = this.ser.formatter.beginString(this.ser.writer).mapErr({ Error.io(it) })
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = this.ser.formatter.writeF64(this.ser.writer, value).mapErr({ Error.io(it) })
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return this.ser.formatter.endString(this.ser.writer).mapErr({ Error.io(it) })
}

public fun <W, F> MapKeySerializer<W, F>.serializeChar(value: Char): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.ser.serializeStr(value.encodeUtf8(MutableList(4) { 0u.toUByte() }))

public fun <W, F> MapKeySerializer<W, F>.serializeBytes(value: List<UByte>): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = RustResult.Err<Unit, Error>(keyMustBeAString())

public fun <W, F> MapKeySerializer<W, F>.serializeUnit(): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = RustResult.Err<Unit, Error>(keyMustBeAString())

public fun <W, F> MapKeySerializer<W, F>.serializeUnitStruct(name: String): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = RustResult.Err<Unit, Error>(keyMustBeAString())

public fun <W, F, T> MapKeySerializer<W, F>.serializeNewtypeVariant(name: String, variantIndex: UInt, variant: String, value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter, T : Serialize = RustResult.Err<Unit, Error>(keyMustBeAString())

public fun <W, F> MapKeySerializer<W, F>.serializeNone(): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = RustResult.Err<Unit, Error>(keyMustBeAString())

public fun <W, F, T> MapKeySerializer<W, F>.serializeSome(value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter, T : Serialize = value.serialize(this)

public fun <W, F> MapKeySerializer<W, F>.serializeSeq(len: Int?): Result<Impossible<Unit, Error>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = RustResult.Err<Impossible<Unit, Error>, Error>(keyMustBeAString())

public fun <W, F> MapKeySerializer<W, F>.serializeTuple(len: Int): Result<Impossible<Unit, Error>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = RustResult.Err<Impossible<Unit, Error>, Error>(keyMustBeAString())

public fun <W, F> MapKeySerializer<W, F>.serializeTupleStruct(name: String, len: Int): Result<Impossible<Unit, Error>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = RustResult.Err<Impossible<Unit, Error>, Error>(keyMustBeAString())

public fun <W, F> MapKeySerializer<W, F>.serializeTupleVariant(name: String, variantIndex: UInt, variant: String, len: Int): Result<Impossible<Unit, Error>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = RustResult.Err<Impossible<Unit, Error>, Error>(keyMustBeAString())

public fun <W, F> MapKeySerializer<W, F>.serializeMap(len: Int?): Result<Impossible<Unit, Error>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = RustResult.Err<Impossible<Unit, Error>, Error>(keyMustBeAString())

public fun <W, F> MapKeySerializer<W, F>.serializeStruct(name: String, len: Int): Result<Impossible<Unit, Error>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = RustResult.Err<Impossible<Unit, Error>, Error>(keyMustBeAString())

public fun <W, F> MapKeySerializer<W, F>.serializeStructVariant(name: String, variantIndex: UInt, variant: String, len: Int): Result<Impossible<Unit, Error>> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = RustResult.Err<Impossible<Unit, Error>, Error>(keyMustBeAString())

public fun <W, F, T> MapKeySerializer<W, F>.collectStr(value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter = this.ser.collectStr(value)

public open class NumberStrEmitter<W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter> internal constructor(
    valueCtorArg: Serializer<W, F>,
) : io.github.kotlinmania.serdecore.ser.Serializer {
    public var value: Serializer<W, F> = valueCtorArg
        internal set

    public var field0: Serializer<W, F>
        get() = value
        set(v) {
            value = v
        }

    public open fun serializeBool(v: Boolean): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeI8(v: Byte): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeI16(v: Short): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeI32(v: Int): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeI64(v: Long): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeI128(v: I128): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeU8(v: UByte): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeU16(v: UShort): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeU32(v: UInt): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeU64(v: ULong): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeU128(v: U128): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeF32(v: Float): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeF64(v: Double): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeChar(v: Char): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeStr(value: String): Result<Unit> {
        val serializer = this.value
        return serializer.formatter.writeNumberStr(serializer.writer, value).mapErr({ Error.io(it) })
    }

    public open fun serializeBytes(value: List<UByte>): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeNone(): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun <T> serializeSome(value: T): Result<Unit> where T : Serialize = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeUnit(): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeUnitStruct(name: String): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeUnitVariant(name: String, variantIndex: UInt, variant: String): Result<Unit> = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun <T> serializeNewtypeStruct(name: String, value: T): Result<Unit> where T : Serialize = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun <T> serializeNewtypeVariant(name: String, variantIndex: UInt, variant: String, value: T): Result<Unit> where T : Serialize = RustResult.Err<Unit, Error>(invalidNumber())

    public open fun serializeSeq(len: Int?): Result<Impossible<Unit, Error>> = RustResult.Err<Impossible<Unit, Error>, Error>(invalidNumber())

    public open fun serializeTuple(len: Int): Result<Impossible<Unit, Error>> = RustResult.Err<Impossible<Unit, Error>, Error>(invalidNumber())

    public open fun serializeTupleStruct(name: String, len: Int): Result<Impossible<Unit, Error>> = RustResult.Err<Impossible<Unit, Error>, Error>(invalidNumber())

    public open fun serializeTupleVariant(name: String, variantIndex: UInt, variant: String, len: Int): Result<Impossible<Unit, Error>> = RustResult.Err<Impossible<Unit, Error>, Error>(invalidNumber())

    public open fun serializeMap(len: Int?): Result<Impossible<Unit, Error>> = RustResult.Err<Impossible<Unit, Error>, Error>(invalidNumber())

    public open fun serializeStruct(name: String, len: Int): Result<Impossible<Unit, Error>> = RustResult.Err<Impossible<Unit, Error>, Error>(invalidNumber())

    public open fun serializeStructVariant(name: String, variantIndex: UInt, variant: String, len: Int): Result<Impossible<Unit, Error>> = RustResult.Err<Impossible<Unit, Error>, Error>(invalidNumber())

    public companion object {
        public operator fun <W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter> invoke(
            value: Serializer<W, F>,
        ): NumberStrEmitter<W, F> = NumberStrEmitter<W, F>(
            valueCtorArg = value,
        )
    }
}

/**
 * Represents a character escape code in a type-safe manner.
 */
public sealed class CharEscape {
    /**
     * An escaped quote `"`
     */
    public data object Quote : CharEscape()
    /**
     * An escaped reverse solidus `\`
     */
    public data object ReverseSolidus : CharEscape()
    /**
     * An escaped solidus `/`
     */
    public data object Solidus : CharEscape()
    /**
     * An escaped backspace character (usually escaped as `\b`)
     */
    public data object Backspace : CharEscape()
    /**
     * An escaped form feed character (usually escaped as `\f`)
     */
    public data object FormFeed : CharEscape()
    /**
     * An escaped line feed character (usually escaped as `\n`)
     */
    public data object LineFeed : CharEscape()
    /**
     * An escaped carriage return character (usually escaped as `\r`)
     */
    public data object CarriageReturn : CharEscape()
    /**
     * An escaped tab character (usually escaped as `\t`)
     */
    public data object Tab : CharEscape()
    /**
     * An escaped ASCII plane control character (usually escaped as
     * `\u00XX` where `XX` are two hex characters)
     */
    public data class AsciiControl(public var value: UByte) : CharEscape()
}

/**
 * This trait abstracts away serializing the JSON control characters, which allows the user to
 * optionally pretty print the JSON output.
 */
public interface Formatter {
    /**
     * Writes a `null` value to the specified writer.
     */
    public fun <W> writeNull(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = writer.writeAll("null".encodeToByteArray().map { it.toUByte() })

    /**
     * Writes a `true` or `false` value to the specified writer.
     */
    public fun <W> writeBool(writer: W, value: Boolean): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val s =
            if (value) {
                (("true".encodeToByteArray() as Any?) as List<UByte>)
            } else {
                (("false".encodeToByteArray() as Any?) as List<UByte>)
            }
        return writer.writeAll(s)
    }

    /**
     * Writes an integer value like `- 123` to the specified writer.
     */
    public fun <W> writeI8(writer: W, value: Byte): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val buffer = Buffer.new()
        val s = buffer.format(value)
        return writer.writeAll(s.encodeToByteArray().map { it.toUByte() })
    }

    /**
     * Writes an integer value like `- 123` to the specified writer.
     */
    public fun <W> writeI16(writer: W, value: Short): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val buffer = Buffer.new()
        val s = buffer.format(value)
        return writer.writeAll(s.encodeToByteArray().map { it.toUByte() })
    }

    /**
     * Writes an integer value like `- 123` to the specified writer.
     */
    public fun <W> writeI32(writer: W, value: Int): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val buffer = Buffer.new()
        val s = buffer.format(value)
        return writer.writeAll(s.encodeToByteArray().map { it.toUByte() })
    }

    /**
     * Writes an integer value like `- 123` to the specified writer.
     */
    public fun <W> writeI64(writer: W, value: Long): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val buffer = Buffer.new()
        val s = buffer.format(value)
        return writer.writeAll(s.encodeToByteArray().map { it.toUByte() })
    }

    /**
     * Writes an integer value like `- 123` to the specified writer.
     */
    public fun <W> writeI128(writer: W, value: I128): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val buffer = Buffer.new()
        val s = buffer.format(value)
        return writer.writeAll(s.encodeToByteArray().map { it.toUByte() })
    }

    /**
     * Writes an integer value like `123` to the specified writer.
     */
    public fun <W> writeU8(writer: W, value: UByte): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val buffer = Buffer.new()
        val s = buffer.format(value)
        return writer.writeAll(s.encodeToByteArray().map { it.toUByte() })
    }

    /**
     * Writes an integer value like `123` to the specified writer.
     */
    public fun <W> writeU16(writer: W, value: UShort): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val buffer = Buffer.new()
        val s = buffer.format(value)
        return writer.writeAll(s.encodeToByteArray().map { it.toUByte() })
    }

    /**
     * Writes an integer value like `123` to the specified writer.
     */
    public fun <W> writeU32(writer: W, value: UInt): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val buffer = Buffer.new()
        val s = buffer.format(value)
        return writer.writeAll(s.encodeToByteArray().map { it.toUByte() })
    }

    /**
     * Writes an integer value like `123` to the specified writer.
     */
    public fun <W> writeU64(writer: W, value: ULong): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val buffer = Buffer.new()
        val s = buffer.format(value)
        return writer.writeAll(s.encodeToByteArray().map { it.toUByte() })
    }

    /**
     * Writes an integer value like `123` to the specified writer.
     */
    public fun <W> writeU128(writer: W, value: U128): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val buffer = Buffer.new()
        val s = buffer.format(value)
        return writer.writeAll(s.encodeToByteArray().map { it.toUByte() })
    }

    /**
     * Writes a floating point value like `- 31.26e+12` to the specified writer.
     *
     * # Special cases
     *
     * This function **does not** check for NaN or infinity. If the input
     * number is not a finite float, the printed representation will be some
     * correctly formatted but unspecified numerical value.
     *
     * Please check [isFinite] yourself before calling this function, or
     * check [isNan] and [isInfinite] and handle those cases yourself
     * with a different `Formatter` method.
     *
     * [isFinite]: f32.isFinite
     * [isNan]: f32.isNan
     * [isInfinite]: f32.isInfinite
     */
    public fun <W> writeF32(writer: W, value: Float): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val buffer = io.github.kotlinmania.zmij.Buffer.new()
        val s = buffer.formatFinite(value)
        return writer.writeAll(s.encodeToByteArray().map { it.toUByte() })
    }

    /**
     * Writes a floating point value like `- 31.26e+12` to the specified writer.
     *
     * # Special cases
     *
     * This function **does not** check for NaN or infinity. If the input
     * number is not a finite float, the printed representation will be some
     * correctly formatted but unspecified numerical value.
     *
     * Please check [isFinite] yourself before calling this function, or
     * check [isNan] and [isInfinite] and handle those cases yourself
     * with a different `Formatter` method.
     *
     * [isFinite]: f64.isFinite
     * [isNan]: f64.isNan
     * [isInfinite]: f64.isInfinite
     */
    public fun <W> writeF64(writer: W, value: Double): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val buffer = io.github.kotlinmania.zmij.Buffer.new()
        val s = buffer.formatFinite(value)
        return writer.writeAll(s.encodeToByteArray().map { it.toUByte() })
    }

    /**
     * Writes a number that has already been rendered to a string.
     */
    public fun <W> writeNumberStr(writer: W, value: String): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = writer.writeAll(value.encodeToByteArray().map { it.toUByte() })

    /**
     * Called before each series of `writeStringFragment` and
     * `writeCharEscape`.  Writes a `"` to the specified writer.
     */
    public fun <W> beginString(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = writer.writeAll("\"".encodeToByteArray().map { it.toUByte() })

    /**
     * Called after each series of `writeStringFragment` and
     * `writeCharEscape`.  Writes a `"` to the specified writer.
     */
    public fun <W> endString(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = writer.writeAll("\"".encodeToByteArray().map { it.toUByte() })

    /**
     * Writes a string fragment that doesn't need any escaping to the
     * specified writer.
     */
    public fun <W> writeStringFragment(writer: W, fragment: String): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = writer.writeAll(fragment.encodeToByteArray().map { it.toUByte() })

    /**
     * Writes a character escape code to the specified writer.
     */
    public fun <W> writeCharEscape(writer: W, charEscape: CharEscape): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        val escapeChar =
            when (charEscape) {
                CharEscape.Quote -> 34u.toUByte()
                CharEscape.ReverseSolidus -> 92u.toUByte()
                CharEscape.Solidus -> 47u.toUByte()
                CharEscape.Backspace -> 98u.toUByte()
                CharEscape.FormFeed -> 102u.toUByte()
                CharEscape.LineFeed -> 110u.toUByte()
                CharEscape.CarriageReturn -> 114u.toUByte()
                CharEscape.Tab -> 116u.toUByte()
                is CharEscape.AsciiControl -> 117u.toUByte()
            }
        return when (charEscape) {
            is CharEscape.AsciiControl -> {
                val (byte) = charEscape
                var HEX_DIGITS: UByteArray = "0123456789abcdef".encodeToByteArray().toUByteArray()
                val bytes = ubyteArrayOf(92u.toUByte(), escapeChar, 48u.toUByte(), 48u.toUByte(), HEX_DIGITS[((byte.toUInt() shr 4).toUByte()).toInt()], HEX_DIGITS[(byte and 0xFu.toUByte()).toInt()])
                writer.writeAll(bytes.asList())
            }
            else -> writer.writeAll(listOf(92u.toUByte(), escapeChar.toUByte()))
        }
    }

    /**
     * Writes the representation of a byte array. Formatters can choose whether
     * to represent bytes as a JSON array of integers (the default), or some
     * JSON string encoding like hex or base64.
     */
    public fun <W> writeByteArray(writer: W, value: List<UByte>): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        run {
            val matchVal = this.beginArray(writer)
            when (matchVal) { is RustResult.Ok -> {
                val value1 = matchVal.okValue()
                value1
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
        var first = true
        for (byte in value) {
            run {
                val matchVal1 = this.beginArrayValue(writer, first)
                when (matchVal1) { is RustResult.Ok -> {
                    val value2 = matchVal1.okValue()
                    value2
                }; is RustResult.Err -> {
                    val err1 = matchVal1.errValue()
                    return Result.Result.Err(err1)
                } }
            }
            run {
                val matchVal2 = this.writeU8(writer, byte)
                when (matchVal2) { is RustResult.Ok -> {
                    val value3 = matchVal2.okValue()
                    value3
                }; is RustResult.Err -> {
                    val err2 = matchVal2.errValue()
                    return Result.Result.Err(err2)
                } }
            }
            run {
                val matchVal3 = this.endArrayValue(writer)
                when (matchVal3) { is RustResult.Ok -> {
                    val value4 = matchVal3.okValue()
                    value4
                }; is RustResult.Err -> {
                    val err3 = matchVal3.errValue()
                    return Result.Result.Err(err3)
                } }
            }
            first = false
        }
        return this.endArray(writer)
    }

    /**
     * Called before every array.  Writes a `[` to the specified
     * writer.
     */
    public fun <W> beginArray(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = writer.writeAll("[".encodeToByteArray().map { it.toUByte() })

    /**
     * Called after every array.  Writes a `]` to the specified
     * writer.
     */
    public fun <W> endArray(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = writer.writeAll("]".encodeToByteArray().map { it.toUByte() })

    /**
     * Called before every array value.  Writes a `,` if needed to
     * the specified writer.
     */
    public fun <W> beginArrayValue(writer: W, first: Boolean): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write =
        if (first) {
            RustResult.Ok<Unit, Error>(Unit)
        } else {
            writer.writeAll(",".encodeToByteArray().map { it.toUByte() })
        }

    /**
     * Called after every array value.
     */
    public fun <W> endArrayValue(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = RustResult.Ok<Unit, Error>(Unit)

    /**
     * Called before every object.  Writes a `(` to the specified
     * writer.
     */
    public fun <W> beginObject(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = writer.writeAll("{".encodeToByteArray().map { it.toUByte() })

    /**
     * Called after every object.  Writes a `)` to the specified
     * writer.
     */
    public fun <W> endObject(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = writer.writeAll("}".encodeToByteArray().map { it.toUByte() })

    /**
     * Called before every object key.
     */
    public fun <W> beginObjectKey(writer: W, first: Boolean): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write =
        if (first) {
            RustResult.Ok<Unit, Error>(Unit)
        } else {
            writer.writeAll(",".encodeToByteArray().map { it.toUByte() })
        }

    /**
     * Called after every object key.  A `:` should be written to the
     * specified writer by either this method or
     * `beginObjectValue`.
     */
    public fun <W> endObjectKey(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = RustResult.Ok<Unit, Error>(Unit)

    /**
     * Called before every object value.  A `:` should be written to
     * the specified writer by either this method or
     * `endObjectKey`.
     */
    public fun <W> beginObjectValue(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = writer.writeAll(":".encodeToByteArray().map { it.toUByte() })

    /**
     * Called after every object value.
     */
    public fun <W> endObjectValue(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = RustResult.Ok<Unit, Error>(Unit)

    /**
     * Writes a raw JSON fragment that doesn't need any escaping to the
     * specified writer.
     */
    public fun <W> writeRawFragment(writer: W, fragment: String): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = writer.writeAll(fragment.encodeToByteArray().map { it.toUByte() })
}

/**
 * This structure compacts a JSON value with no extra whitespace.
 */
public open class CompactFormatter : Formatter {
    public open fun clone(): CompactFormatter = CompactFormatter()

    public companion object {
        public fun default(): CompactFormatter = CompactFormatter()
    }
}

/**
 * This structure pretty prints a JSON value to make it human readable.
 */
public open class PrettyFormatter(
    public var currentIndent: Int,
    public var hasValue: Boolean,
    public var indent: List<UByte>,
) : Formatter {
    public open fun clone(): PrettyFormatter = PrettyFormatter(currentIndent, hasValue, indent)

    public override fun <W> beginArray(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        this.currentIndent += 1
        this.hasValue = false
        return writer.writeAll("[".encodeToByteArray().map { it.toUByte() })
    }

    public override fun <W> endArray(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        this.currentIndent -= 1
        if (this.hasValue) {
            run {
                val matchVal = writer.writeAll("\n".encodeToByteArray().map { it.toUByte() })
                when (matchVal) { is RustResult.Ok -> {
                    val value = matchVal.okValue()
                    value
                }; is RustResult.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }
            run {
                val matchVal1 = indent(writer, this.currentIndent, this.indent)
                when (matchVal1) { is RustResult.Ok -> {
                    val value1 = matchVal1.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err1 = matchVal1.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        }
        return writer.writeAll("]".encodeToByteArray().map { it.toUByte() })
    }

    public override fun <W> beginArrayValue(writer: W, first: Boolean): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        run {
            val matchVal = writer.writeAll(if (first) {
            "\n".encodeToByteArray().map { it.toUByte() }
        } else {
            ",\n".encodeToByteArray().map { it.toUByte() }
        })
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
        return indent(writer, this.currentIndent, this.indent)
    }

    public override fun <W> endArrayValue(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        this.hasValue = true
        return RustResult.Ok<Unit, Error>(Unit)
    }

    public override fun <W> beginObject(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        this.currentIndent += 1
        this.hasValue = false
        return writer.writeAll("{".encodeToByteArray().map { it.toUByte() })
    }

    public override fun <W> endObject(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        this.currentIndent -= 1
        if (this.hasValue) {
            run {
                val matchVal = writer.writeAll("\n".encodeToByteArray().map { it.toUByte() })
                when (matchVal) { is RustResult.Ok -> {
                    val value = matchVal.okValue()
                    value
                }; is RustResult.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }
            run {
                val matchVal1 = indent(writer, this.currentIndent, this.indent)
                when (matchVal1) { is RustResult.Ok -> {
                    val value1 = matchVal1.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err1 = matchVal1.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        }
        return writer.writeAll("}".encodeToByteArray().map { it.toUByte() })
    }

    public override fun <W> beginObjectKey(writer: W, first: Boolean): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        run {
            val matchVal = writer.writeAll(if (first) {
            "\n".encodeToByteArray().map { it.toUByte() }
        } else {
            ",\n".encodeToByteArray().map { it.toUByte() }
        })
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
        return indent(writer, this.currentIndent, this.indent)
    }

    public override fun <W> beginObjectValue(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write = writer.writeAll(": ".encodeToByteArray().map { it.toUByte() })

    public override fun <W> endObjectValue(writer: W): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
        this.hasValue = true
        return RustResult.Ok<Unit, Error>(Unit)
    }

    public companion object {
        /**
         * Construct a pretty printer formatter that defaults to using two spaces for indentation.
         */
        public fun new(): PrettyFormatter = PrettyFormatter.withIndent("  ".encodeToByteArray().map { it.toUByte() })

        /**
         * Construct a pretty printer formatter that uses the `indent` string for indentation.
         */
        public fun withIndent(indent: List<UByte>): PrettyFormatter = PrettyFormatter(currentIndent = 0, hasValue = false, indent = indent)

        public fun default(): PrettyFormatter = PrettyFormatter.new()
    }
}

internal fun <W, F> formatEscapedStr(writer: W, formatter: F, value: String): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    run {
        val matchVal = formatter.beginString(writer)
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    run {
        val matchVal1 = formatEscapedStrContents(writer, formatter, value)
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return formatter.endString(writer)
}

internal fun <W, F> formatEscapedStrContents(writer: W, formatter: F, value: String): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, F : Formatter {
    var bytes = value.encodeToByteArray().map { it.toUByte() }
    var i = 0
    while (i < bytes.size) {
        val (stringRun, rest) = bytes.splitAt(i)
        val (byte, rest1) = rest.splitFirst()!!
        val escape = ESCAPE[byte.toInt()]
        i += 1
        if (escape == 0u.toUByte()) {
            continue
        }
        bytes = rest1
        i = 0
        // Safety: stringRun is a valid utf8 string, since we only split on ascii sequences
        val stringRun1 = fromUtf8Unchecked(stringRun)
        if (!stringRun1.isEmpty()) {
            run {
                val matchVal = formatter.writeStringFragment(writer, stringRun1)
                when (matchVal) { is RustResult.Ok -> {
                    val value1 = matchVal.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }
        }
        val charEscape =
            when (escape) {
                BB -> CharEscape.Backspace
                TT -> CharEscape.Tab
                NN -> CharEscape.LineFeed
                FF -> CharEscape.FormFeed
                RR -> CharEscape.CarriageReturn
                QU -> CharEscape.Quote
                BS -> CharEscape.ReverseSolidus
                UU -> CharEscape.AsciiControl(byte)
                // Safety: the escape table does not contain any other type of character.
                else -> unreachableUnchecked()
            }
        run {
            val matchVal1 = formatter.writeCharEscape(writer, charEscape)
            when (matchVal1) { is RustResult.Ok -> {
                val value2 = matchVal1.okValue()
                value2
            }; is RustResult.Err -> {
                val err1 = matchVal1.errValue()
                return Result.Result.Err(err1)
            } }
        }
    }
    // Safety: bytes is a valid utf8 string, since we only split on ascii sequences
    val stringRun2 = fromUtf8Unchecked(bytes)
    if (stringRun2.isEmpty()) {
        return RustResult.Ok<Unit, Error>(Unit)
    }
    return formatter.writeStringFragment(writer, stringRun2)
}

public val BB: UByte = 98u.toUByte()

// \x08
public val TT: UByte = 116u.toUByte()

// \x09
public val NN: UByte = 110u.toUByte()

// \x0A
public val FF: UByte = 102u.toUByte()

// \x0C
public val RR: UByte = 114u.toUByte()

// \x0D
public val QU: UByte = 34u.toUByte()

// \x22
public val BS: UByte = 92u.toUByte()

// \x5C
public val UU: UByte = 117u.toUByte()

// \x00...\x1F except the ones above
public val UNUSED_CONST: UByte = 0u.toUByte()

// Lookup table of escape sequences. A value of b'x' at index i means that byte
// i is escaped as "\x" in JSON. A value of 0 means that byte i is not escaped.
public var ESCAPE: UByteArray = ubyteArrayOf(UU, UU, UU, UU, UU, UU, UU, UU, BB, TT, NN, UU, FF, RR, UU, UU, UU, UU, UU, UU, UU, UU, UU, UU, UU, UU, UU, UU, UU, UU, UU, UU, UNUSED_CONST, UNUSED_CONST, QU, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, BS, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST, UNUSED_CONST)

/**
 * Serialize the given data structure as JSON into the I/O stream.
 *
 * Serialization guarantees it only feeds valid UTF-8 sequences to the writer.
 *
 * # Errors
 *
 * Serialization can fail if `T`s implementation of `Serialize` decides to
 * fail, or if `T` contains a map with non-string keys.
 */
public fun <W, T> toWriter(writer: W, value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, T : Serialize {
    val ser = Serializer.new(writer)
    return value.serialize(ser)
}

/**
 * Serialize the given data structure as pretty-printed JSON into the I/O
 * stream.
 *
 * Serialization guarantees it only feeds valid UTF-8 sequences to the writer.
 *
 * # Errors
 *
 * Serialization can fail if `T`s implementation of `Serialize` decides to
 * fail, or if `T` contains a map with non-string keys.
 */
public fun <W, T> toWriterPretty(writer: W, value: T): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write, T : Serialize {
    val ser = Serializer.pretty(writer)
    return value.serialize(ser)
}

/**
 * Serialize the given data structure as a JSON byte vector.
 *
 * # Errors
 *
 * Serialization can fail if `T`s implementation of `Serialize` decides to
 * fail, or if `T` contains a map with non-string keys.
 */
public fun <T> toVec(value: T): Result<Vec<UByte, Global>> where T : Serialize {
    val writer = Vec.withCapacity<UByte>(128)
    run {
        val matchVal = toWriter(writer, value)
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    return RustResult.Ok<Vec<UByte, Global>, Error>(writer)
}

/**
 * Serialize the given data structure as a pretty-printed JSON byte vector.
 *
 * # Errors
 *
 * Serialization can fail if `T`s implementation of `Serialize` decides to
 * fail, or if `T` contains a map with non-string keys.
 */
public fun <T> toVecPretty(value: T): Result<Vec<UByte, Global>> where T : Serialize {
    val writer = Vec.withCapacity<UByte>(128)
    run {
        val matchVal = toWriterPretty(writer, value)
        when (matchVal) { is RustResult.Ok -> {
            val value1 = matchVal.okValue()
            value1
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    return RustResult.Ok<Vec<UByte, Global>, Error>(writer)
}

/**
 * Serialize the given data structure as a String of JSON.
 *
 * # Errors
 *
 * Serialization can fail if `T`s implementation of `Serialize` decides to
 * fail, or if `T` contains a map with non-string keys.
 */
public fun <T> toString(value: T): Result<RustAllocString> where T : Serialize {
    val vec =
        run {
            val matchVal = toVec(value)
            when (matchVal) { is RustResult.Ok -> {
                val value1 = matchVal.okValue()
                value1
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    val string = RustAllocString.fromUtf8Unchecked(vec)
    return RustResult.Ok<RustAllocString, Error>(string)
}

/**
 * Serialize the given data structure as a pretty-printed String of JSON.
 *
 * # Errors
 *
 * Serialization can fail if `T`s implementation of `Serialize` decides to
 * fail, or if `T` contains a map with non-string keys.
 */
public fun <T> toStringPretty(value: T): Result<RustAllocString> where T : Serialize {
    val vec =
        run {
            val matchVal = toVecPretty(value)
            when (matchVal) { is RustResult.Ok -> {
                val value1 = matchVal.okValue()
                value1
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    val string = RustAllocString.fromUtf8Unchecked(vec)
    return RustResult.Ok<RustAllocString, Error>(string)
}

internal fun <W> indent(wr: W, n: Int, s: List<UByte>): Result<Unit> where W : io.github.kotlinmania.serdejson.io.core.Write {
    for (unused in 0 until n) {
        run {
            val matchVal = wr.writeAll(s)
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    }
    return RustResult.Ok<Unit, Error>(Unit)
}
