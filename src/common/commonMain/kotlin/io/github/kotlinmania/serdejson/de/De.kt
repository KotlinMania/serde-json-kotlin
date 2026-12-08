// port-lint: source de.rs
package io.github.kotlinmania.serdejson.de

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.alloc.vec.new
import io.github.kotlinmania.rustlang.core.marker.PhantomData
import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.RustMutableReference
import io.github.kotlinmania.rustlang.core.mem.allocateNativeCell
import io.github.kotlinmania.rustlang.core.num.saturatingAdd
import io.github.kotlinmania.rustlang.core.num.saturatingSub
import io.github.kotlinmania.rustlang.core.num.wrappingAbs
import io.github.kotlinmania.rustlang.core.num.wrappingNeg
import io.github.kotlinmania.rustlang.core.option.Option
import io.github.kotlinmania.serdecore.de
import io.github.kotlinmania.serdecore.de.Deserialize
import io.github.kotlinmania.serdecore.de.DeserializeSeed
import io.github.kotlinmania.serdecore.de.Expected
import io.github.kotlinmania.serdecore.de.Unexpected
import io.github.kotlinmania.serdecore.de.Visitor
import io.github.kotlinmania.serdejson.error.Error
import io.github.kotlinmania.serdejson.error.ErrorCode
import io.github.kotlinmania.serdejson.error.Result
import io.github.kotlinmania.serdejson.number.Number
import io.github.kotlinmania.serdejson.number.NumberDeserializer
import io.github.kotlinmania.serdejson.read.Read
import io.github.kotlinmania.serdejson.read.Reference
import io.github.kotlinmania.serdejson.read.SliceRead
import io.github.kotlinmania.serdejson.read.StrRead
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

// Deserialize JSON data to a Rust data structure.

// /////////////////////////////////////////////////////////////////////////

/**
 * A structure that deserializes JSON into Rust values.
 */
public open class Deserializer<R> internal constructor(
    public var read: R,
    scratchCtorArg: Vec<UByte, Global>,
    public var remainingDepth: UByte,
    internal var disableRecursionLimit: Boolean,
) {
    public var scratch: Vec<UByte, Global> = scratchCtorArg
        internal set

    public companion object {
        public operator fun <R> invoke(
            read: R,
            scratch: Vec<UByte, Global>,
            remainingDepth: UByte,
            disableRecursionLimit: Boolean,
        ): Deserializer<R> = Deserializer<R>(
            read = read,
            scratchCtorArg = scratch,
            remainingDepth = remainingDepth,
            disableRecursionLimit = disableRecursionLimit,
        )

        /**
         * Create a JSON deserializer from one of the possible serdeJson input
         * sources.
         *
         * When reading from a source against which short reads are not efficient, such
         * as a [File], you will want to apply your own buffering because serdeJson
         * will not buffer the input. See [std.io.BufReader].
         *
         * Typically it is more convenient to use one of these methods instead:
         *
         *   - Deserializer.fromStr
         *   - Deserializer.fromSlice
         *   - Deserializer.fromReader
         */
        public fun <R> new(read: R): Deserializer<R> where R : Read<*> = Deserializer(read = read, scratch = Vec.new(), remainingDepth = 128u.toUByte(), disableRecursionLimit = false)
    }
}

/**
 * Creates a JSON deserializer from a `[UByte]`.
 */
public fun Deserializer.Companion.fromSlice(bytes: List<UByte>): Deserializer<SliceRead> = Deserializer.new(SliceRead.new(bytes))

/**
 * Creates a JSON deserializer from a `String`.
 */
public fun Deserializer.Companion.fromStr(s: String): Deserializer<StrRead> = Deserializer.new(StrRead.new(s.asStr()))

public sealed class ParserNumber {
    public data class F64(public var value: Double) : ParserNumber()
    public data class U64(public var value: ULong) : ParserNumber()
    public data class I64(public var value: Long) : ParserNumber()
    public data class String(public var value: RustAllocString) : ParserNumber()

    public open fun <V> visit(visitor: V): Result<Value> where V : Visitor =
        when (this) {
            is ParserNumber.F64 -> {
                val (x) = this
                visitor.visitF64(x)
            }
            is ParserNumber.U64 -> {
                val (x1) = this
                visitor.visitU64(x1)
            }
            is ParserNumber.I64 -> {
                val (x2) = this
                visitor.visitI64(x2)
            }
            is ParserNumber.String -> {
                val (x3) = this
                visitor.visitMap(NumberDeserializer(number = x3))
            }
        }

    public open fun invalidType(exp: Expected): Error =
        when (this) {
            is ParserNumber.F64 -> {
                val (x) = this
                io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Float(x), exp)
            }
            is ParserNumber.U64 -> {
                val (x1) = this
                io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Unsigned(x1), exp)
            }
            is ParserNumber.I64 -> {
                val (x2) = this
                io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Signed(x2), exp)
            }
            is ParserNumber.String -> io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Other("number"), exp)
        }
}

/**
 * The `Deserializer.end` method should be called after a value has been fully deserialized.
 * This allows the `Deserializer` to validate that the input stream is at the end or that it
 * only has trailing whitespace.
 */
public fun <R : Read<*>> Deserializer<R>.end(): Result<Unit> {
    return when (run {
        val matchVal = this.parseWhitespace()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        null -> RustResult.Ok<Unit, Error>(Unit)
        else -> RustResult.Err<Unit, Error>(this.peekError(ErrorCode.TrailingCharacters))
    }
}

/**
 * Turn a JSON deserializer into an iterator over values of type T.
 */
public fun <R : Read<*>, T> Deserializer<R>.intoIter(): StreamDeserializer<R, T> where T : Deserialize {
    // This cannot be an implementation of std.iter.IntoIterator because
    // we need the caller to choose what T is.
    val offset = this.read.byteOffset()
    return StreamDeserializer<R, T>(de = this, offset = offset, failed = false, output = PhantomData(), lifetime = PhantomData())
}

/**
 * Parse arbitrarily deep JSON structures without any consideration for
 * overflowing the stack.
 *
 * You will want to provide some other way to protect against stack
 * overflows, such as by wrapping your Deserializer in the dynamically
 * growing stack adapter provided by the serdeStacker crate. Additionally
 * you will need to be careful around other recursive operations on the
 * parsed result which may overflow the stack after deserialization has
 * completed, including, but not limited to, Display and Debug and Drop
 * impls.
 *
 * *This method is only available if serdeJson is built with the
 * `"unboundedDepth"` feature.*
 *
 * # Examples
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
 * import serde.Deserialize
 * import serdejson.Deserializer
 * import serdejson.Value
 *
 * fun carefullyDropNestedArrays(value: Value) {
 *     val stack = Vec.from(listOf(value))
 *     while (true) {
 *         val matchVal = stack.pop()
 *         if (matchVal == null) break
 *         val value1 = matchVal
 *         if (value1 is Value.Array) {
 *             val (array) = value1
 *             stack.extend(array)
 *         }
 *     }
 * }
 * fun main() {
 *     var json = RustAllocString.new()
 *     for (unused in 0 until 10000) {
 *         json = RustAllocString.from("[$json]")
 *     }
 *     var deserializer = Deserializer.fromStr(json)
 *     deserializer.disableRecursionLimit()
 *     val deserializer1 = serdestacker.Deserializer.new(deserializer)
 *     val value = Value.deserialize(deserializer1).unwrap()
 *     carefullyDropNestedArrays(value)
 * }
 * ```
 */
public fun <R : Read<*>> Deserializer<R>.disableRecursionLimit() {
    this.disableRecursionLimit = true
}

public fun <R : Read<*>> Deserializer<R>.peek(): Result<UByte?> = this.read.peek()

public fun <R : Read<*>> Deserializer<R>.peekOrNull(): Result<UByte> {
    return RustResult.Ok<UByte, Error>((run {
        val matchVal = this.peek()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    } ?: 0u.toUByte()))
}

public fun <R : Read<*>> Deserializer<R>.eatChar() {
    this.read.discard()
}

public fun <R : Read<*>> Deserializer<R>.nextChar(): Result<UByte?> = this.read.next()

public fun <R : Read<*>> Deserializer<R>.nextCharOrNull(): Result<UByte> {
    return RustResult.Ok<UByte, Error>((run {
        val matchVal = this.nextChar()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    } ?: 0u.toUByte()))
}

/**
 * Error caused by a byte from nextChar().
 */
public fun <R : Read<*>> Deserializer<R>.error(reason: ErrorCode): Error {
    val position = this.read.position()
    return Error.syntax(reason, position.line, position.column)
}

/**
 * Error caused by a byte from peek().
 */
public fun <R : Read<*>> Deserializer<R>.peekError(reason: ErrorCode): Error {
    val position = this.read.peekPosition()
    return Error.syntax(reason, position.line, position.column)
}

/**
 * Returns the first non-whitespace byte without consuming it, or `None` if
 * EOF is encountered.
 */
public fun <R : Read<*>> Deserializer<R>.parseWhitespace(): Result<UByte?> {
    while (true) {
        when (val matchVal1 = run {
            val matchVal = this.peek()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            32u.toUByte(), 10u.toUByte(), 9u.toUByte(), 13u.toUByte() -> {
                this.eatChar()
            }
            else -> {
                val other = matchVal1
                return RustResult.Ok<UByte?, Error>(other)
            }
        }
    }
}

public fun <R : Read<*>> Deserializer<R>.peekInvalidType(exp: Expected): Error {
    val err6 =
        when (this.peekOrNull().unwrapOr(0u.toUByte())) {
            110u.toUByte() -> {
                this.eatChar()
                when (val matchVal = this.parseIdent("ull".encodeToByteArray().map { it.toUByte() })) {
                    is RustResult.Err -> {
                        val err = matchVal.errValue()
                        return err
                    }
                    else -> {}
                }
                io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Unit, exp)
            }
            116u.toUByte() -> {
                this.eatChar()
                when (val matchVal1 = this.parseIdent("rue".encodeToByteArray().map { it.toUByte() })) {
                    is RustResult.Err -> {
                        val err1 = matchVal1.errValue()
                        return err1
                    }
                    else -> {}
                }
                io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Bool(true), exp)
            }
            102u.toUByte() -> {
                this.eatChar()
                when (val matchVal2 = this.parseIdent("alse".encodeToByteArray().map { it.toUByte() })) {
                    is RustResult.Err -> {
                        val err2 = matchVal2.errValue()
                        return err2
                    }
                    else -> {}
                }
                io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Bool(false), exp)
            }
            45u.toUByte() -> {
                this.eatChar()
                run {
                    val matchVal3 = this.parseAnyNumber(false)
                    when (matchVal3) { is RustResult.Ok -> {
                        val n = matchVal3.okValue()
                        n.invalidType(exp)
                    }; is RustResult.Err -> {
                        val err3 = matchVal3.errValue()
                        return err3
                    } }
                }
            }
            in 48u.toUByte()..57u.toUByte() -> run {
                val matchVal4 = this.parseAnyNumber(true)
                when (matchVal4) { is RustResult.Ok -> {
                    val n1 = matchVal4.okValue()
                    n1.invalidType(exp)
                }; is RustResult.Err -> {
                    val err4 = matchVal4.errValue()
                    return err4
                } }
            }
            34u.toUByte() -> {
                this.eatChar()
                this.scratch.clear()
                run {
                    val matchVal5 = this.read.parseStr(this.scratch)
                    when (matchVal5) { is RustResult.Ok -> {
                        val s = matchVal5.okValue()
                        io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Str(s), exp)
                    }; is RustResult.Err -> {
                        val err5 = matchVal5.errValue()
                        return err5
                    } }
                }
            }
            91u.toUByte() -> io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Seq, exp)
            123u.toUByte() -> io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Map, exp)
            else -> this.peekError(ErrorCode.ExpectedSomeValue)
        }
    return this.fixPosition(err6)
}

public fun <R : Read<*>, V> Deserializer<R>.deserializeNumber(visitor: V): Result<Value> where V : Visitor {
    val peek =
        when (val matchVal1 = run {
            val matchVal = this.parseWhitespace()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<Value, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal1
                b
            }
        }
    val value3 =
        when (peek) {
            45u.toUByte() -> {
                this.eatChar()
                run {
                    val matchVal2 = this.parseInteger(false)
                    when (matchVal2) { is RustResult.Ok -> {
                        val value1 = matchVal2.okValue()
                        value1
                    }; is RustResult.Err -> {
                        val err1 = matchVal2.errValue()
                        return Result.Result.Err(err1)
                    } }
                }.visit(visitor)
            }
            in 48u.toUByte()..57u.toUByte() -> run {
                val matchVal3 = this.parseInteger(true)
                when (matchVal3) { is RustResult.Ok -> {
                    val value2 = matchVal3.okValue()
                    value2
                }; is RustResult.Err -> {
                    val err2 = matchVal3.errValue()
                    return Result.Result.Err(err2)
                } }
            }.visit(visitor)
            else -> RustResult.Err<Value, Error>(this.peekInvalidType(visitor))
        }
    return when (value3) { is RustResult.Ok -> {
        val value4 = value3.okValue()
        RustResult.Ok<Value, Error>(value4)
    }; is RustResult.Err -> {
        val err3 = value3.errValue()
        RustResult.Err<Value, Error>(this.fixPosition(err3))
    } }
}

