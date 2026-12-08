// port-lint: source number.rs
package io.github.kotlinmania.serdejson.number

import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.core.I128
import io.github.kotlinmania.rustlang.core.U128
import io.github.kotlinmania.rustlang.core.result.Result
import io.github.kotlinmania.serdecore.Deserialize
import io.github.kotlinmania.serdecore.Deserializer
import io.github.kotlinmania.serdecore.Serialize
import io.github.kotlinmania.serdecore.Serializer
import io.github.kotlinmania.serdecore.de
import io.github.kotlinmania.serdecore.de.DeserializeSeed
import io.github.kotlinmania.serdecore.de.IntoDeserializer
import io.github.kotlinmania.serdecore.de.MapAccess
import io.github.kotlinmania.serdecore.de.Unexpected
import io.github.kotlinmania.serdecore.de.Visitor
import io.github.kotlinmania.serdejson.de.ParserNumber
import io.github.kotlinmania.serdejson.de.deserializeAny
import io.github.kotlinmania.serdejson.de.deserializeIdentifier
import io.github.kotlinmania.serdejson.de.deserializeStr
import io.github.kotlinmania.serdejson.error.Error
import io.github.kotlinmania.serdejson.error.ErrorCode
import io.github.kotlinmania.serdejson.ser.serializeF64
import io.github.kotlinmania.serdejson.ser.serializeI64
import io.github.kotlinmania.serdejson.ser.serializeU64
import io.github.kotlinmania.zmij.Buffer

public typealias Value = Number

public val TOKEN: String = "\$serde_json::private::Number"

/**
 * Represents a JSON number, whether integer or floating point.
 */
public open class Number(
    public var n: N,
) : Serialize, Deserialize, Deserializer {
    public open fun clone(): Number = Number(n)

    /**
     * Returns true if the `Number` is an integer between `Long.MIN` and
     * `Long.MAX`.
     *
     * For any Number on which `isI64` returns true, `asI64` is guaranteed to
     * return the integer value.
     */
    public open fun isI64(): Boolean = this.asI64() != null

    /**
     * Returns true if the `Number` is an integer between zero and `ULong.MAX`.
     *
     * For any Number on which `isU64` returns true, `asU64` is guaranteed to
     * return the integer value.
     */
    public open fun isU64(): Boolean = this.asU64() != null

    /**
     * Returns true if the `Number` can be represented by f64.
     *
     * For any Number on which `isF64` returns true, `asF64` is guaranteed to
     * return the floating point value.
     *
     * Currently this function returns true if and only if both `isI64` and
     * `isU64` return false but this is not a guarantee in the future.
     */
    public open fun isF64(): Boolean {
        return run {
            for (c in this.n.chars()) {
                if (c == '.' || c == 'e' || c == 'E') {
                    return (this.n.parse<Double>().ok()?.let(Double::isFinite) ?: false)
                }
            }
            false
        }
    }

    /**
     * If the `Number` is an integer, represent it as i64 if possible. Returns
     * None otherwise.
     */
    public open fun asI64(): Long? = this.n.parse().ok()

    /**
     * If the `Number` is an integer, represent it as u64 if possible. Returns
     * None otherwise.
     */
    public open fun asU64(): ULong? = this.n.parse().ok()

    /**
     * Represents the number as f64 if possible. Returns None otherwise.
     */
    public open fun asF64(): Double? = this.n.parse<Double>().ok().filter({ float -> float.isFinite() })

    /**
     * If the `Number` is an integer, represent it as i128 if possible. Returns
     * None otherwise.
     */
    public open fun asI128(): I128? = this.n.parse().ok()

    /**
     * If the `Number` is an integer, represent it as u128 if possible. Returns
     * None otherwise.
     */
    public open fun asU128(): U128? = this.n.parse().ok()

    /**
     * Returns the JSON representation that this Number was parsed from.
     *
     * When parsing with serdeJson's `arbitraryPrecision` feature enabled,
     * positive exponents are normalized to include an explicit `+` sign so
     * that `1e140` becomes `1e+140`.
     *
     * For numbers constructed not via parsing, such as by `From<Int>`, returns
     * the JSON representation that serde\_json would serialize for this
     * number.
     *
     * ```kotlin
     * import serdejson.fromStr
     *
     * for (value in listOf("7", "12.34", "34e-56789", "0.0123456789000000012345678900000001234567890000123456789", "343412345678910111213141516171819202122232425262728293034", "-343412345678910111213141516171819202122232425262728293031")) {
     *     val number: Number = fromStr(value).unwrap()
     *     check(number.asStr() == value)
     * }
     * ```
     */
    public open fun asStr(): String = this.n

    public open fun asF32(): Float? = this.n.parse<Float>().ok().filter({ float -> float.isFinite() })

    public open fun fmt(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> =
        when (val matchVal = this.n) {
            is String.PosInt -> {
                val (u) = matchVal
                run { formatter.append(io.github.kotlinmania.itoa.Buffer.new().format(u)); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            is String.NegInt -> {
                val (i) = matchVal
                run { formatter.append(io.github.kotlinmania.itoa.Buffer.new().format(i)); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            is String.Float -> {
                val (f) = matchVal
                run { formatter.append(Buffer.new().formatFinite(f)); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
        }

    public open fun fmtDebug(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { formatter.append("Number(${this})"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public open fun <S> serialize(serializer: S): Result<Ok, Error> where S : Serializer =
        when (val matchVal = this.n) {
            is String.PosInt -> {
                val (u) = matchVal
                serializer.serializeU64(u)
            }
            is String.NegInt -> {
                val (i) = matchVal
                serializer.serializeI64(i)
            }
            is String.Float -> {
                val (f) = matchVal
                serializer.serializeF64(f)
            }
        }

    public open fun <V> deserializeAny(visitor: V): Result<Value, Error> where V : Visitor =
        when (val matchVal = this.n) {
            is String.PosInt -> {
                val (u) = matchVal
                visitor.visitU64(u)
            }
            is String.NegInt -> {
                val (i) = matchVal
                visitor.visitI64(i)
            }
            is String.Float -> {
                val (f) = matchVal
                visitor.visitF64(f)
            }
        }

    public open fun <V> deserializeI8(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeAny(visitor)

    public open fun <V> deserializeI16(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeAny(visitor)

    public open fun <V> deserializeI32(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeAny(visitor)

    public open fun <V> deserializeI64(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeAny(visitor)

    public open fun <V> deserializeI128(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeAny(visitor)

    public open fun <V> deserializeU8(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeAny(visitor)

    public open fun <V> deserializeU16(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeAny(visitor)

    public open fun <V> deserializeU32(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeAny(visitor)

    public open fun <V> deserializeU64(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeAny(visitor)

    public open fun <V> deserializeU128(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeAny(visitor)

    public open fun <V> deserializeF32(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeAny(visitor)

    public open fun <V> deserializeF64(visitor: V): Result<Value, Error> where V : Visitor = this.deserializeAny(visitor)

    public open fun <V : Visitor> deserializeBool(visitor: V): Result<Any?, Error> {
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

    public open fun <V : Visitor> deserializeEnum(name: String, variants: List<String>, visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeIdentifier(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun <V : Visitor> deserializeIgnoredAny(visitor: V): Result<Any?, Error> {
        return this.deserializeAny(visitor)
    }

    public open fun unexpected(): Unexpected =
        when (val matchVal = this.n) {
            is String.PosInt -> {
                val (u) = matchVal
                Unexpected.Unsigned(u)
            }
            is String.NegInt -> {
                val (i) = matchVal
                Unexpected.Signed(i)
            }
            is String.Float -> {
                val (f) = matchVal
                Unexpected.Float(f)
            }
        }

    public companion object {
        /**
         * Converts a finite `Double` to a `Number`. Infinite or NaN values are not JSON
         * numbers.
         *
         * ```kotlin
         * check(Number.fromF64(256.0) != null)
         * check(Number.fromF64(Double.NaN) == null)
         * ```
         */
        public fun fromF64(f: Double): Number? =
            if (f.isFinite()) {
                val n = run {
                    Buffer.new().formatFinite(f).toOwned()
                }
                Number(n = n)
            } else {
                null
            }

        /**
         * Converts an `Long` to a `Number`. Numbers smaller than i64.Min or
         * larger than u64.Max can only be represented in `Number` if serdeJson's
         * "arbitraryPrecision" feature is enabled.
         *
         * ```kotlin
         * check(Number.fromI128(256) != null)
         * ```
         */
        public fun fromI128(i: I128): Number? {
            val n = run {
                i.toString()
            }
            return Number(n = n)
        }

        /**
         * Converts a `ULong` to a `Number`. Numbers greater than u64.Max can only
         * be represented in `Number` if serdeJson's "arbitraryPrecision" feature
         * is enabled.
         *
         * ```kotlin
         * check(Number.fromU128(256) != null)
         * ```
         */
        public fun fromU128(i: U128): Number? {
            val n = run {
                i.toString()
            }
            return Number(n = n)
        }

        public fun fromF32(f: Float): Number? =
            if (f.isFinite()) {
                val n = run {
                    Buffer.new().formatFinite(f).toOwned()
                }
                Number(n = n)
            } else {
                null
            }

        /**
         * Not public API. Only tests use this.
         */
        public fun fromStringUnchecked(n: RustAllocString): Number = Number(n = n)

        public fun <D> deserialize(deserializer: D): Result<Number, Error> where D : Deserializer {
            open class NumberVisitor : Visitor {
                public open fun expecting(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { formatter.append("a JSON number"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

                public open fun <E> visitI64(value: Long): Result<Number, E> = Result.Ok<Number, E>(Number.from(value))

                public open fun <E> visitI128(value: I128): Result<Number, E> where E : io.github.kotlinmania.serdecore.de.Error = (Number.fromI128(value)?.let { Result.Ok<Number, Error>(it) } ?: Result.Err<Number, Error>(io.github.kotlinmania.serdecore.de.Error.custom("JSON number out of range")))

                public open fun <E> visitU64(value: ULong): Result<Number, E> = Result.Ok<Number, E>(Number.from(value))

                public open fun <E> visitU128(value: U128): Result<Number, E> where E : io.github.kotlinmania.serdecore.de.Error = (Number.fromU128(value)?.let { Result.Ok<Number, Error>(it) } ?: Result.Err<Number, Error>(io.github.kotlinmania.serdecore.de.Error.custom("JSON number out of range")))

                public open fun <E> visitF64(value: Double): Result<Number, E> where E : io.github.kotlinmania.serdecore.de.Error = (Number.fromF64(value)?.let { Result.Ok<Number, Error>(it) } ?: Result.Err<Number, Error>(io.github.kotlinmania.serdecore.de.Error.custom("not a JSON number")))

                public open fun <V> visitMap(visitor: V): Result<Number, Error> where V : MapAccess {
                    val value1 =
                        run {
                            val matchVal = visitor.nextKey<NumberKey>()
                            when (matchVal) { is Result.Ok -> {
                                val value = matchVal.okValue()
                                value
                            }; is Result.Err -> {
                                val err = matchVal.errValue()
                                return Result.Result.Err(err)
                            } }
                        }
                    if (value1 == null) {
                        return Result.Err<Number, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Map, this))
                    }
                    val v: NumberFromString =
                        run {
                            val matchVal1 = visitor.nextValue()
                            when (matchVal1) { is Result.Ok -> {
                                val value2 = matchVal1.okValue()
                                value2
                            }; is Result.Err -> {
                                val err1 = matchVal1.errValue()
                                return Result.Result.Err(err1)
                            } }
                        }
                    return Result.Ok<Number, Error>(v.value)
                }
            }
            return deserializer.deserializeAny(NumberVisitor())
        }

        public fun from(value: ParserNumber): Number {
            val n =
                when (value) {
                    is ParserNumber.F64 -> {
                        val (f) = value
                        N.Float(f)
                        Buffer.new().formatFinite(f).toOwned()
                    }
                    is ParserNumber.U64 -> {
                        val (u) = value
                        N.PosInt(u)
                        io.github.kotlinmania.itoa.Buffer.new().format(u).toOwned()
                    }
                    is ParserNumber.I64 -> {
                        val (i) = value
                        N.NegInt(i)
                        io.github.kotlinmania.itoa.Buffer.new().format(i).toOwned()
                    }
                    is ParserNumber.String -> {
                        val (s) = value
                        s
                    }
                }
            return Number(n = n)
        }

        public fun from(u: UByte): Number {
            val n = run {
                io.github.kotlinmania.itoa.Buffer.new().format(u).toOwned()
            }
            return Number(n = n)
        }

        public fun from(u: UShort): Number {
            val n = run {
                io.github.kotlinmania.itoa.Buffer.new().format(u).toOwned()
            }
            return Number(n = n)
        }

        public fun from(u: UInt): Number {
            val n = run {
                io.github.kotlinmania.itoa.Buffer.new().format(u).toOwned()
            }
            return Number(n = n)
        }

        public fun from(u: ULong): Number {
            val n = run {
                io.github.kotlinmania.itoa.Buffer.new().format(u).toOwned()
            }
            return Number(n = n)
        }

        public fun from(u: Int): Number {
            val n = run {
                io.github.kotlinmania.itoa.Buffer.new().format(u).toOwned()
            }
            return Number(n = n)
        }

        public fun from(i: Byte): Number {
            val n = run {
                io.github.kotlinmania.itoa.Buffer.new().format(i).toOwned()
            }
            return Number(n = n)
        }

        public fun from(i: Short): Number {
            val n = run {
                io.github.kotlinmania.itoa.Buffer.new().format(i).toOwned()
            }
            return Number(n = n)
        }

        public fun fromInt(i: Int): Number {
            val n = run {
                io.github.kotlinmania.itoa.Buffer.new().format(i).toOwned()
            }
            return Number(n = n)
        }

        public fun from(i: Long): Number {
            val n = run {
                io.github.kotlinmania.itoa.Buffer.new().format(i).toOwned()
            }
            return Number(n = n)
        }

        public fun fromIntInt(i: Int): Number {
            val n = run {
                io.github.kotlinmania.itoa.Buffer.new().format(i).toOwned()
            }
            return Number(n = n)
        }

        public fun from(u: U128): Number {
            val n = run {
                io.github.kotlinmania.itoa.Buffer.new().format(u).toOwned()
            }
            return Number(n = n)
        }

        public fun from(i: I128): Number {
            val n = run {
                io.github.kotlinmania.itoa.Buffer.new().format(i).toOwned()
            }
            return Number(n = n)
        }
    }
}

public sealed class N {
    public data class PosInt(public var value: ULong) : N()
    /**
     * Always less than zero.
     */
    public data class NegInt(public var value: Long) : N()
    /**
     * Always finite.
     */
    public data class Float(public var value: Double) : N()

    public open fun eq(other: N): Boolean =
        run {
            val matchVal = Pair(this, other)
            when {
                matchVal.first is String.PosInt && matchVal.second is String.PosInt -> {
                    val (a) = matchVal.first as String.PosInt
                    val (b) = matchVal.second as String.PosInt
                    a == b
                }
                matchVal.first is String.NegInt && matchVal.second is String.NegInt -> {
                    val (a1) = matchVal.first as String.NegInt
                    val (b1) = matchVal.second as String.NegInt
                    a1 == b1
                }
                matchVal.first is String.Float && matchVal.second is String.Float -> {
                    val (a2) = matchVal.first as String.Float
                    val (b2) = matchVal.second as String.Float
                    a2 == b2
                }
                else -> false
            }
        }

    // Implementing Eq is fine since any float values are always finite.

    public override fun hashCode(): Int {
        var h = 0
        when (this) {
            is String.PosInt -> {
                val (i) = this
                h = 31 * h + (i).hashCode()
            }
            is String.NegInt -> {
                val (i1) = this
                h = 31 * h + (i1).hashCode()
            }
            is String.Float -> {
                val (f) = this
                if (f == 0.0) {
                    // There are 2 zero representations, +0 and -0, which
                    // compare equal but have different bits. We use the +0 hash
                    // for both so that hash(+0) == hash(-0).
                    h = 31 * h + (0.0.toRawBits().toULong()).hashCode()
                } else {
                    h = 31 * h + (f.toRawBits().toULong()).hashCode()
                }
            }
        }
        return h
    }
}

public typealias N = RustAllocString

public open class NumberKey : io.github.kotlinmania.serdecore.de.Deserialize {
    public companion object {
        public fun <D> deserialize(deserializer: D): Result<NumberKey, Error> where D : io.github.kotlinmania.serdecore.de.Deserializer {
            open class FieldVisitor : Visitor {
                public open fun expecting(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { formatter.append("a valid number field"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

                public open fun <E> visitStr(s: String): Result<Unit, E> where E : io.github.kotlinmania.serdecore.de.Error =
                    if (s == TOKEN) {
                        Result.Ok<Unit, Error>(Unit)
                    } else {
                        Result.Err<Unit, Error>(io.github.kotlinmania.serdecore.de.Error.custom("expected field with custom name"))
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
            return Result.Ok<NumberKey, Error>(NumberKey())
        }
    }
}

public open class NumberFromString(
    public var value: Number,
) : io.github.kotlinmania.serdecore.de.Deserialize {
    public companion object {
        public fun <D> deserialize(deserializer: D): Result<NumberFromString, Error> where D : io.github.kotlinmania.serdecore.de.Deserializer {
            open class Visitor {
                public open fun expecting(formatter: StringBuilder): Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { formatter.append("string containing a number"); Result.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

                public open fun <E> visitStr(s: String): Result<NumberFromString, E> where E : io.github.kotlinmania.serdecore.de.Error {
                    val n =
                        run {
                            val matchVal = s.parse().mapErr({ io.github.kotlinmania.serdecore.de.Error.custom(it) })
                            when (matchVal) { is Result.Ok -> {
                                val value = matchVal.okValue()
                                value
                            }; is Result.Err -> {
                                val err = matchVal.errValue()
                                return Result.Result.Err(err)
                            } }
                        }
                    return Result.Ok<NumberFromString, E>(NumberFromString(value = n))
                }
            }
            return deserializer.deserializeStr(Visitor())
        }
    }
}

internal fun invalidNumber(): Error = Error.syntax(ErrorCode.InvalidNumber, 0, 0)

public open class NumberDeserializer(
    public var number: RustAllocString?,
) : MapAccess {
    public open fun <K> nextKeySeed(seed: K): Result<Value?, Error> where K : DeserializeSeed {
        if (this.number == null) {
            return Result.Ok<Value?, Error>(null)
        }
        return seed.deserialize(NumberFieldDeserializer()).map({ it })
    }

    public open fun <V> nextValueSeed(seed: V): Result<Value, Error> where V : DeserializeSeed = seed.deserialize((this.number.also { this.number = null })!!.intoDeserializer())

    public companion object
}

public open class NumberFieldDeserializer : Deserializer {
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

    public companion object
}