public fun <R : Read<*>, V> Deserializer<R>.doDeserializeI128(visitor: V): Result<Value> where V : Visitor {
    val buf = RustAllocString.new()
    run {
        val matchVal1 = run {
        val matchVal = this.parseWhitespace()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
        when {
            matchVal1 != null && matchVal1 == 45u.toUByte() -> {
                this.eatChar()
                buf.push('-')
            }
            matchVal1 != null -> {}
            else -> {
                return RustResult.Err<Value, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
            }
        }
    }
    run {
        val matchVal2 = this.scanInteger128(buf)
        when (matchVal2) { is RustResult.Ok -> {
            val value1 = matchVal2.okValue()
            value1
        }; is RustResult.Err -> {
            val err1 = matchVal2.errValue()
            return Result.Result.Err(err1)
        } }
    }
    val value2 =
        run {
            val matchVal3 = buf.parse()
            when (matchVal3) { is RustResult.Ok -> {
                val int = matchVal3.okValue()
                visitor.visitI128(int)
            }; is RustResult.Err -> {
                return RustResult.Err<Value, Error>(this.error(ErrorCode.NumberOutOfRange))
            } }
        }
    return when (value2) { is RustResult.Ok -> {
        val value3 = value2.okValue()
        RustResult.Ok<Value, Error>(value3)
    }; is RustResult.Err -> {
        val err2 = value2.errValue()
        RustResult.Err<Value, Error>(this.fixPosition(err2))
    } }
}

public fun <R : Read<*>, V> Deserializer<R>.doDeserializeU128(visitor: V): Result<Value> where V : Visitor {
    run {
        val matchVal1 = run {
        val matchVal = this.parseWhitespace()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
        when {
            matchVal1 != null && matchVal1 == 45u.toUByte() -> {
                return RustResult.Err<Value, Error>(this.peekError(ErrorCode.NumberOutOfRange))
            }
            matchVal1 != null -> {}
            else -> {
                return RustResult.Err<Value, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
            }
        }
    }
    val buf = RustAllocString.new()
    run {
        val matchVal2 = this.scanInteger128(buf)
        when (matchVal2) { is RustResult.Ok -> {
            val value1 = matchVal2.okValue()
            value1
        }; is RustResult.Err -> {
            val err1 = matchVal2.errValue()
            return Result.Result.Err(err1)
        } }
    }
    val value2 =
        run {
            val matchVal3 = buf.parse()
            when (matchVal3) { is RustResult.Ok -> {
                val int = matchVal3.okValue()
                visitor.visitU128(int)
            }; is RustResult.Err -> {
                return RustResult.Err<Value, Error>(this.error(ErrorCode.NumberOutOfRange))
            } }
        }
    return when (value2) { is RustResult.Ok -> {
        val value3 = value2.okValue()
        RustResult.Ok<Value, Error>(value3)
    }; is RustResult.Err -> {
        val err2 = value2.errValue()
        RustResult.Err<Value, Error>(this.fixPosition(err2))
    } }
}

public fun <R : Read<*>> Deserializer<R>.scanInteger128(buf: RustAllocString): Result<Unit> {
    return when (val matchVal1 = run {
        val matchVal = this.nextCharOrNull()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        48u.toUByte() -> {
            buf.push('0')
            // There can be only one leading '0'.
            when (run {
                val matchVal2 = this.peekOrNull()
                when (matchVal2) { is RustResult.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }) {
                in 48u.toUByte()..57u.toUByte() -> RustResult.Err<Unit, Error>(this.peekError(ErrorCode.InvalidNumber))
                else -> RustResult.Ok<Unit, Error>(Unit)
            }
        }
        in 49u.toUByte()..57u.toUByte() -> {
            val c = matchVal1
            buf.push(c.toInt().toChar())
            while (true) {
                val matchVal4 = run {
                    val matchVal3 = this.peekOrNull()
                    when (matchVal3) { is RustResult.Ok -> {
                        val value2 = matchVal3.okValue()
                        value2
                    }; is RustResult.Err -> {
                        val err2 = matchVal3.errValue()
                        return Result.Result.Err(err2)
                    } }
                }
                if (!(matchVal4 in 48u.toUByte()..57u.toUByte())) break
                val c1 = matchVal4
                this.eatChar()
                buf.push(c1.toInt().toChar())
            }
            RustResult.Ok<Unit, Error>(Unit)
        }
        else -> RustResult.Err<Unit, Error>(this.error(ErrorCode.InvalidNumber))
    }
}

public fun <R : Read<*>> Deserializer<R>.fixPosition(err: Error): Error = err.fixPosition({ code -> this.error(code) })

public fun <R : Read<*>> Deserializer<R>.parseIdent(ident: List<UByte>): Result<Unit> {
    for (expected in ident) {
        when (val matchVal1 = run {
            val matchVal = this.nextChar()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<Unit, Error>(this.error(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val next = matchVal1
                if (next != expected) {
                    return RustResult.Err<Unit, Error>(this.error(ErrorCode.ExpectedSomeIdent))
                }
            }
        }
    }
    return RustResult.Ok<Unit, Error>(Unit)
}

public fun <R : Read<*>> Deserializer<R>.parseInteger(positive: Boolean): Result<ParserNumber> {
    val next =
        when (val matchVal1 = run {
            val matchVal = this.nextChar()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<ParserNumber, Error>(this.error(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal1
                b
            }
        }
    return when (next) {
        48u.toUByte() -> {
            // There can be only one leading '0'.
            when (run {
                val matchVal2 = this.peekOrNull()
                when (matchVal2) { is RustResult.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }) {
                in 48u.toUByte()..57u.toUByte() -> RustResult.Err<ParserNumber, Error>(this.peekError(ErrorCode.InvalidNumber))
                else -> this.parseNumber(positive, 0uL)
            }
        }
        in 49u.toUByte()..57u.toUByte() -> {
            val c = next
            var significand = ((c - 48u.toUByte()).toUByte()).toULong()
            while (true) {
                when (val matchVal4 = run {
                    val matchVal3 = this.peekOrNull()
                    when (matchVal3) { is RustResult.Ok -> {
                        val value2 = matchVal3.okValue()
                        value2
                    }; is RustResult.Err -> {
                        val err2 = matchVal3.errValue()
                        return Result.Result.Err(err2)
                    } }
                }) {
                    in 48u.toUByte()..57u.toUByte() -> {
                        val c1 = matchVal4
                        val digit = ((c1 - 48u.toUByte()).toUByte()).toULong()
                        // We need to be careful with overflow. If we can,
                        // try to keep the number as a `ULong` until we grow
                        // too large. At that point, switch to parsing the
                        // value as a `Double`.
                        if (when (val matchVal5 = ULong.MAX_VALUE) {
                            else -> {
                                val c2 = matchVal5
                                significand >= c2 / 10uL && (significand > c2 / 10uL || digit > c2 % 10uL)
                            }
                        }) {
                            return RustResult.Ok<ParserNumber, Error>(ParserNumber.F64(run {
                                val matchVal6 = this.parseLongInteger(positive, significand)
                                when (matchVal6) { is RustResult.Ok -> {
                                    val value3 = matchVal6.okValue()
                                    value3
                                }; is RustResult.Err -> {
                                    val err3 = matchVal6.errValue()
                                    return Result.Result.Err(err3)
                                } }
                            }))
                        }
                        this.eatChar()
                        significand = significand * 10uL + digit
                    }
                    else -> {
                        return this.parseNumber(positive, significand)
                    }
                }
            }
        }
        else -> RustResult.Err<ParserNumber, Error>(this.error(ErrorCode.InvalidNumber))
    }
}

public fun <R : Read<*>> Deserializer<R>.parseNumber(positive: Boolean, significand: ULong): Result<ParserNumber> {
    return RustResult.Ok<ParserNumber, Error>(when (run {
        val matchVal = this.peekOrNull()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        46u.toUByte() -> ParserNumber.F64(run {
            val matchVal1 = this.parseDecimal(positive, significand, 0)
            when (matchVal1) { is RustResult.Ok -> {
                val value1 = matchVal1.okValue()
                value1
            }; is RustResult.Err -> {
                val err1 = matchVal1.errValue()
                return Result.Result.Err(err1)
            } }
        })
        101u.toUByte(), 69u.toUByte() -> ParserNumber.F64(run {
            val matchVal2 = this.parseExponent(positive, significand, 0)
            when (matchVal2) { is RustResult.Ok -> {
                val value2 = matchVal2.okValue()
                value2
            }; is RustResult.Err -> {
                val err2 = matchVal2.errValue()
                return Result.Result.Err(err2)
            } }
        })
        else -> {
            if (positive) {
                ParserNumber.U64(significand)
            } else {
                val neg = (significand.toLong()).wrappingNeg()
                // Convert into a float if we underflow, or on `- 0`.
                if (neg >= 0L) {
                    ParserNumber.F64(-(significand.toDouble()))
                } else {
                    ParserNumber.I64(neg)
                }
            }
        }
    })
}

public fun <R : Read<*>> Deserializer<R>.parseDecimal(positive: Boolean, significand: ULong, exponentBeforeDecimalPoint: Int): Result<Double> {
    var significand1 = significand
    this.eatChar()
    var exponentAfterDecimalPoint = 0
    while (true) {
        val matchVal1 = run {
            val matchVal = this.peekOrNull()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
        if (!(matchVal1 in 48u.toUByte()..57u.toUByte())) break
        val c = matchVal1
        val digit = ((c - 48u.toUByte()).toUByte()).toULong()
        if (when (val matchVal2 = ULong.MAX_VALUE) {
            else -> {
                val c1 = matchVal2
                significand1 >= c1 / 10uL && (significand1 > c1 / 10uL || digit > c1 % 10uL)
            }
        }) {
            val exponent = exponentBeforeDecimalPoint + exponentAfterDecimalPoint
            return this.parseDecimalOverflow(positive, significand1, exponent)
        }
        this.eatChar()
        significand1 = significand1 * 10uL + digit
        exponentAfterDecimalPoint -= 1
    }
    // Error if there is not at least one digit after the decimal point.
    if (exponentAfterDecimalPoint == 0) {
        when (run {
            val matchVal3 = this.peek()
            when (matchVal3) { is RustResult.Ok -> {
                val value1 = matchVal3.okValue()
                value1
            }; is RustResult.Err -> {
                val err1 = matchVal3.errValue()
                return Result.Result.Err(err1)
            } }
        }) {
            null -> { return RustResult.Err<Double, Error>(this.peekError(ErrorCode.EofWhileParsingValue)) }
            else -> { return RustResult.Err<Double, Error>(this.peekError(ErrorCode.InvalidNumber)) }
        }
    }
    val exponent1 = exponentBeforeDecimalPoint + exponentAfterDecimalPoint
    return when (run {
        val matchVal5 = this.peekOrNull()
        when (matchVal5) { is RustResult.Ok -> {
            val value2 = matchVal5.okValue()
            value2
        }; is RustResult.Err -> {
            val err2 = matchVal5.errValue()
            return Result.Result.Err(err2)
        } }
    }) {
        101u.toUByte(), 69u.toUByte() -> this.parseExponent(positive, significand1, exponent1)
        else -> this.f64FromParts(positive, significand1, exponent1)
    }
}

public fun <R : Read<*>> Deserializer<R>.parseExponent(positive: Boolean, significand: ULong, startingExp: Int): Result<Double> {
    this.eatChar()
    val positiveExp =
        when (run {
            val matchVal = this.peekOrNull()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            43u.toUByte() -> {
                this.eatChar()
                true
            }
            45u.toUByte() -> {
                this.eatChar()
                false
            }
            else -> true
        }
    val next =
        when (val matchVal2 = run {
            val matchVal1 = this.nextChar()
            when (matchVal1) { is RustResult.Ok -> {
                val value1 = matchVal1.okValue()
                value1
            }; is RustResult.Err -> {
                val err1 = matchVal1.errValue()
                return Result.Result.Err(err1)
            } }
        }) {
            null -> {
                return RustResult.Err<Double, Error>(this.error(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal2
                b
            }
        }
    // Make sure a digit follows the exponent place.
    var exp =
        when (next) {
            in 48u.toUByte()..57u.toUByte() -> {
                val c = next
                ((c - 48u.toUByte()).toUByte()).toInt()
            }
            else -> {
                return RustResult.Err<Double, Error>(this.error(ErrorCode.InvalidNumber))
            }
        }
    while (true) {
        val matchVal4 = run {
            val matchVal3 = this.peekOrNull()
            when (matchVal3) { is RustResult.Ok -> {
                val value2 = matchVal3.okValue()
                value2
            }; is RustResult.Err -> {
                val err2 = matchVal3.errValue()
                return Result.Result.Err(err2)
            } }
        }
        if (!(matchVal4 in 48u.toUByte()..57u.toUByte())) break
        val c1 = matchVal4
        this.eatChar()
        val digit = ((c1 - 48u.toUByte()).toUByte()).toInt()
        if (when (val matchVal5 = Int.MAX_VALUE) {
            else -> {
                val c2 = matchVal5
                exp >= c2 / 10 && (exp > c2 / 10 || digit > c2 % 10)
            }
        }) {
            val zeroSignificand = significand == 0uL
            return this.parseExponentOverflow(positive, zeroSignificand, positiveExp)
        }
        exp = exp * 10 + digit
    }
    val finalExp =
        if (positiveExp) {
            startingExp.saturatingAdd(exp)
        } else {
            startingExp.saturatingSub(exp)
        }
    return this.f64FromParts(positive, significand, finalExp)
}

public fun <R : Read<*>> Deserializer<R>.f64FromParts(positive: Boolean, significand: ULong, exponent: Int): Result<Double> {
    var exponent1 = exponent
    var f = significand.toDouble()
    while (true) {
        when (val matchVal = POW10.getOrNull(exponent1.wrappingAbs())) {
            null -> {
                if (f == 0.0) {
                    break
                }
                if (exponent1 >= 0) {
                    return RustResult.Err<Double, Error>(this.error(ErrorCode.NumberOutOfRange))
                }
                f /= 1e308
                exponent1 += 308
            }
            else -> {
                val pow = matchVal
                if (exponent1 >= 0) {
                    f *= pow
                    if (f.isInfinite()) {
                        return RustResult.Err<Double, Error>(this.error(ErrorCode.NumberOutOfRange))
                    }
                } else {
                    f /= pow
                }
                break
            }
        }
    }
    return RustResult.Ok<Double, Error>(if (positive) {
        f
    } else {
        -f
    })
}

public fun <R : Read<*>> Deserializer<R>.parseLongInteger(positive: Boolean, significand: ULong): Result<Double> {
    var exponent = 0
    while (true) {
        when (run {
            val matchVal = this.peekOrNull()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            in 48u.toUByte()..57u.toUByte() -> {
                this.eatChar()
                // This could overflow... if your integer is gigabytes long.
                // Ignore that possibility.
                exponent += 1
            }
            46u.toUByte() -> {
                return this.parseDecimal(positive, significand, exponent)
            }
            101u.toUByte(), 69u.toUByte() -> {
                return this.parseExponent(positive, significand, exponent)
            }
            else -> {
                return this.f64FromParts(positive, significand, exponent)
            }
        }
    }
}

public fun <R : Read<*>> Deserializer<R>.parseDecimalOverflow(positive: Boolean, significand: ULong, exponent: Int): Result<Double> {
    // The next multiply/add would overflow, so just ignore all further
    // digits.
    while (run {
        val matchVal = this.peekOrNull()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    } in 48u.toUByte()..57u.toUByte()) {
        this.eatChar()
    }
    return when (run {
        val matchVal2 = this.peekOrNull()
        when (matchVal2) { is RustResult.Ok -> {
            val value2 = matchVal2.okValue()
            value2
        }; is RustResult.Err -> {
            val err2 = matchVal2.errValue()
            return Result.Result.Err(err2)
        } }
    }) {
        101u.toUByte(), 69u.toUByte() -> this.parseExponent(positive, significand, exponent)
        else -> this.f64FromParts(positive, significand, exponent)
    }
}

// This cold code should not be inlined into the middle of the hot
// exponent-parsing loop above.
public fun <R : Read<*>> Deserializer<R>.parseExponentOverflow(positive: Boolean, zeroSignificand: Boolean, positiveExp: Boolean): Result<Double> {
    // Error instead of +/- infinity.
    if (!zeroSignificand && positiveExp) {
        return RustResult.Err<Double, Error>(this.error(ErrorCode.NumberOutOfRange))
    }
    while (run {
        val matchVal = this.peekOrNull()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    } in 48u.toUByte()..57u.toUByte()) {
        this.eatChar()
    }
    return RustResult.Ok<Double, Error>(if (positive) {
        0.0
    } else {
        -0.0
    })
}

public fun <R : Read<*>> Deserializer<R>.parseAnySignedNumber(): Result<ParserNumber> {
    val peek =
        when (val matchVal1 = run {
            val matchVal = this.peek()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<ParserNumber, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal1
                b
            }
        }
    val value1 =
        when (peek) {
            45u.toUByte() -> {
                this.eatChar()
                this.parseAnyNumber(false)
            }
            in 48u.toUByte()..57u.toUByte() -> this.parseAnyNumber(true)
            else -> RustResult.Err<ParserNumber, Error>(this.peekError(ErrorCode.InvalidNumber))
        }
    val value3 =
        when (run {
            val matchVal2 = this.peek()
            when (matchVal2) { is RustResult.Ok -> {
                val value2 = matchVal2.okValue()
                value2
            }; is RustResult.Err -> {
                val err1 = matchVal2.errValue()
                return Result.Result.Err(err1)
            } }
        }) {
            null -> value1
            else -> RustResult.Err<ParserNumber, Error>(this.peekError(ErrorCode.InvalidNumber))
        }
    return when (value3) { is RustResult.Ok -> {
        val value4 = value3.okValue()
        RustResult.Ok<ParserNumber, Error>(value4)
    }; is RustResult.Err -> {
        val err2 = value3.errValue()
        RustResult.Err<ParserNumber, Error>(this.fixPosition(err2))
    } }
}

public fun <R : Read<*>> Deserializer<R>.parseAnyNumber(positive: Boolean): Result<ParserNumber> = this.parseInteger(positive)

public fun <R : Read<*>> Deserializer<R>.scanOrEof(buf: RustAllocString): Result<UByte> {
    return when (val matchVal1 = run {
        val matchVal = this.nextChar()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        null -> RustResult.Err<UByte, Error>(this.error(ErrorCode.EofWhileParsingValue))
        else -> {
            val b = matchVal1
            buf.push(b.toInt().toChar())
            RustResult.Ok<UByte, Error>(b)
        }
    }
}

public fun <R : Read<*>> Deserializer<R>.scanInteger(buf: RustAllocString): Result<Unit> {
    return when (run {
        val matchVal = this.scanOrEof(buf)
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        48u.toUByte() -> {
            // There can be only one leading '0'.
            when (run {
                val matchVal1 = this.peekOrNull()
                when (matchVal1) { is RustResult.Ok -> {
                    val value1 = matchVal1.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err1 = matchVal1.errValue()
                    return Result.Result.Err(err1)
                } }
            }) {
                in 48u.toUByte()..57u.toUByte() -> RustResult.Err<Unit, Error>(this.peekError(ErrorCode.InvalidNumber))
                else -> this.scanNumber(buf)
            }
        }
        in 49u.toUByte()..57u.toUByte() -> while (true) {
            when (val matchVal3 = run {
                val matchVal2 = this.peekOrNull()
                when (matchVal2) { is RustResult.Ok -> {
                    val value2 = matchVal2.okValue()
                    value2
                }; is RustResult.Err -> {
                    val err2 = matchVal2.errValue()
                    return Result.Result.Err(err2)
                } }
            }) {
                in 48u.toUByte()..57u.toUByte() -> {
                    val c = matchVal3
                    this.eatChar()
                    buf.push(c.toInt().toChar())
                }
                else -> {
                    return this.scanNumber(buf)
                }
            }
        }
        else -> RustResult.Err<Unit, Error>(this.error(ErrorCode.InvalidNumber))
    }
}

public fun <R : Read<*>> Deserializer<R>.scanNumber(buf: RustAllocString): Result<Unit> {
    return when (run {
        val matchVal = this.peekOrNull()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        46u.toUByte() -> this.scanDecimal(buf)
        101u.toUByte(), 69u.toUByte() -> this.scanExponent(buf)
        else -> RustResult.Ok<Unit, Error>(Unit)
    }
}

public fun <R : Read<*>> Deserializer<R>.scanDecimal(buf: RustAllocString): Result<Unit> {
    this.eatChar()
    buf.push('.')
    var atLeastOneDigit = false
    while (true) {
        val matchVal1 = run {
            val matchVal = this.peekOrNull()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
        if (!(matchVal1 in 48u.toUByte()..57u.toUByte())) break
        val c = matchVal1
        this.eatChar()
        buf.push(c.toInt().toChar())
        atLeastOneDigit = true
    }
    if (!atLeastOneDigit) {
        when (run {
            val matchVal2 = this.peek()
            when (matchVal2) { is RustResult.Ok -> {
                val value1 = matchVal2.okValue()
                value1
            }; is RustResult.Err -> {
                val err1 = matchVal2.errValue()
                return Result.Result.Err(err1)
            } }
        }) {
            null -> { return RustResult.Err<Unit, Error>(this.peekError(ErrorCode.EofWhileParsingValue)) }
            else -> { return RustResult.Err<Unit, Error>(this.peekError(ErrorCode.InvalidNumber)) }
        }
    }
    return when (run {
        val matchVal4 = this.peekOrNull()
        when (matchVal4) { is RustResult.Ok -> {
            val value2 = matchVal4.okValue()
            value2
        }; is RustResult.Err -> {
            val err2 = matchVal4.errValue()
            return Result.Result.Err(err2)
        } }
    }) {
        101u.toUByte(), 69u.toUByte() -> this.scanExponent(buf)
        else -> RustResult.Ok<Unit, Error>(Unit)
    }
}

public fun <R : Read<*>> Deserializer<R>.scanExponent(buf: RustAllocString): Result<Unit> {
    this.eatChar()
    buf.push('e')
    when (run {
        val matchVal = this.peekOrNull()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        43u.toUByte() -> {
            this.eatChar()
            buf.push('+')
        }
        45u.toUByte() -> {
            this.eatChar()
            buf.push('-')
        }
        else -> {
            buf.push('+')
        }
    }
    // Make sure a digit follows the exponent place.
    when (run {
        val matchVal1 = this.scanOrEof(buf)
        when (matchVal1) { is RustResult.Ok -> {
            val value1 = matchVal1.okValue()
            value1
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }) {
        in 48u.toUByte()..57u.toUByte() -> {}
        else -> {
            return RustResult.Err<Unit, Error>(this.error(ErrorCode.InvalidNumber))
        }
    }
    while (true) {
        val matchVal3 = run {
            val matchVal2 = this.peekOrNull()
            when (matchVal2) { is RustResult.Ok -> {
                val value2 = matchVal2.okValue()
                value2
            }; is RustResult.Err -> {
                val err2 = matchVal2.errValue()
                return Result.Result.Err(err2)
            } }
        }
        if (!(matchVal3 in 48u.toUByte()..57u.toUByte())) break
        val c = matchVal3
        this.eatChar()
        buf.push(c.toInt().toChar())
    }
    return RustResult.Ok<Unit, Error>(Unit)
}

public fun <R : Read<*>> Deserializer<R>.parseObjectColon(): Result<Unit> {
    return run {
        val matchVal1 = run {
        val matchVal = this.parseWhitespace()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
        when {
            matchVal1 != null && matchVal1 == 58u.toUByte() -> {
                this.eatChar()
                RustResult.Ok<Unit, Error>(Unit)
            }
            matchVal1 != null -> RustResult.Err<Unit, Error>(this.peekError(ErrorCode.ExpectedColon))
            else -> RustResult.Err<Unit, Error>(this.peekError(ErrorCode.EofWhileParsingObject))
        }
    }
}

public fun <R : Read<*>> Deserializer<R>.endSeq(): Result<Unit> {
    return run {
        val matchVal1 = run {
        val matchVal = this.parseWhitespace()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
        when {
            matchVal1 != null && matchVal1 == 93u.toUByte() -> {
                this.eatChar()
                RustResult.Ok<Unit, Error>(Unit)
            }
            matchVal1 != null && matchVal1 == 44u.toUByte() -> {
                this.eatChar()
                run {
                    val matchVal2 = this.parseWhitespace()
                    when {
                        matchVal2 is RustResult.Ok && matchVal2.okValue() != null && matchVal2.okValue() == 93u.toUByte() -> RustResult.Err<Unit, Error>(this.peekError(ErrorCode.TrailingComma))
                        else -> RustResult.Err<Unit, Error>(this.peekError(ErrorCode.TrailingCharacters))
                    }
                }
            }
            matchVal1 != null -> RustResult.Err<Unit, Error>(this.peekError(ErrorCode.TrailingCharacters))
            else -> RustResult.Err<Unit, Error>(this.peekError(ErrorCode.EofWhileParsingList))
        }
    }
}

public fun <R : Read<*>> Deserializer<R>.endMap(): Result<Unit> {
    return run {
        val matchVal1 = run {
        val matchVal = this.parseWhitespace()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
        when {
            matchVal1 != null && matchVal1 == 125u.toUByte() -> {
                this.eatChar()
                RustResult.Ok<Unit, Error>(Unit)
            }
            matchVal1 != null && matchVal1 == 44u.toUByte() -> RustResult.Err<Unit, Error>(this.peekError(ErrorCode.TrailingComma))
            matchVal1 != null -> RustResult.Err<Unit, Error>(this.peekError(ErrorCode.TrailingCharacters))
            else -> RustResult.Err<Unit, Error>(this.peekError(ErrorCode.EofWhileParsingObject))
        }
    }
}

public fun <R : Read<*>> Deserializer<R>.ignoreValue(): Result<Unit> {
    this.scratch.clear()
    var enclosing = null
    while (true) {
        val peek =
            when (val matchVal1 = run {
                val matchVal = this.parseWhitespace()
                when (matchVal) { is RustResult.Ok -> {
                    val value = matchVal.okValue()
                    value
                }; is RustResult.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }) {
                null -> {
                    return RustResult.Err<Unit, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
                }
                else -> {
                    val b = matchVal1
                    b
                }
            }
        var frame1 =
            when (peek) {
                110u.toUByte() -> {
                    this.eatChar()
                    run {
                        val matchVal2 = this.parseIdent("ull".encodeToByteArray().map { it.toUByte() })
                        when (matchVal2) { is RustResult.Ok -> {
                            val value1 = matchVal2.okValue()
                            value1
                        }; is RustResult.Err -> {
                            val err1 = matchVal2.errValue()
                            return Result.Result.Err(err1)
                        } }
                    }
                    null
                }
                116u.toUByte() -> {
                    this.eatChar()
                    run {
                        val matchVal3 = this.parseIdent("rue".encodeToByteArray().map { it.toUByte() })
                        when (matchVal3) { is RustResult.Ok -> {
                            val value2 = matchVal3.okValue()
                            value2
                        }; is RustResult.Err -> {
                            val err2 = matchVal3.errValue()
                            return Result.Result.Err(err2)
                        } }
                    }
                    null
                }
                102u.toUByte() -> {
                    this.eatChar()
                    run {
                        val matchVal4 = this.parseIdent("alse".encodeToByteArray().map { it.toUByte() })
                        when (matchVal4) { is RustResult.Ok -> {
                            val value3 = matchVal4.okValue()
                            value3
                        }; is RustResult.Err -> {
                            val err3 = matchVal4.errValue()
                            return Result.Result.Err(err3)
                        } }
                    }
                    null
                }
                45u.toUByte() -> {
                    this.eatChar()
                    run {
                        val matchVal5 = this.ignoreInteger()
                        when (matchVal5) { is RustResult.Ok -> {
                            val value4 = matchVal5.okValue()
                            value4
                        }; is RustResult.Err -> {
                            val err4 = matchVal5.errValue()
                            return Result.Result.Err(err4)
                        } }
                    }
                    null
                }
                in 48u.toUByte()..57u.toUByte() -> {
                    run {
                        val matchVal6 = this.ignoreInteger()
                        when (matchVal6) { is RustResult.Ok -> {
                            val value5 = matchVal6.okValue()
                            value5
                        }; is RustResult.Err -> {
                            val err5 = matchVal6.errValue()
                            return Result.Result.Err(err5)
                        } }
                    }
                    null
                }
                34u.toUByte() -> {
                    this.eatChar()
                    run {
                        val matchVal7 = this.read.ignoreStr()
                        when (matchVal7) { is RustResult.Ok -> {
                            val value6 = matchVal7.okValue()
                            value6
                        }; is RustResult.Err -> {
                            val err6 = matchVal7.errValue()
                            return Result.Result.Err(err6)
                        } }
                    }
                    null
                }
                91u.toUByte(), 123u.toUByte() -> {
                    val frame = peek
                    this.scratch.extend(enclosing.also { enclosing = null })
                    this.eatChar()
                    frame
                }
                else -> { return RustResult.Err<Unit, Error>(this.peekError(ErrorCode.ExpectedSomeValue)) }
            }
        var (acceptComma, frame5) =
            when (frame1) {
                null -> when (val matchVal8 = enclosing.also { enclosing = null }) {
                    null -> when (val matchVal9 = this.scratch.pop()) {
                        null -> { return RustResult.Ok<Unit, Error>(Unit) }
                        else -> {
                            val frame2 = matchVal9
                            Pair(true, frame2)
                        }
                    }
                    else -> {
                        val frame3 = matchVal8
                        Pair(true, frame3)
                    }
                }
                else -> {
                    val frame4 = frame1
                    Pair(false, frame4)
                }
            }
        while (true) {
            run {
                val matchVal11 = run {
                val matchVal10 = this.parseWhitespace()
                when (matchVal10) { is RustResult.Ok -> {
                    val value7 = matchVal10.okValue()
                    value7
                }; is RustResult.Err -> {
                    val err7 = matchVal10.errValue()
                    return Result.Result.Err(err7)
                } }
            }
                when {
                    matchVal11 != null && matchVal11 == 44u.toUByte() && acceptComma -> {
                        this.eatChar()
                        break
                    }
                    matchVal11 != null && matchVal11 == 93u.toUByte() && frame5 == 91u.toUByte() -> {}
                    matchVal11 != null && matchVal11 == 125u.toUByte() && frame5 == 123u.toUByte() -> {}
                    matchVal11 != null -> {
                        if (acceptComma) {
                            return RustResult.Err<Unit, Error>(this.peekError(when (frame5) {
                                91u.toUByte() -> ErrorCode.ExpectedListCommaOrEnd
                                123u.toUByte() -> ErrorCode.ExpectedObjectCommaOrEnd
                                else -> error("unreachable")
                            }))
                        } else {
                            break
                        }
                    }
                    else -> {
                        return RustResult.Err<Unit, Error>(this.peekError(when (frame5) {
                            91u.toUByte() -> ErrorCode.EofWhileParsingList
                            123u.toUByte() -> ErrorCode.EofWhileParsingObject
                            else -> error("unreachable")
                        }))
                    }
                }
            }
            this.eatChar()
            frame5 = when (val matchVal12 = this.scratch.pop()) {
                null -> { return RustResult.Ok<Unit, Error>(Unit) }
                else -> {
                    val frame6 = matchVal12
                    frame6
                }
            }
            acceptComma = true
        }
        if (frame5 == 123u.toUByte()) {
            run {
                val matchVal14 = run {
                val matchVal13 = this.parseWhitespace()
                when (matchVal13) { is RustResult.Ok -> {
                    val value8 = matchVal13.okValue()
                    value8
                }; is RustResult.Err -> {
                    val err8 = matchVal13.errValue()
                    return Result.Result.Err(err8)
                } }
            }
                when {
                    matchVal14 != null && matchVal14 == 34u.toUByte() -> this.eatChar()
                    matchVal14 != null -> { return RustResult.Err<Unit, Error>(this.peekError(ErrorCode.KeyMustBeAString)) }
                    else -> { return RustResult.Err<Unit, Error>(this.peekError(ErrorCode.EofWhileParsingObject)) }
                }
            }
            run {
                val matchVal15 = this.read.ignoreStr()
                when (matchVal15) { is RustResult.Ok -> {
                    val value9 = matchVal15.okValue()
                    value9
                }; is RustResult.Err -> {
                    val err9 = matchVal15.errValue()
                    return Result.Result.Err(err9)
                } }
            }
            run {
                val matchVal17 = run {
                val matchVal16 = this.parseWhitespace()
                when (matchVal16) { is RustResult.Ok -> {
                    val value10 = matchVal16.okValue()
                    value10
                }; is RustResult.Err -> {
                    val err10 = matchVal16.errValue()
                    return Result.Result.Err(err10)
                } }
            }
                when {
                    matchVal17 != null && matchVal17 == 58u.toUByte() -> this.eatChar()
                    matchVal17 != null -> { return RustResult.Err<Unit, Error>(this.peekError(ErrorCode.ExpectedColon)) }
                    else -> { return RustResult.Err<Unit, Error>(this.peekError(ErrorCode.EofWhileParsingObject)) }
                }
            }
        }
        enclosing = Option.Some<UByte?>(frame5)
    }
}

public fun <R : Read<*>> Deserializer<R>.ignoreInteger(): Result<Unit> {
    when (run {
        val matchVal = this.nextCharOrNull()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        48u.toUByte() -> {
            // There can be only one leading '0'.
            if (run {
                val matchVal1 = this.peekOrNull()
                when (matchVal1) { is RustResult.Ok -> {
                    val value1 = matchVal1.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err1 = matchVal1.errValue()
                    return Result.Result.Err(err1)
                } }
            } in 48u.toUByte()..57u.toUByte()) {
                return RustResult.Err<Unit, Error>(this.peekError(ErrorCode.InvalidNumber))
            }
        }
        in 49u.toUByte()..57u.toUByte() -> {
            while (run {
                val matchVal3 = this.peekOrNull()
                when (matchVal3) { is RustResult.Ok -> {
                    val value3 = matchVal3.okValue()
                    value3
                }; is RustResult.Err -> {
                    val err3 = matchVal3.errValue()
                    return Result.Result.Err(err3)
                } }
            } in 48u.toUByte()..57u.toUByte()) {
                this.eatChar()
            }
        }
        else -> {
            return RustResult.Err<Unit, Error>(this.error(ErrorCode.InvalidNumber))
        }
    }
    return when (run {
        val matchVal5 = this.peekOrNull()
        when (matchVal5) { is RustResult.Ok -> {
            val value5 = matchVal5.okValue()
            value5
        }; is RustResult.Err -> {
            val err5 = matchVal5.errValue()
            return Result.Result.Err(err5)
        } }
    }) {
        46u.toUByte() -> this.ignoreDecimal()
        101u.toUByte(), 69u.toUByte() -> this.ignoreExponent()
        else -> RustResult.Ok<Unit, Error>(Unit)
    }
}

public fun <R : Read<*>> Deserializer<R>.ignoreDecimal(): Result<Unit> {
    this.eatChar()
    var atLeastOneDigit = false
    while (run {
        val matchVal = this.peekOrNull()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    } in 48u.toUByte()..57u.toUByte()) {
        this.eatChar()
        atLeastOneDigit = true
    }
    if (!atLeastOneDigit) {
        return RustResult.Err<Unit, Error>(this.peekError(ErrorCode.InvalidNumber))
    }
    return when (run {
        val matchVal2 = this.peekOrNull()
        when (matchVal2) { is RustResult.Ok -> {
            val value2 = matchVal2.okValue()
            value2
        }; is RustResult.Err -> {
            val err2 = matchVal2.errValue()
            return Result.Result.Err(err2)
        } }
    }) {
        101u.toUByte(), 69u.toUByte() -> this.ignoreExponent()
        else -> RustResult.Ok<Unit, Error>(Unit)
    }
}

public fun <R : Read<*>> Deserializer<R>.ignoreExponent(): Result<Unit> {
    this.eatChar()
    when (run {
        val matchVal = this.peekOrNull()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        43u.toUByte(), 45u.toUByte() -> this.eatChar()
        else -> {}
    }
    // Make sure a digit follows the exponent place.
    when (run {
        val matchVal1 = this.nextCharOrNull()
        when (matchVal1) { is RustResult.Ok -> {
            val value1 = matchVal1.okValue()
            value1
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }) {
        in 48u.toUByte()..57u.toUByte() -> {}
        else -> {
            return RustResult.Err<Unit, Error>(this.error(ErrorCode.InvalidNumber))
        }
    }
    while (run {
        val matchVal2 = this.peekOrNull()
        when (matchVal2) { is RustResult.Ok -> {
            val value2 = matchVal2.okValue()
            value2
        }; is RustResult.Err -> {
            val err2 = matchVal2.errValue()
            return Result.Result.Err(err2)
        } }
    } in 48u.toUByte()..57u.toUByte()) {
        this.eatChar()
    }
    return RustResult.Ok<Unit, Error>(Unit)
}

public fun fromStrNumber(s: String): RustResult<Number, Error> = Deserializer.fromStr(s.asStr()).parseAnySignedNumber().map(Into::into)

public var POW10: DoubleArray = doubleArrayOf(1e000, 1e001, 1e002, 1e003, 1e004, 1e005, 1e006, 1e007, 1e008, 1e009, 1e010, 1e011, 1e012, 1e013, 1e014, 1e015, 1e016, 1e017, 1e018, 1e019, 1e020, 1e021, 1e022, 1e023, 1e024, 1e025, 1e026, 1e027, 1e028, 1e029, 1e030, 1e031, 1e032, 1e033, 1e034, 1e035, 1e036, 1e037, 1e038, 1e039, 1e040, 1e041, 1e042, 1e043, 1e044, 1e045, 1e046, 1e047, 1e048, 1e049, 1e050, 1e051, 1e052, 1e053, 1e054, 1e055, 1e056, 1e057, 1e058, 1e059, 1e060, 1e061, 1e062, 1e063, 1e064, 1e065, 1e066, 1e067, 1e068, 1e069, 1e070, 1e071, 1e072, 1e073, 1e074, 1e075, 1e076, 1e077, 1e078, 1e079, 1e080, 1e081, 1e082, 1e083, 1e084, 1e085, 1e086, 1e087, 1e088, 1e089, 1e090, 1e091, 1e092, 1e093, 1e094, 1e095, 1e096, 1e097, 1e098, 1e099, 1e100, 1e101, 1e102, 1e103, 1e104, 1e105, 1e106, 1e107, 1e108, 1e109, 1e110, 1e111, 1e112, 1e113, 1e114, 1e115, 1e116, 1e117, 1e118, 1e119, 1e120, 1e121, 1e122, 1e123, 1e124, 1e125, 1e126, 1e127, 1e128, 1e129, 1e130, 1e131, 1e132, 1e133, 1e134, 1e135, 1e136, 1e137, 1e138, 1e139, 1e140, 1e141, 1e142, 1e143, 1e144, 1e145, 1e146, 1e147, 1e148, 1e149, 1e150, 1e151, 1e152, 1e153, 1e154, 1e155, 1e156, 1e157, 1e158, 1e159, 1e160, 1e161, 1e162, 1e163, 1e164, 1e165, 1e166, 1e167, 1e168, 1e169, 1e170, 1e171, 1e172, 1e173, 1e174, 1e175, 1e176, 1e177, 1e178, 1e179, 1e180, 1e181, 1e182, 1e183, 1e184, 1e185, 1e186, 1e187, 1e188, 1e189, 1e190, 1e191, 1e192, 1e193, 1e194, 1e195, 1e196, 1e197, 1e198, 1e199, 1e200, 1e201, 1e202, 1e203, 1e204, 1e205, 1e206, 1e207, 1e208, 1e209, 1e210, 1e211, 1e212, 1e213, 1e214, 1e215, 1e216, 1e217, 1e218, 1e219, 1e220, 1e221, 1e222, 1e223, 1e224, 1e225, 1e226, 1e227, 1e228, 1e229, 1e230, 1e231, 1e232, 1e233, 1e234, 1e235, 1e236, 1e237, 1e238, 1e239, 1e240, 1e241, 1e242, 1e243, 1e244, 1e245, 1e246, 1e247, 1e248, 1e249, 1e250, 1e251, 1e252, 1e253, 1e254, 1e255, 1e256, 1e257, 1e258, 1e259, 1e260, 1e261, 1e262, 1e263, 1e264, 1e265, 1e266, 1e267, 1e268, 1e269, 1e270, 1e271, 1e272, 1e273, 1e274, 1e275, 1e276, 1e277, 1e278, 1e279, 1e280, 1e281, 1e282, 1e283, 1e284, 1e285, 1e286, 1e287, 1e288, 1e289, 1e290, 1e291, 1e292, 1e293, 1e294, 1e295, 1e296, 1e297, 1e298, 1e299, 1e300, 1e301, 1e302, 1e303, 1e304, 1e305, 1e306, 1e307, 1e308)

public fun <R : Read<*>, V> Deserializer<R>.deserializeAny(visitor: V): Result<Value> where V : Visitor {
    val peek =
        when (val matchVal1 = run {
            val matchVal = this.parseWhitespace()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<Value, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal1
                b
            }
        }
    val value7 =
        when (peek) {
            110u.toUByte() -> {
                this.eatChar()
                run {
                    val matchVal2 = this.parseIdent("ull".encodeToByteArray().map { it.toUByte() })
                    when (matchVal2) { is RustResult.Ok -> {
                        val value1 = matchVal2.okValue()
                        value1
                    }; is RustResult.Err -> {
                        val err1 = matchVal2.errValue()
                        return Result.Result.Err(err1)
                    } }
                }
                visitor.visitUnit()
            }
            116u.toUByte() -> {
                this.eatChar()
                run {
                    val matchVal3 = this.parseIdent("rue".encodeToByteArray().map { it.toUByte() })
                    when (matchVal3) { is RustResult.Ok -> {
                        val value2 = matchVal3.okValue()
                        value2
                    }; is RustResult.Err -> {
                        val err2 = matchVal3.errValue()
                        return Result.Result.Err(err2)
                    } }
                }
                visitor.visitBool(true)
            }
            102u.toUByte() -> {
                this.eatChar()
                run {
                    val matchVal4 = this.parseIdent("alse".encodeToByteArray().map { it.toUByte() })
                    when (matchVal4) { is RustResult.Ok -> {
                        val value3 = matchVal4.okValue()
                        value3
                    }; is RustResult.Err -> {
                        val err3 = matchVal4.errValue()
                        return Result.Result.Err(err3)
                    } }
                }
                visitor.visitBool(false)
            }
            45u.toUByte() -> {
                this.eatChar()
                run {
                    val matchVal5 = this.parseAnyNumber(false)
                    when (matchVal5) { is RustResult.Ok -> {
                        val value4 = matchVal5.okValue()
                        value4
                    }; is RustResult.Err -> {
                        val err4 = matchVal5.errValue()
                        return Result.Result.Err(err4)
                    } }
                }.visit(visitor)
            }
            in 48u.toUByte()..57u.toUByte() -> run {
                val matchVal6 = this.parseAnyNumber(true)
                when (matchVal6) { is RustResult.Ok -> {
                    val value5 = matchVal6.okValue()
                    value5
                }; is RustResult.Err -> {
                    val err5 = matchVal6.errValue()
                    return Result.Result.Err(err5)
                } }
            }.visit(visitor)
            34u.toUByte() -> {
                this.eatChar()
                this.scratch.clear()
                when (val matchVal8 = run {
                    val matchVal7 = this.read.parseStr(this.scratch)
                    when (matchVal7) { is RustResult.Ok -> {
                        val value6 = matchVal7.okValue()
                        value6
                    }; is RustResult.Err -> {
                        val err6 = matchVal7.errValue()
                        return Result.Result.Err(err6)
                    } }
                }) {
                    is Reference.Borrowed -> {
                        val (s) = matchVal8
                        visitor.visitBorrowedStr(s)
                    }
                    is Reference.Copied -> {
                        val (s1) = matchVal8
                        visitor.visitStr(s1)
                    }
                }
            }
            91u.toUByte() -> {
                if (!this.disableRecursionLimit) {
                    this.remainingDepth -= 1u.toUByte()
                    if (this.remainingDepth == 0u.toUByte()) {
                        return RustResult.Err<Value, Error>(this.peekError(ErrorCode.RecursionLimitExceeded))
                    }
                }
                this.eatChar()
                val ret = visitor.visitSeq(SeqAccess.new(this))
                if (!this.disableRecursionLimit) {
                    this.remainingDepth += 1u.toUByte()
                }
                run {
                    val matchVal9 = Pair(ret, this.endSeq())
                    when {
                        matchVal9.first is RustResult.Ok && matchVal9.second is RustResult.Ok -> {
                            val ret1 = (matchVal9.first as RustResult.Ok<*, *>).okValue()
                            RustResult.Ok<Value, Error>(ret1)
                        }
                        matchVal9.first is RustResult.Err -> {
                            val err7 = (matchVal9.first as RustResult.Err<*, *>).errValue()
                            RustResult.Err<Value, Error>(err7)
                        }
                        else -> {
                            val err8 = matchVal9.second.errValue()
                            RustResult.Err<Value, Error>(err8)
                        }
                    }
                }
            }
            123u.toUByte() -> {
                if (!this.disableRecursionLimit) {
                    this.remainingDepth -= 1u.toUByte()
                    if (this.remainingDepth == 0u.toUByte()) {
                        return RustResult.Err<Value, Error>(this.peekError(ErrorCode.RecursionLimitExceeded))
                    }
                }
                this.eatChar()
                val ret2 = visitor.visitMap(MapAccess.new(this))
                if (!this.disableRecursionLimit) {
                    this.remainingDepth += 1u.toUByte()
                }
                run {
                    val matchVal10 = Pair(ret2, this.endMap())
                    when {
                        matchVal10.first is RustResult.Ok && matchVal10.second is RustResult.Ok -> {
                            val ret3 = (matchVal10.first as RustResult.Ok<*, *>).okValue()
                            RustResult.Ok<Value, Error>(ret3)
                        }
                        matchVal10.first is RustResult.Err -> {
                            val err9 = (matchVal10.first as RustResult.Err<*, *>).errValue()
                            RustResult.Err<Value, Error>(err9)
                        }
                        else -> {
                            val err10 = matchVal10.second.errValue()
                            RustResult.Err<Value, Error>(err10)
                        }
                    }
                }
            }
            else -> RustResult.Err<Value, Error>(this.peekError(ErrorCode.ExpectedSomeValue))
        }
    return when (value7) { is RustResult.Ok -> {
        val value8 = value7.okValue()
        RustResult.Ok<Value, Error>(value8)
    }; is RustResult.Err -> {
        val err11 = value7.errValue()
        RustResult.Err<Value, Error>(this.fixPosition(err11))
    } }
}

public fun <R : Read<*>, V> Deserializer<R>.deserializeBool(visitor: V): Result<Value> where V : Visitor {
    val peek =
        when (val matchVal1 = run {
            val matchVal = this.parseWhitespace()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<Value, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal1
                b
            }
        }
    val value3 =
        when (peek) {
            116u.toUByte() -> {
                this.eatChar()
                run {
                    val matchVal2 = this.parseIdent("rue".encodeToByteArray().map { it.toUByte() })
                    when (matchVal2) { is RustResult.Ok -> {
                        val value1 = matchVal2.okValue()
                        value1
                    }; is RustResult.Err -> {
                        val err1 = matchVal2.errValue()
                        return Result.Result.Err(err1)
                    } }
                }
                visitor.visitBool(true)
            }
            102u.toUByte() -> {
                this.eatChar()
                run {
                    val matchVal3 = this.parseIdent("alse".encodeToByteArray().map { it.toUByte() })
                    when (matchVal3) { is RustResult.Ok -> {
                        val value2 = matchVal3.okValue()
                        value2
                    }; is RustResult.Err -> {
                        val err2 = matchVal3.errValue()
                        return Result.Result.Err(err2)
                    } }
                }
                visitor.visitBool(false)
            }
            else -> RustResult.Err<Value, Error>(this.peekInvalidType(visitor))
        }
    return when (value3) { is RustResult.Ok -> {
        val value4 = value3.okValue()
        RustResult.Ok<Value, Error>(value4)
    }; is RustResult.Err -> {
        val err3 = value3.errValue()
        RustResult.Err<Value, Error>(this.fixPosition(err3))
    } }
}

public fun <R : Read<*>, V> Deserializer<R>.deserializeI8(visitor: V): Result<Value> where V : Visitor = this.deserializeNumber(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeI16(visitor: V): Result<Value> where V : Visitor = this.deserializeNumber(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeI32(visitor: V): Result<Value> where V : Visitor = this.deserializeNumber(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeI64(visitor: V): Result<Value> where V : Visitor = this.deserializeNumber(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeU8(visitor: V): Result<Value> where V : Visitor = this.deserializeNumber(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeU16(visitor: V): Result<Value> where V : Visitor = this.deserializeNumber(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeU32(visitor: V): Result<Value> where V : Visitor = this.deserializeNumber(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeU64(visitor: V): Result<Value> where V : Visitor = this.deserializeNumber(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeF32(visitor: V): Result<Value> where V : Visitor = this.deserializeNumber(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeF64(visitor: V): Result<Value> where V : Visitor = this.deserializeNumber(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeI128(visitor: V): Result<Value> where V : Visitor = this.doDeserializeI128(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeU128(visitor: V): Result<Value> where V : Visitor = this.doDeserializeU128(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeChar(visitor: V): Result<Value> where V : Visitor = this.deserializeStr(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeStr(visitor: V): Result<Value> where V : Visitor {
    val peek =
        when (val matchVal1 = run {
            val matchVal = this.parseWhitespace()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<Value, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal1
                b
            }
        }
    val value2 =
        when (peek) {
            34u.toUByte() -> {
                this.eatChar()
                this.scratch.clear()
                when (val matchVal3 = run {
                    val matchVal2 = this.read.parseStr(this.scratch)
                    when (matchVal2) { is RustResult.Ok -> {
                        val value1 = matchVal2.okValue()
                        value1
                    }; is RustResult.Err -> {
                        val err1 = matchVal2.errValue()
                        return Result.Result.Err(err1)
                    } }
                }) {
                    is Reference.Borrowed -> {
                        val (s) = matchVal3
                        visitor.visitBorrowedStr(s)
                    }
                    is Reference.Copied -> {
                        val (s1) = matchVal3
                        visitor.visitStr(s1)
                    }
                }
            }
            else -> RustResult.Err<Value, Error>(this.peekInvalidType(visitor))
        }
    return when (value2) { is RustResult.Ok -> {
        val value3 = value2.okValue()
        RustResult.Ok<Value, Error>(value3)
    }; is RustResult.Err -> {
        val err2 = value2.errValue()
        RustResult.Err<Value, Error>(this.fixPosition(err2))
    } }
}

public fun <R : Read<*>, V> Deserializer<R>.deserializeString(visitor: V): Result<Value> where V : Visitor = this.deserializeStr(visitor)

/**
 * Parses a JSON string as bytes. Note that this function does not check
 * whether the bytes represent a valid UTF-8 string.
 *
 * The relevant part of the JSON specification is Section 8.2 of [RFC
 * 7159]:
 *
 * > When all the strings represented in a JSON text are composed entirely
 * > of Unicode characters (however escaped), then that JSON text is
 * > interoperable in the sense that all software implementations that
 * > parse it will agree on the contents of names and of string values in
 * > objects and arrays.
 * >
 * > However, the ABNF in this specification allows member names and string
 * > values to contain bit sequences that cannot encode Unicode characters;
 * > for example, "\uDEAD" (a single unpaired UTF-16 surrogate). Instances
 * > of this have been observed, for example, when a library truncates a
 * > UTF-16 string without checking whether the truncation split a
 * > surrogate pair.  The behavior of software that receives JSON texts
 * > containing such values is unpredictable; for example, implementations
 * > might return different values for the length of a string value or even
 * > suffer fatal runtime exceptions.
 *
 * [RFC 7159]: https://tools.ietf.org/html/rfc7159
 *
 * The behavior of serdeJson is specified to fail on non-UTF-8 strings
 * when deserializing into Rust UTF-8 string types such as String, and
 * succeed with the bytes representing the [WTF-8] encoding of code points
 * when deserializing using this method.
 *
 * [WTF-8]: https://simonsapin.github.io/wtf-8
 *
 * Escape sequences are processed as usual, and for `\uXXXX` escapes it is
 * still checked if the hex number represents a valid Unicode code point.
 *
 * # Examples
 *
 * You can use this to parse JSON strings containing invalid UTF-8 bytes,
 * or unpaired surrogates.
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.core.result.Result
 * import serdebytes.ByteBuf
 * import serdejson.Error
 * import serdejson.fromSlice
 *
 * fun lookAtBytes(): Result<Unit, Error> {
 *     val jsonData = "\"some bytes: å\u0000å\"".encodeToByteArray()
 *     val bytes: ByteBuf = when (val tryResult = fromSlice(jsonData)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
 *     check(229u.toUByte() == bytes[12])
 *     check(0u.toUByte() == bytes[13])
 *     check(229u.toUByte() == bytes[14])
 *     return Result.Ok<Unit, Error>(Unit)
 * }
 * return Result.Ok<Unit, Error>(Unit)
 * ```
 *
 * Backslash escape sequences like `\n` are still interpreted and required
 * to be valid. `\u` escape sequences are required to represent a valid
 * Unicode code point or lone surrogate.
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.core.result.Result
 * import serdebytes.ByteBuf
 * import serdejson.Error
 * import serdejson.fromSlice
 *
 * fun lookAtBytes(): Result<Unit, Error> {
 *     val jsonData = "\"lone surrogate: \\uD801\"".encodeToByteArray()
 *     val bytes: ByteBuf = when (val tryResult = fromSlice(jsonData)) { is Result.Ok -> tryResult.okValue(); is Result.Err -> return Result.Err<Unit, Error>(tryResult.errValue()) }
 *     val expected = "lone surrogate: í ".encodeToByteArray()
 *     check(expected == bytes.asSlice())
 *     return Result.Ok<Unit, Error>(Unit)
 * }
 * return Result.Ok<Unit, Error>(Unit)
 * ```
 */
public fun <R : Read<*>, V> Deserializer<R>.deserializeBytes(visitor: V): Result<Value> where V : Visitor {
    val peek =
        when (val matchVal1 = run {
            val matchVal = this.parseWhitespace()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<Value, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal1
                b
            }
        }
    val value2 =
        when (peek) {
            34u.toUByte() -> {
                this.eatChar()
                this.scratch.clear()
                when (val matchVal3 = run {
                    val matchVal2 = this.read.parseStrRaw(this.scratch)
                    when (matchVal2) { is RustResult.Ok -> {
                        val value1 = matchVal2.okValue()
                        value1
                    }; is RustResult.Err -> {
                        val err1 = matchVal2.errValue()
                        return Result.Result.Err(err1)
                    } }
                }) {
                    is Reference.Borrowed -> {
                        val (b1) = matchVal3
                        visitor.visitBorrowedBytes(b1)
                    }
                    is Reference.Copied -> {
                        val (b2) = matchVal3
                        visitor.visitBytes(b2)
                    }
                }
            }
            91u.toUByte() -> this.deserializeSeq(visitor)
            else -> RustResult.Err<Value, Error>(this.peekInvalidType(visitor))
        }
    return when (value2) { is RustResult.Ok -> {
        val value3 = value2.okValue()
        RustResult.Ok<Value, Error>(value3)
    }; is RustResult.Err -> {
        val err2 = value2.errValue()
        RustResult.Err<Value, Error>(this.fixPosition(err2))
    } }
}

public fun <R : Read<*>, V> Deserializer<R>.deserializeByteBuf(visitor: V): Result<Value> where V : Visitor = this.deserializeBytes(visitor)

/**
 * Parses a `null` as a None, and any other values as a `Some(...)`.
 */
public fun <R : Read<*>, V> Deserializer<R>.deserializeOption(visitor: V): Result<Value> where V : Visitor {
    return when (run {
        val matchVal = this.parseWhitespace()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        110u.toUByte() -> {
            this.eatChar()
            run {
                val matchVal2 = this.parseIdent("ull".encodeToByteArray().map { it.toUByte() })
                when (matchVal2) { is RustResult.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
            visitor.visitNone()
        }
        else -> visitor.visitSome(this)
    }
}

public fun <R : Read<*>, V> Deserializer<R>.deserializeUnit(visitor: V): Result<Value> where V : Visitor {
    val peek =
        when (val matchVal1 = run {
            val matchVal = this.parseWhitespace()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<Value, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal1
                b
            }
        }
    val value2 =
        when (peek) {
            110u.toUByte() -> {
                this.eatChar()
                run {
                    val matchVal2 = this.parseIdent("ull".encodeToByteArray().map { it.toUByte() })
                    when (matchVal2) { is RustResult.Ok -> {
                        val value1 = matchVal2.okValue()
                        value1
                    }; is RustResult.Err -> {
                        val err1 = matchVal2.errValue()
                        return Result.Result.Err(err1)
                    } }
                }
                visitor.visitUnit()
            }
            else -> RustResult.Err<Value, Error>(this.peekInvalidType(visitor))
        }
    return when (value2) { is RustResult.Ok -> {
        val value3 = value2.okValue()
        RustResult.Ok<Value, Error>(value3)
    }; is RustResult.Err -> {
        val err2 = value2.errValue()
        RustResult.Err<Value, Error>(this.fixPosition(err2))
    } }
}

public fun <R : Read<*>, V> Deserializer<R>.deserializeUnitStruct(name: String, visitor: V): Result<Value> where V : Visitor = this.deserializeUnit(visitor)

/**
 * Parses a newtype struct as the underlying value.
 */
public fun <R : Read<*>, V> Deserializer<R>.deserializeNewtypeStruct(name: String, visitor: V): Result<Value> where V : Visitor = visitor.visitNewtypeStruct(this)

public fun <R : Read<*>, V> Deserializer<R>.deserializeSeq(visitor: V): Result<Value> where V : Visitor {
    val peek =
        when (val matchVal1 = run {
            val matchVal = this.parseWhitespace()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<Value, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal1
                b
            }
        }
    val value1 =
        when (peek) {
            91u.toUByte() -> {
                if (!this.disableRecursionLimit) {
                    this.remainingDepth -= 1u.toUByte()
                    if (this.remainingDepth == 0u.toUByte()) {
                        return RustResult.Err<Value, Error>(this.peekError(ErrorCode.RecursionLimitExceeded))
                    }
                }
                this.eatChar()
                val ret = visitor.visitSeq(SeqAccess.new(this))
                if (!this.disableRecursionLimit) {
                    this.remainingDepth += 1u.toUByte()
                }
                run {
                    val matchVal2 = Pair(ret, this.endSeq())
                    when {
                        matchVal2.first is RustResult.Ok && matchVal2.second is RustResult.Ok -> {
                            val ret1 = (matchVal2.first as RustResult.Ok<*, *>).okValue()
                            RustResult.Ok<Value, Error>(ret1)
                        }
                        matchVal2.first is RustResult.Err -> {
                            val err1 = (matchVal2.first as RustResult.Err<*, *>).errValue()
                            RustResult.Err<Value, Error>(err1)
                        }
                        else -> {
                            val err2 = matchVal2.second.errValue()
                            RustResult.Err<Value, Error>(err2)
                        }
                    }
                }
            }
            else -> RustResult.Err<Value, Error>(this.peekInvalidType(visitor))
        }
    return when (value1) { is RustResult.Ok -> {
        val value2 = value1.okValue()
        RustResult.Ok<Value, Error>(value2)
    }; is RustResult.Err -> {
        val err3 = value1.errValue()
        RustResult.Err<Value, Error>(this.fixPosition(err3))
    } }
}

public fun <R : Read<*>, V> Deserializer<R>.deserializeTuple(len: Int, visitor: V): Result<Value> where V : Visitor = this.deserializeSeq(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeTupleStruct(name: String, len: Int, visitor: V): Result<Value> where V : Visitor = this.deserializeSeq(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeMap(visitor: V): Result<Value> where V : Visitor {
    val peek =
        when (val matchVal1 = run {
            val matchVal = this.parseWhitespace()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<Value, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal1
                b
            }
        }
    val value1 =
        when (peek) {
            123u.toUByte() -> {
                if (!this.disableRecursionLimit) {
                    this.remainingDepth -= 1u.toUByte()
                    if (this.remainingDepth == 0u.toUByte()) {
                        return RustResult.Err<Value, Error>(this.peekError(ErrorCode.RecursionLimitExceeded))
                    }
                }
                this.eatChar()
                val ret = visitor.visitMap(MapAccess.new(this))
                if (!this.disableRecursionLimit) {
                    this.remainingDepth += 1u.toUByte()
                }
                run {
                    val matchVal2 = Pair(ret, this.endMap())
                    when {
                        matchVal2.first is RustResult.Ok && matchVal2.second is RustResult.Ok -> {
                            val ret1 = (matchVal2.first as RustResult.Ok<*, *>).okValue()
                            RustResult.Ok<Value, Error>(ret1)
                        }
                        matchVal2.first is RustResult.Err -> {
                            val err1 = (matchVal2.first as RustResult.Err<*, *>).errValue()
                            RustResult.Err<Value, Error>(err1)
                        }
                        else -> {
                            val err2 = matchVal2.second.errValue()
                            RustResult.Err<Value, Error>(err2)
                        }
                    }
                }
            }
            else -> RustResult.Err<Value, Error>(this.peekInvalidType(visitor))
        }
    return when (value1) { is RustResult.Ok -> {
        val value2 = value1.okValue()
        RustResult.Ok<Value, Error>(value2)
    }; is RustResult.Err -> {
        val err3 = value1.errValue()
        RustResult.Err<Value, Error>(this.fixPosition(err3))
    } }
}

public fun <R : Read<*>, V> Deserializer<R>.deserializeStruct(name: String, fields: List<String>, visitor: V): Result<Value> where V : Visitor {
    val peek =
        when (val matchVal1 = run {
            val matchVal = this.parseWhitespace()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<Value, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal1
                b
            }
        }
    val value1 =
        when (peek) {
            91u.toUByte() -> {
                if (!this.disableRecursionLimit) {
                    this.remainingDepth -= 1u.toUByte()
                    if (this.remainingDepth == 0u.toUByte()) {
                        return RustResult.Err<Value, Error>(this.peekError(ErrorCode.RecursionLimitExceeded))
                    }
                }
                this.eatChar()
                val ret = visitor.visitSeq(SeqAccess.new(this))
                if (!this.disableRecursionLimit) {
                    this.remainingDepth += 1u.toUByte()
                }
                run {
                    val matchVal2 = Pair(ret, this.endSeq())
                    when {
                        matchVal2.first is RustResult.Ok && matchVal2.second is RustResult.Ok -> {
                            val ret1 = (matchVal2.first as RustResult.Ok<*, *>).okValue()
                            RustResult.Ok<Value, Error>(ret1)
                        }
                        matchVal2.first is RustResult.Err -> {
                            val err1 = (matchVal2.first as RustResult.Err<*, *>).errValue()
                            RustResult.Err<Value, Error>(err1)
                        }
                        else -> {
                            val err2 = matchVal2.second.errValue()
                            RustResult.Err<Value, Error>(err2)
                        }
                    }
                }
            }
            123u.toUByte() -> {
                if (!this.disableRecursionLimit) {
                    this.remainingDepth -= 1u.toUByte()
                    if (this.remainingDepth == 0u.toUByte()) {
                        return RustResult.Err<Value, Error>(this.peekError(ErrorCode.RecursionLimitExceeded))
                    }
                }
                this.eatChar()
                val ret2 = visitor.visitMap(MapAccess.new(this))
                if (!this.disableRecursionLimit) {
                    this.remainingDepth += 1u.toUByte()
                }
                run {
                    val matchVal3 = Pair(ret2, this.endMap())
                    when {
                        matchVal3.first is RustResult.Ok && matchVal3.second is RustResult.Ok -> {
                            val ret3 = (matchVal3.first as RustResult.Ok<*, *>).okValue()
                            RustResult.Ok<Value, Error>(ret3)
                        }
                        matchVal3.first is RustResult.Err -> {
                            val err3 = (matchVal3.first as RustResult.Err<*, *>).errValue()
                            RustResult.Err<Value, Error>(err3)
                        }
                        else -> {
                            val err4 = matchVal3.second.errValue()
                            RustResult.Err<Value, Error>(err4)
                        }
                    }
                }
            }
            else -> RustResult.Err<Value, Error>(this.peekInvalidType(visitor))
        }
    return when (value1) { is RustResult.Ok -> {
        val value2 = value1.okValue()
        RustResult.Ok<Value, Error>(value2)
    }; is RustResult.Err -> {
        val err5 = value1.errValue()
        RustResult.Err<Value, Error>(this.fixPosition(err5))
    } }
}

/**
 * Parses an enum as an object like `( "$KEY": $ VALUE )`, where $VALUE is either a straight
 * value, a `[..]`, or a `( .. )`.
 */
public fun <R : Read<*>, V> Deserializer<R>.deserializeEnum(name: String, variants: List<String>, visitor: V): Result<Value> where V : Visitor {
    return run {
        val matchVal1 = run {
        val matchVal = this.parseWhitespace()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
        when {
            matchVal1 != null && matchVal1 == 123u.toUByte() -> {
                if (!this.disableRecursionLimit) {
                    this.remainingDepth -= 1u.toUByte()
                    if (this.remainingDepth == 0u.toUByte()) {
                        return RustResult.Err<Value, Error>(this.peekError(ErrorCode.RecursionLimitExceeded))
                    }
                }
                this.eatChar()
                val ret = visitor.visitEnum(VariantAccess.new(this))
                if (!this.disableRecursionLimit) {
                    this.remainingDepth += 1u.toUByte()
                }
                val value2 =
                    when (ret) { is RustResult.Ok -> {
                        val value1 = ret.okValue()
                        value1
                    }; is RustResult.Err -> {
                        val err1 = ret.errValue()
                        return Result.Result.Err(err1)
                    } }
                run {
                    val matchVal3 = run {
                    val matchVal2 = this.parseWhitespace()
                    when (matchVal2) { is RustResult.Ok -> {
                        val value3 = matchVal2.okValue()
                        value3
                    }; is RustResult.Err -> {
                        val err2 = matchVal2.errValue()
                        return Result.Result.Err(err2)
                    } }
                }
                    when {
                        matchVal3 != null && matchVal3 == 125u.toUByte() -> {
                            this.eatChar()
                            RustResult.Ok<Value, Error>(value2)
                        }
                        matchVal3 != null -> RustResult.Err<Value, Error>(this.error(ErrorCode.ExpectedSomeValue))
                        else -> RustResult.Err<Value, Error>(this.error(ErrorCode.EofWhileParsingObject))
                    }
                }
            }
            matchVal1 != null && matchVal1 == 34u.toUByte() -> visitor.visitEnum(UnitVariantAccess.new(this))
            matchVal1 != null -> RustResult.Err<Value, Error>(this.peekError(ErrorCode.ExpectedSomeValue))
            else -> RustResult.Err<Value, Error>(this.peekError(ErrorCode.EofWhileParsingValue))
        }
    }
}

public fun <R : Read<*>, V> Deserializer<R>.deserializeIdentifier(visitor: V): Result<Value> where V : Visitor = this.deserializeStr(visitor)

public fun <R : Read<*>, V> Deserializer<R>.deserializeIgnoredAny(visitor: V): Result<Value> where V : Visitor {
    run {
        val matchVal = this.ignoreValue()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    return visitor.visitUnit()
}

public open class SeqAccess<R>(
    public var de: Deserializer<R>,
    public var first: Boolean,
) {
    public companion object {
        public fun <R> new(de: Deserializer<R>): SeqAccess<R> = SeqAccess(de = de, first = true)
    }
}

public fun <R : Read<*>, T> SeqAccess<R>.nextElementSeed(seed: T): Result<Value?> where T : DeserializeSeed {
    fun <R : Read<*>> hasNextElement(seq: SeqAccess<R>): Result<Boolean> {
        val peek =
            when (val matchVal1 = run {
                val matchVal = seq.de.parseWhitespace()
                when (matchVal) { is RustResult.Ok -> {
                    val value = matchVal.okValue()
                    value
                }; is RustResult.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }) {
                null -> {
                    return RustResult.Err<Boolean, Error>(seq.de.peekError(ErrorCode.EofWhileParsingList))
                }
                else -> {
                    val b = matchVal1
                    b
                }
            }
        return if (peek == 93u.toUByte()) {
            RustResult.Ok<Boolean, Error>(false)
        } else if (seq.first) {
            seq.first = false
            RustResult.Ok<Boolean, Error>(true)
        } else if (peek == 44u.toUByte()) {
            seq.de.eatChar()
            run {
                val matchVal3 = run {
                val matchVal2 = seq.de.parseWhitespace()
                when (matchVal2) { is RustResult.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
                when {
                    matchVal3 != null && matchVal3 == 93u.toUByte() -> RustResult.Err<Boolean, Error>(seq.de.peekError(ErrorCode.TrailingComma))
                    matchVal3 != null -> RustResult.Ok<Boolean, Error>(true)
                    else -> RustResult.Err<Boolean, Error>(seq.de.peekError(ErrorCode.EofWhileParsingValue))
                }
            }
        } else {
            RustResult.Err<Boolean, Error>(seq.de.peekError(ErrorCode.ExpectedListCommaOrEnd))
        }
    }
    return if (run {
        val matchVal = hasNextElement(this)
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        RustResult.Ok<Value?, Error>(run {
            val matchVal1 = seed.deserialize(this.de)
            when (matchVal1) { is RustResult.Ok -> {
                val value1 = matchVal1.okValue()
                value1
            }; is RustResult.Err -> {
                val err1 = matchVal1.errValue()
                return Result.Result.Err(err1)
            } }
        })
    } else {
        RustResult.Ok<Value?, Error>(null)
    }
}

public open class MapAccess<R>(
    public var de: Deserializer<R>,
    public var first: Boolean,
) {
    public companion object {
        public fun <R> new(de: Deserializer<R>): MapAccess<R> = MapAccess(de = de, first = true)
    }
}

public fun <R : Read<*>, K> MapAccess<R>.nextKeySeed(seed: K): Result<Value?> where K : DeserializeSeed {
    fun <R : Read<*>> hasNextKey(map: MapAccess<R>): Result<Boolean> {
        val peek =
            when (val matchVal1 = run {
                val matchVal = map.de.parseWhitespace()
                when (matchVal) { is RustResult.Ok -> {
                    val value = matchVal.okValue()
                    value
                }; is RustResult.Err -> {
                    val err = matchVal.errValue()
                    return Result.Result.Err(err)
                } }
            }) {
                null -> {
                    return RustResult.Err<Boolean, Error>(map.de.peekError(ErrorCode.EofWhileParsingObject))
                }
                else -> {
                    val b = matchVal1
                    b
                }
            }
        return if (peek == 125u.toUByte()) {
            RustResult.Ok<Boolean, Error>(false)
        } else if (map.first) {
            map.first = false
            if (peek == 34u.toUByte()) {
                RustResult.Ok<Boolean, Error>(true)
            } else {
                RustResult.Err<Boolean, Error>(map.de.peekError(ErrorCode.KeyMustBeAString))
            }
        } else if (peek == 44u.toUByte()) {
            map.de.eatChar()
            run {
                val matchVal3 = run {
                val matchVal2 = map.de.parseWhitespace()
                when (matchVal2) { is RustResult.Ok -> {
                    val value1 = matchVal2.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err1 = matchVal2.errValue()
                    return Result.Result.Err(err1)
                } }
            }
                when {
                    matchVal3 != null && matchVal3 == 34u.toUByte() -> RustResult.Ok<Boolean, Error>(true)
                    matchVal3 != null && matchVal3 == 125u.toUByte() -> RustResult.Err<Boolean, Error>(map.de.peekError(ErrorCode.TrailingComma))
                    matchVal3 != null -> RustResult.Err<Boolean, Error>(map.de.peekError(ErrorCode.KeyMustBeAString))
                    else -> RustResult.Err<Boolean, Error>(map.de.peekError(ErrorCode.EofWhileParsingValue))
                }
            }
        } else {
            RustResult.Err<Boolean, Error>(map.de.peekError(ErrorCode.ExpectedObjectCommaOrEnd))
        }
    }
    return if (run {
        val matchVal = hasNextKey(this)
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        RustResult.Ok<Value?, Error>(run {
            val matchVal1 = seed.deserialize(MapKey(de = this.de))
            when (matchVal1) { is RustResult.Ok -> {
                val value1 = matchVal1.okValue()
                value1
            }; is RustResult.Err -> {
                val err1 = matchVal1.errValue()
                return Result.Result.Err(err1)
            } }
        })
    } else {
        RustResult.Ok<Value?, Error>(null)
    }
}

public fun <R : Read<*>, V> MapAccess<R>.nextValueSeed(seed: V): Result<Value> where V : DeserializeSeed {
    run {
        val matchVal = this.de.parseObjectColon()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }
    return seed.deserialize(this.de)
}

public open class VariantAccess<R>(
    public var de: Deserializer<R>,
) {
    public companion object {
        public fun <R> new(de: Deserializer<R>): VariantAccess<R> = VariantAccess(de = de)
    }
}

public fun <R : Read<*>, V> VariantAccess<R>.variantSeed(seed: V): Result<Pair<Value, VariantAccess<R>>> where V : DeserializeSeed {
    val value1 =
        run {
            val matchVal = seed.deserialize(this.de)
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    run {
        val matchVal1 = this.de.parseObjectColon()
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return RustResult.Ok<Pair<Value, VariantAccess<R>>, Error>(Pair(value1, this))
}

public fun <R : Read<*>> VariantAccess<R>.unitVariant(): Result<Unit> = Deserialize.deserialize(this.de)

public fun <R : Read<*>, T> VariantAccess<R>.newtypeVariantSeed(seed: T): Result<Value> where T : DeserializeSeed = seed.deserialize(this.de)

public fun <R : Read<*>, V> VariantAccess<R>.tupleVariant(len: Int, visitor: V): Result<Value> where V : Visitor = this.de.deserializeSeq(visitor)

public fun <R : Read<*>, V> VariantAccess<R>.structVariant(fields: List<String>, visitor: V): Result<Value> where V : Visitor = this.de.deserializeStruct("", fields, visitor)

public open class UnitVariantAccess<R>(
    public var de: Deserializer<R>,
) {
    public companion object {
        public fun <R> new(de: Deserializer<R>): UnitVariantAccess<R> = UnitVariantAccess(de = de)
    }
}

public fun <R : Read<*>, V> UnitVariantAccess<R>.variantSeed(seed: V): Result<Pair<Value, UnitVariantAccess<R>>> where V : DeserializeSeed {
    val variant =
        run {
            val matchVal = seed.deserialize(this.de)
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    return RustResult.Ok<Pair<Value, UnitVariantAccess<R>>, Error>(Pair(variant, this))
}

public fun <R : Read<*>> UnitVariantAccess<R>.unitVariant(): Result<Unit> = RustResult.Ok<Unit, Error>(Unit)

public fun <R : Read<*>, T> UnitVariantAccess<R>.newtypeVariantSeed(seed: T): Result<Value> where T : DeserializeSeed = RustResult.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.UnitVariant, "newtype variant"))

public fun <R : Read<*>, V> UnitVariantAccess<R>.tupleVariant(len: Int, visitor: V): Result<Value> where V : Visitor = RustResult.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.UnitVariant, "tuple variant"))

public fun <R : Read<*>, V> UnitVariantAccess<R>.structVariant(fields: List<String>, visitor: V): Result<Value> where V : Visitor = RustResult.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.UnitVariant, "struct variant"))

/**
 * Only deserialize from this after peeking a '"' byte! Otherwise it may
 * deserialize invalid JSON successfully.
 */
public open class MapKey<R>(
    public var de: Deserializer<R>,
) {
    public companion object
}

public fun <R, V> MapKey<R>.deserializeNumber(visitor: V): Result<Value> where R : Read<*>, V : Visitor {
    this.de.eatChar()
    when (run {
        val matchVal = this.de.peek()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
        else -> { return RustResult.Err<Value, Error>(this.de.error(ErrorCode.ExpectedNumericKey)) }
    }
    val value2 =
        run {
            val matchVal2 = this.de.deserializeNumber(visitor)
            when (matchVal2) { is RustResult.Ok -> {
                val value1 = matchVal2.okValue()
                value1
            }; is RustResult.Err -> {
                val err1 = matchVal2.errValue()
                return Result.Result.Err(err1)
            } }
        }
    when (run {
        val matchVal3 = this.de.peek()
        when (matchVal3) { is RustResult.Ok -> {
            val value3 = matchVal3.okValue()
            value3
        }; is RustResult.Err -> {
            val err2 = matchVal3.errValue()
            return Result.Result.Err(err2)
        } }
    }) {
        34u.toUByte() -> this.de.eatChar()
        else -> { return RustResult.Err<Value, Error>(this.de.peekError(ErrorCode.ExpectedDoubleQuote)) }
    }
    return RustResult.Ok<Value, Error>(value2)
}

public fun <R, V> MapKey<R>.deserializeAny(visitor: V): Result<Value> where R : Read<*>, V : Visitor {
    this.de.eatChar()
    this.de.scratch.clear()
    return when (val matchVal1 = run {
        val matchVal = this.de.read.parseStr(this.de.scratch)
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        is Reference.Borrowed -> {
            val (s) = matchVal1
            visitor.visitBorrowedStr(s)
        }
        is Reference.Copied -> {
            val (s1) = matchVal1
            visitor.visitStr(s1)
        }
    }
}

public fun <R, V> MapKey<R>.deserializeI8(visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.deserializeNumber(visitor)

public fun <R, V> MapKey<R>.deserializeI16(visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.deserializeNumber(visitor)

public fun <R, V> MapKey<R>.deserializeI32(visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.deserializeNumber(visitor)

public fun <R, V> MapKey<R>.deserializeI64(visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.deserializeNumber(visitor)

public fun <R, V> MapKey<R>.deserializeI128(visitor: V): Result<Value> where R : Read<*>, V : Visitor {
    this.de.eatChar()
    when (run {
        val matchVal = this.de.peek()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
        else -> { return RustResult.Err<Value, Error>(this.de.error(ErrorCode.ExpectedNumericKey)) }
    }
    val value2 =
        run {
            val matchVal2 = this.de.deserializeI128(visitor)
            when (matchVal2) { is RustResult.Ok -> {
                val value1 = matchVal2.okValue()
                value1
            }; is RustResult.Err -> {
                val err1 = matchVal2.errValue()
                return Result.Result.Err(err1)
            } }
        }
    when (run {
        val matchVal3 = this.de.peek()
        when (matchVal3) { is RustResult.Ok -> {
            val value3 = matchVal3.okValue()
            value3
        }; is RustResult.Err -> {
            val err2 = matchVal3.errValue()
            return Result.Result.Err(err2)
        } }
    }) {
        34u.toUByte() -> this.de.eatChar()
        else -> { return RustResult.Err<Value, Error>(this.de.peekError(ErrorCode.ExpectedDoubleQuote)) }
    }
    return RustResult.Ok<Value, Error>(value2)
}

public fun <R, V> MapKey<R>.deserializeU8(visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.deserializeNumber(visitor)

public fun <R, V> MapKey<R>.deserializeU16(visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.deserializeNumber(visitor)

public fun <R, V> MapKey<R>.deserializeU32(visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.deserializeNumber(visitor)

public fun <R, V> MapKey<R>.deserializeU64(visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.deserializeNumber(visitor)

public fun <R, V> MapKey<R>.deserializeU128(visitor: V): Result<Value> where R : Read<*>, V : Visitor {
    this.de.eatChar()
    when (run {
        val matchVal = this.de.peek()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        in 48u.toUByte()..57u.toUByte(), 45u.toUByte() -> {}
        else -> { return RustResult.Err<Value, Error>(this.de.error(ErrorCode.ExpectedNumericKey)) }
    }
    val value2 =
        run {
            val matchVal2 = this.de.deserializeU128(visitor)
            when (matchVal2) { is RustResult.Ok -> {
                val value1 = matchVal2.okValue()
                value1
            }; is RustResult.Err -> {
                val err1 = matchVal2.errValue()
                return Result.Result.Err(err1)
            } }
        }
    when (run {
        val matchVal3 = this.de.peek()
        when (matchVal3) { is RustResult.Ok -> {
            val value3 = matchVal3.okValue()
            value3
        }; is RustResult.Err -> {
            val err2 = matchVal3.errValue()
            return Result.Result.Err(err2)
        } }
    }) {
        34u.toUByte() -> this.de.eatChar()
        else -> { return RustResult.Err<Value, Error>(this.de.peekError(ErrorCode.ExpectedDoubleQuote)) }
    }
    return RustResult.Ok<Value, Error>(value2)
}

public fun <R, V> MapKey<R>.deserializeF32(visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.deserializeNumber(visitor)

public fun <R, V> MapKey<R>.deserializeF64(visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.deserializeNumber(visitor)

public fun <R, V> MapKey<R>.deserializeBool(visitor: V): Result<Value> where R : Read<*>, V : Visitor {
    this.de.eatChar()
    val peek =
        when (val matchVal1 = run {
            val matchVal = this.de.nextChar()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }) {
            null -> {
                return RustResult.Err<Value, Error>(this.de.peekError(ErrorCode.EofWhileParsingValue))
            }
            else -> {
                val b = matchVal1
                b
            }
        }
    val value4 =
        when (peek) {
            116u.toUByte() -> {
                run {
                    val matchVal2 = this.de.parseIdent("rue\"".encodeToByteArray().map { it.toUByte() })
                    when (matchVal2) { is RustResult.Ok -> {
                        val value1 = matchVal2.okValue()
                        value1
                    }; is RustResult.Err -> {
                        val err1 = matchVal2.errValue()
                        return Result.Result.Err(err1)
                    } }
                }
                visitor.visitBool(true)
            }
            102u.toUByte() -> {
                run {
                    val matchVal3 = this.de.parseIdent("alse\"".encodeToByteArray().map { it.toUByte() })
                    when (matchVal3) { is RustResult.Ok -> {
                        val value2 = matchVal3.okValue()
                        value2
                    }; is RustResult.Err -> {
                        val err2 = matchVal3.errValue()
                        return Result.Result.Err(err2)
                    } }
                }
                visitor.visitBool(false)
            }
            else -> {
                this.de.scratch.clear()
                val s =
                    run {
                        val matchVal4 = this.de.read.parseStr(this.de.scratch)
                        when (matchVal4) { is RustResult.Ok -> {
                            val value3 = matchVal4.okValue()
                            value3
                        }; is RustResult.Err -> {
                            val err3 = matchVal4.errValue()
                            return Result.Result.Err(err3)
                        } }
                    }
                RustResult.Err<Value, Error>(io.github.kotlinmania.serdecore.de.Error.invalidType(Unexpected.Str(s), visitor))
            }
        }
    return when (value4) { is RustResult.Ok -> {
        val value5 = value4.okValue()
        RustResult.Ok<Value, Error>(value5)
    }; is RustResult.Err -> {
        val err4 = value4.errValue()
        RustResult.Err<Value, Error>(this.de.fixPosition(err4))
    } }
}

public fun <R, V> MapKey<R>.deserializeOption(visitor: V): Result<Value> where R : Read<*>, V : Visitor {
    // Map keys cannot be null.
    return visitor.visitSome(this)
}

public fun <R, V> MapKey<R>.deserializeNewtypeStruct(name: String, visitor: V): Result<Value> where R : Read<*>, V : Visitor = visitor.visitNewtypeStruct(this)

public fun <R, V> MapKey<R>.deserializeEnum(name: String, variants: List<String>, visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.de.deserializeEnum(name.asStr(), variants, visitor)

public fun <R, V> MapKey<R>.deserializeBytes(visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.de.deserializeBytes(visitor)

public fun <R, V> MapKey<R>.deserializeByteBuf(visitor: V): Result<Value> where R : Read<*>, V : Visitor = this.de.deserializeBytes(visitor)

public fun <R, V : Visitor> MapKey<R>.deserializeChar(visitor: V): Result<Any?, Error> where R : Read<*> {
    return this.deserializeAny(visitor)
}

public fun <R, V : Visitor> MapKey<R>.deserializeStr(visitor: V): Result<Any?, Error> where R : Read<*> {
    return this.deserializeAny(visitor)
}

public fun <R, V : Visitor> MapKey<R>.deserializeString(visitor: V): Result<Any?, Error> where R : Read<*> {
    return this.deserializeAny(visitor)
}

public fun <R, V : Visitor> MapKey<R>.deserializeUnit(visitor: V): Result<Any?, Error> where R : Read<*> {
    return this.deserializeAny(visitor)
}

public fun <R, V : Visitor> MapKey<R>.deserializeUnitStruct(name: String, visitor: V): Result<Any?, Error> where R : Read<*> {
    return this.deserializeAny(visitor)
}

public fun <R, V : Visitor> MapKey<R>.deserializeSeq(visitor: V): Result<Any?, Error> where R : Read<*> {
    return this.deserializeAny(visitor)
}

public fun <R, V : Visitor> MapKey<R>.deserializeTuple(len: Int, visitor: V): Result<Any?, Error> where R : Read<*> {
    return this.deserializeAny(visitor)
}

public fun <R, V : Visitor> MapKey<R>.deserializeTupleStruct(name: String, len: Int, visitor: V): Result<Any?, Error> where R : Read<*> {
    return this.deserializeAny(visitor)
}

public fun <R, V : Visitor> MapKey<R>.deserializeMap(visitor: V): Result<Any?, Error> where R : Read<*> {
    return this.deserializeAny(visitor)
}

public fun <R, V : Visitor> MapKey<R>.deserializeStruct(name: String, fields: List<String>, visitor: V): Result<Any?, Error> where R : Read<*> {
    return this.deserializeAny(visitor)
}

public fun <R, V : Visitor> MapKey<R>.deserializeIdentifier(visitor: V): Result<Any?, Error> where R : Read<*> {
    return this.deserializeAny(visitor)
}

public fun <R, V : Visitor> MapKey<R>.deserializeIgnoredAny(visitor: V): Result<Any?, Error> where R : Read<*> {
    return this.deserializeAny(visitor)
}

// /////////////////////////////////////////////////////////////////////////

/**
 * Iterator that deserializes a stream into multiple JSON values.
 *
 * A stream deserializer can be created from any JSON deserializer using the
 * `Deserializer.intoIter` method.
 *
 * The data can consist of any JSON value. Values need to be a self-delineating value e.g.
 * arrays, objects, or strings, or be followed by whitespace or a self-delineating value.
 *
 * ```kotlin
 * import serdejson.Deserializer
 * import serdejson.Value
 *
 * fun main() {
 *     val data = "{\"k\": 3}1\"cool\"\"stuff\" 3{}  [0, 1, 2]"
 *     val stream = Deserializer.fromStr(data).intoIter<Value>()
 *     for (value in stream) {
 *         println("${value.unwrap()}")
 *     }
 * }
 * ```
 */
public open class StreamDeserializer<R, T> internal constructor(
    public var de: Deserializer<R>,
    public var offset: Int,
    public var failed: Boolean,
    public var output: PhantomData<T>,
    lifetimeCtorArg: PhantomData<Unit>,
) {
    public var lifetime: PhantomData<Unit> = lifetimeCtorArg
        internal set

    public companion object {
        public operator fun <R, T> invoke(
            de: Deserializer<R>,
            offset: Int,
            failed: Boolean,
            output: PhantomData<T>,
            lifetime: PhantomData<Unit>,
        ): StreamDeserializer<R, T> = StreamDeserializer<R, T>(
            de = de,
            offset = offset,
            failed = failed,
            output = output,
            lifetimeCtorArg = lifetime,
        )

        /**
         * Create a JSON stream deserializer from one of the possible serdeJson
         * input sources.
         *
         * Typically it is more convenient to use one of these methods instead:
         *
         *   - Deserializer.fromStr(...).intoIter()
         *   - Deserializer.fromSlice(...).intoIter()
         *   - Deserializer.fromReader(...).intoIter()
         */
        public fun <R, T> new(read: R): StreamDeserializer<R, T> where R : Read<*>, T : Deserialize {
            val offset = read.byteOffset()
            return StreamDeserializer<R, T>(de = Deserializer.new(read), offset = offset, failed = false, output = PhantomData(), lifetime = PhantomData())
        }
    }
}

/**
 * Returns the number of bytes so far deserialized into a successful `T`.
 *
 * If a stream deserializer returns an EOF error, new data can be joined to
 * `oldData[stream.byteOffset() ..]` to try again.
 *
 * ```kotlin
 * import serdejson.Deserializer
 *
 * val data = "[0] [1] [".encodeToByteArray()
 * val de = Deserializer.fromSlice(data)
 * var stream = de.intoIter<Vec<Int, Global>>()
 * check(0 == stream.byteOffset())
 * println("${stream.next()}")
 * // [0]
 * check(3 == stream.byteOffset())
 * println("${stream.next()}")
 * // [1]
 * check(7 == stream.byteOffset())
 * println("${stream.next()}")
 * // error
 * check(8 == stream.byteOffset())
 * // If err.isEof(), can join the remaining data to new data and continue.
 * val remaining = ((data).sliceArray(stream.byteOffset() until data.size))
 * ```
 *
 * *Note:* In the future this method may be changed to return the number of
 * bytes so far deserialized into a successful T *or* syntactically valid
 * JSON skipped over due to a type error. See [serde-rs/json#70] for an
 * example illustrating this.
 *
 * [serde-rs/json#70]: https://github.com/serde-rs/json/issues/70
 */
public fun <R, T> StreamDeserializer<R, T>.byteOffset(): Int where R : Read<*>, T : Deserialize = this.offset

public fun <R, T> StreamDeserializer<R, T>.peekEndOfValue(): Result<Unit> where R : Read<*>, T : Deserialize {
    return when (run {
        val matchVal = this.de.peek()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        32u.toUByte(), 10u.toUByte(), 9u.toUByte(), 13u.toUByte(), 34u.toUByte(), 91u.toUByte(), 93u.toUByte(), 123u.toUByte(), 125u.toUByte(), 44u.toUByte(), 58u.toUByte() -> RustResult.Ok<Unit, Error>(Unit)
        null -> RustResult.Ok<Unit, Error>(Unit)
        else -> {
            val position = this.de.read.peekPosition()
            RustResult.Err<Unit, Error>(Error.syntax(ErrorCode.TrailingCharacters, position.line, position.column))
        }
    }
}

public fun <R, T> StreamDeserializer<R, T>.next(shouldEarlyReturnIfFailedRFn: (Any?) -> Any?): Result<T>? where R : Read<*>, T : Deserialize {
    if (shouldEarlyReturnIfFailedRFn && this.failed) {
        return null
    }
    // skip whitespaces, if any
    // this helps with trailing whitespaces, since whitespaces between
    // values are handled for us.
    return run {
        val matchVal = this.de.parseWhitespace()
        when {
            matchVal is RustResult.Ok && matchVal.okValue() == null -> {
                this.offset = this.de.read.byteOffset()
                null
            }
            matchVal is RustResult.Ok && matchVal.okValue() != null -> {
                val okValueVal = matchVal.okValue()!!
                val b = okValueVal
                // If the value does not have a clear way to show the end of the value
                // (like numbers, null, true etc.) we have to look for whitespace or
                // the beginning of a self-delineated value.
                val selfDelineatedValue =
                    when (b) {
                        91u.toUByte(), 34u.toUByte(), 123u.toUByte() -> true
                        else -> false
                    }
                this.offset = this.de.read.byteOffset()
                val result = Deserialize.deserialize(this.de)
                when (result) { is RustResult.Ok -> {
                    val value = result.okValue()
                    this.offset = this.de.read.byteOffset()
                    if (selfDelineatedValue) {
                        RustResult.Ok<T, Error>(value)
                    } else {
                        this.peekEndOfValue().map({ value })
                    }
                }; is RustResult.Err -> {
                    val e = result.errValue()
                    run { val mutRef0 = RustMutableReference(allocateNativeCell(this.failed, PrimitiveLayouts.BOOL), PrimitiveLayouts.BOOL); try { this.de.read.setFailed(mutRef0) } finally { this.failed = mutRef0.read() } }
                    RustResult.Err<T, Error>(e)
                } }
            }
            matchVal is RustResult.Err -> {
                val e1 = matchVal.errValue()
                run { val mutRef0 = RustMutableReference(allocateNativeCell(this.failed, PrimitiveLayouts.BOOL), PrimitiveLayouts.BOOL); try { this.de.read.setFailed(mutRef0) } finally { this.failed = mutRef0.read() } }
                RustResult.Err<T, Error>(e1)
            }
            else -> error("unreachable")
        }
    }
}

// /////////////////////////////////////////////////////////////////////////
internal fun <R, T> fromTrait(read: R): Result<T> where R : Read<*>, T : Deserialize {
    val de = Deserializer.new(read)
    val value1 =
        run {
            val matchVal = Deserialize.deserialize(de)
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    run {
        val matchVal1 = de.end()
        when (matchVal1) { is RustResult.Ok -> {
            val value2 = matchVal1.okValue()
            value2
        }; is RustResult.Err -> {
            val err1 = matchVal1.errValue()
            return Result.Result.Err(err1)
        } }
    }
    return RustResult.Ok<T, Error>(value1)
}

/**
 * Deserialize an instance of type `T` from bytes of JSON text.
 *
 * # Example
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
 * import serde.Deserialize
 * import serdejson.fromSlice
 *
 * open class User(public var fingerprint: RustAllocString, public var location: RustAllocString)
 * fun main() {
 *     // The type of `j` is `[UByte]`
 *     val j = "\n        {\n            \"fingerprint\": \"0xF9BA143B95FF6D82\",\n            \"location\": \"Menlo Park, CA\"\n        }".encodeToByteArray()
 *     val u: User = fromSlice(j).unwrap()
 *     println("$u")
 * }
 * ```
 *
 * # Errors
 *
 * This conversion can fail if the structure of the input does not match the
 * structure expected by `T`, for example if `T` is a struct type but the input
 * contains something other than a JSON map. It can also fail if the structure
 * is correct but `T`s implementation of `Deserialize` decides that something
 * is wrong with the data, for example required struct fields are missing from
 * the JSON map or some number is too big to fit in the expected primitive
 * type.
 */
public fun <T> fromSlice(v: List<UByte>): Result<T> where T : Deserialize = fromTrait(SliceRead.new(v))

/**
 * Deserialize an instance of type `T` from a string of JSON text.
 *
 * # Example
 *
 * ```kotlin
 * import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
 * import serde.Deserialize
 * import serdejson.fromStr
 *
 * open class User(public var fingerprint: RustAllocString, public var location: RustAllocString)
 * fun main() {
 *     // The type of `j` is `String`
 *     val j = "\n        {\n            \"fingerprint\": \"0xF9BA143B95FF6D82\",\n            \"location\": \"Menlo Park, CA\"\n        }"
 *     val u: User = fromStr(j).unwrap()
 *     println("$u")
 * }
 * ```
 *
 * # Errors
 *
 * This conversion can fail if the structure of the input does not match the
 * structure expected by `T`, for example if `T` is a struct type but the input
 * contains something other than a JSON map. It can also fail if the structure
 * is correct but `T`s implementation of `Deserialize` decides that something
 * is wrong with the data, for example required struct fields are missing from
 * the JSON map or some number is too big to fit in the expected primitive
 * type.
 */
public fun <T> fromStr(s: String): Result<T> where T : Deserialize = fromTrait(StrRead.new(s.asStr()))
