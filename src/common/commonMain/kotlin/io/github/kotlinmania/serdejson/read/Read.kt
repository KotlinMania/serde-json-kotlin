// port-lint: source read.rs
package io.github.kotlinmania.serdejson.read

import io.github.kotlinmania.memchr.memchr.memchr2
import io.github.kotlinmania.memchr.memchr.memchrIter
import io.github.kotlinmania.memchr.memchr.memrchr
import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.ascii.asciichar.from
import io.github.kotlinmania.rustlang.core.cmp.min
import io.github.kotlinmania.rustlang.core.mem.PrimitiveLayouts
import io.github.kotlinmania.rustlang.core.mem.RustMutableReference
import io.github.kotlinmania.rustlang.core.mem.TypeLayout
import io.github.kotlinmania.rustlang.core.mem.sizeOf
import io.github.kotlinmania.rustlang.core.num.trailingZeros
import io.github.kotlinmania.rustlang.core.num.wrappingSub
import io.github.kotlinmania.rustlang.core.ptr.mutptr.add
import io.github.kotlinmania.rustlang.core.ptr.mutptr.byteOffset
import io.github.kotlinmania.rustlang.core.ptr.mutptr.len
import io.github.kotlinmania.rustlang.core.ptr.mutptr.wrappingSub
import io.github.kotlinmania.rustlang.core.ptr.mutptr.write
import io.github.kotlinmania.rustlang.core.slice.asMutPtr
import io.github.kotlinmania.rustlang.core.slice.chunksExact
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.fromUtf8
import io.github.kotlinmania.rustlang.core.str.fromUtf8Unchecked
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.serdejson.error.Error
import io.github.kotlinmania.serdejson.error.ErrorCode
import io.github.kotlinmania.serdejson.error.Result
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

public typealias Chunk = ULong

/**
 * Trait used by the deserializer for iterating over input. This is manually
 * "specialized" for iterating over `[UByte]`. Once feature(specialization) is
 * stable we can use actual specialization.
 *
 * This trait is sealed and cannot be implemented for types outside of
 * `serdeJson`.
 */
public interface Read {
    public fun next(): Result<UByte?>

    public fun peek(): Result<UByte?>

    /**
     * Only valid after a call to peek(). Discards the peeked byte.
     */
    public fun discard()

    /**
     * Position of the most recent call to next().
     *
     * The most recent call was probably next() and not peek(), but this method
     * should try to return a sensible result if the most recent call was
     * actually peek() because we don't always know.
     *
     * Only called in case of an error, so performance is not important.
     */
    public fun position(): Position

    /**
     * Position of the most recent call to peek().
     *
     * The most recent call was probably peek() and not next(), but this method
     * should try to return a sensible result if the most recent call was
     * actually next() because we don't always know.
     *
     * Only called in case of an error, so performance is not important.
     */
    public fun peekPosition(): Position

    /**
     * Offset from the beginning of the input to the next byte that would be
     * returned by next() or peek().
     */
    public fun byteOffset(): Int

    /**
     * Assumes the previous byte was a quotation mark. Parses a JSON-escaped
     * string until the next quotation mark using the given scratch space if
     * necessary. The scratch space is initially empty.
     */
    public fun parseStr(scratch: Vec<UByte, Global>): Result<Reference<String>>

    /**
     * Assumes the previous byte was a quotation mark. Parses a JSON-escaped
     * string until the next quotation mark using the given scratch space if
     * necessary. The scratch space is initially empty.
     *
     * This function returns the raw bytes in the string with escape sequences
     * expanded but without performing unicode validation.
     */
    public fun parseStrRaw(scratch: Vec<UByte, Global>): Result<Reference<List<UByte>>>

    /**
     * Assumes the previous byte was a quotation mark. Parses a JSON-escaped
     * string until the next quotation mark but discards the data.
     */
    public fun ignoreStr(): Result<Unit>

    /**
     * Assumes the previous byte was a hex escape sequence ('\u') in a string.
     * Parses next hexadecimal sequence.
     */
    public fun decodeHexEscape(): Result<UShort>

    /**
     * Whether StreamDeserializer.next needs to check the failed flag. True
     * for IoRead, false for StrRead and SliceRead which can track failure by
     * truncating their input slice to avoid the extra check on every next
     * call.
     */
    public val SHOULD_EARLY_RETURN_IF_FAILED: Boolean

    /**
     * Mark a persistent failure of StreamDeserializer, either by setting the
     * flag or by truncating the input data.
     */
    public fun setFailed(failed: RustMutableReference<Boolean>)
}

public open class Position(
    public var line: Int,
    public var column: Int,
) {
    public companion object {
        public fun typeLayout(): TypeLayout<Position> =
            object : TypeLayout<Position> {
                override val alignBytes: Long = 4L
                override val sizeBytes: Long = 8L
                override fun readNative(addr: Long): Position =
                    Position(
                        (PrimitiveLayouts.USIZE32).readNative(addr),
                        (PrimitiveLayouts.USIZE32).readNative(addr + 4L),
                    )
                override fun writeNative(addr: Long, value: Position) {
                    (PrimitiveLayouts.USIZE32).writeNative(addr, value.line)
                    (PrimitiveLayouts.USIZE32).writeNative(addr + 4L, value.column)
                }
                override fun readBytes(buf: ByteArray, offset: Int): Position =
                    Position(
                        (PrimitiveLayouts.USIZE32).readBytes(buf, offset),
                        (PrimitiveLayouts.USIZE32).readBytes(buf, offset + 4),
                    )
                override fun writeBytes(buf: ByteArray, offset: Int, value: Position) {
                    (PrimitiveLayouts.USIZE32).writeBytes(buf, offset, value.line)
                    (PrimitiveLayouts.USIZE32).writeBytes(buf, offset + 4, value.column)
                }
            }
    }
}

public sealed class Reference<T> {
    public data class Borrowed<T>(public var value: T) : Reference<T>()
    public data class Copied<T>(public var value: T) : Reference<T>()

    public open fun deref(): T =
        when (this) {
            is Reference.Borrowed -> {
                val (b) = this
                b
            }
            is Reference.Copied -> {
                val (c) = this
                c
            }
        }
}

//
// This is more efficient than other iterators because peek() can be read-only
// and we can compute line/col position only if an error happens.

/**
 * JSON input source that reads from a slice of bytes.
 */
public open class SliceRead(
    public var slice: List<UByte>,
    /**
     * Index of the *next* byte that will be returned by next() or peek().
     */
    public var index: Int,
) : Sealed, Read, Fused {
    // /////////////////////////////////////////////////////////////////////////
    public open fun positionOfIndex(i: Int): Position {
        val startOfLine =
            when (val matchVal = memrchr(10u.toUByte(), ((this.slice).subList(0, i)))) {
                null -> 0
                else -> {
                    val position = matchVal
                    position + 1
                }
            }
        return Position(line = 1 + memchrIter(10u.toUByte(), ((this.slice).subList(0, startOfLine))).count(), column = i - startOfLine)
    }

    public open fun skipToEscape(forbidControlCharacters: Boolean) {
        // We wish to find the first byte in range 0x00..=0x1F or " or \. Ideally, we'd use
        // something akin to memchr3, but the memchr crate does not support this at the moment.
        // Therefore, we use a variation on Mycroft's algorithm [1] to provide performance better
        // than a naive loop. It runs faster than equivalent two-pass memchr2+SWAR code on
        // benchmarks and it's cross-platform, so probably the right fit.
        // [1]: https://groups.google.com/forum/#!original/comp.lang.c/2HtQXvg7iKc/xOJeipH6KLMJ
        val STEP: Int = sizeOf<Chunk>(typeLayoutT = PrimitiveLayouts.U32)
        val ONE_BYTES: Chunk = UInt.MAX_VALUE / 255u
        // Immediately bail-out on empty strings and consecutive escapes (e.g. \u041b\u0435)
        if (this.index == this.slice.size || isEscape(this.slice[this.index], forbidControlCharacters)) {
            return
        }
        this.index += 1
        val rest = ((this.slice).subList(this.index, (this.slice).size))
        if (!forbidControlCharacters) {
            this.index += run { val optRecv0 = memchr2(34u.toUByte(), 92u.toUByte(), rest); val optDefault0 = rest.size; optRecv0 ?: optDefault0 }
            return
        }
        // 0x0101...01
        for (chunk in rest.chunksExact(STEP)) {
            val chars = Chunk.fromLeBytes(chunk.tryInto().unwrap())
            val containsCtrl = chars.wrappingSub(ONE_BYTES * 0x20u) and chars.inv()
            val charsQuote = chars xor (ONE_BYTES * Chunk.from(34u.toUByte()))
            val containsQuote = charsQuote.wrappingSub(ONE_BYTES) and charsQuote.inv()
            val charsBackslash = chars xor (ONE_BYTES * Chunk.from(92u.toUByte()))
            val containsBackslash = charsBackslash.wrappingSub(ONE_BYTES) and charsBackslash.inv()
            val masked = (containsCtrl or containsQuote or containsBackslash) and (ONE_BYTES shl 7)
            if (masked != 0u) {
                // SAFETY: chunk is in-bounds for slice
                this.index = ((this.slice).size - (chunk).size) + masked.trailingZeros().toInt() / 8
                return
            }
        }
        this.index += rest.size / STEP * STEP
        this.skipToEscapeSlow()
    }

    public open fun skipToEscapeSlow() {
        while (this.index < this.slice.size && !isEscape(this.slice[this.index], true)) {
            this.index += 1
        }
    }

    /**
     * The big optimization here over IoRead is that if the string contains no
     * backslash escape sequences, the returned &str is a slice of the raw JSON
     * data so we avoid copying into the scratch space.
     */
    public open fun <T> parseStrBytes(scratch: Vec<UByte, Global>, validate: Boolean, result: (SliceRead, List<UByte>) -> Result<T>): Result<Reference<T>> {
        // Index of the first byte not yet copied into the scratch space.
        var start = this.index
        while (true) {
            this.skipToEscape(validate)
            if (this.index == this.slice.size) {
                return error(this, ErrorCode.EofWhileParsingString)
            }
            when (this.slice[this.index]) {
                34u.toUByte() -> {
                    if (scratch.isEmpty()) {
                        // Fast path: return a slice of the raw JSON without any
                        // copying.
                        val borrowed = ((this.slice).subList(start, this.index))
                        this.index += 1
                        return result(this, borrowed).map({ Reference.Borrowed(it) })
                    } else {
                        scratch.extendFromSlice(((this.slice).subList(start, this.index)))
                        this.index += 1
                        return result(this, scratch).map({ Reference.Copied(it) })
                    }
                }
                92u.toUByte() -> {
                    scratch.extendFromSlice(((this.slice).subList(start, this.index)))
                    this.index += 1
                    run {
                        val matchVal = parseEscape(this, validate, scratch)
                        when (matchVal) { is RustResult.Ok -> {
                            val value = matchVal.okValue()
                            value
                        }; is RustResult.Err -> {
                            val err = matchVal.errValue()
                            return result.Result.Err(err)
                        } }
                    }
                    start = this.index
                }
                else -> {
                    this.index += 1
                    return error(this, ErrorCode.ControlCharacterWhileParsingString)
                }
            }
        }
    }

    public override fun next(): Result<UByte?> {
        // `Ok(self.slice.get(self.index).map(| ch | ( self.index += 1; * ch )))`
        // is about 10% slower.
        return RustResult.Ok(if (this.index < this.slice.size) {
            val ch = this.slice[this.index]
            this.index += 1
            ch
        } else {
            null
        })
    }

    public override fun peek(): Result<UByte?> {
        // `Ok(self.slice.get(self.index).map(| ch | * ch))` is about 10% slower
        // for some reason.
        return RustResult.Ok(if (this.index < this.slice.size) {
            this.slice[this.index]
        } else {
            null
        })
    }

    public override fun discard() {
        this.index += 1
    }

    public override fun position(): Position = this.positionOfIndex(this.index)

    public override fun peekPosition(): Position {
        // Cap it at slice.len() just in case the most recent call was next()
        // and it returned the last byte.
        return this.positionOfIndex(min(this.slice.size, this.index + 1))
    }

    public override fun byteOffset(): Int = this.index

    public override fun parseStr(scratch: Vec<UByte, Global>): Result<Reference<String>> = this.parseStrBytes(scratch, true, ::asStr)

    public override fun parseStrRaw(scratch: Vec<UByte, Global>): Result<Reference<List<UByte>>> = this.parseStrBytes(scratch, false, { _, bytes -> RustResult.Ok(bytes) })

    public override fun ignoreStr(): Result<Unit> {
        while (true) {
            this.skipToEscape(true)
            if (this.index == this.slice.size) {
                return error(this, ErrorCode.EofWhileParsingString)
            }
            when (this.slice[this.index]) {
                34u.toUByte() -> {
                    this.index += 1
                    return RustResult.Ok(Unit)
                }
                92u.toUByte() -> {
                    this.index += 1
                    run {
                        val matchVal = ignoreEscape(this)
                        when (matchVal) { is RustResult.Ok -> {
                            val value = matchVal.okValue()
                            value
                        }; is RustResult.Err -> {
                            val err = matchVal.errValue()
                            return Result.Result.Err(err)
                        } }
                    }
                }
                else -> {
                    return error(this, ErrorCode.ControlCharacterWhileParsingString)
                }
            }
        }
    }

    public override fun decodeHexEscape(): Result<UShort> =
        run {
            val matchVal = ((this.slice).subList(this.index, (this.slice).size))
            when {
                matchVal.size >= 4 -> {
                    val a = matchVal[0]
                    val b = matchVal[1]
                    val c = matchVal[2]
                    val d = matchVal[3]
                    this.index += 4
                    when (val matchVal1 = decodeFourHexDigits(a, b, c, d)) {
                        null -> error(this, ErrorCode.InvalidEscape)
                        else -> {
                            val value = matchVal1
                            RustResult.Ok(value)
                        }
                    }
                }
                else -> {
                    this.index = this.slice.size
                    error(this, ErrorCode.EofWhileParsingString)
                }
            }
        }

    public override val SHOULD_EARLY_RETURN_IF_FAILED: Boolean
        get() = Companion.SHOULD_EARLY_RETURN_IF_FAILED

    public override fun setFailed(failed: RustMutableReference<Boolean>) {
        this.slice = ((this.slice).subList(0, this.index))
    }

    public companion object {
        /**
         * Create a JSON input source to read from a slice of bytes.
         */
        public fun new(slice: List<UByte>): SliceRead = SliceRead(slice = slice, index = 0)

        public val SHOULD_EARLY_RETURN_IF_FAILED: Boolean = false
    }
}

//
// Able to elide UTF-8 checks by assuming that the input is valid UTF-8.

/**
 * JSON input source that reads from a UTF-8 string.
 */
public open class StrRead(
    public var delegate: SliceRead,
) : Sealed, Read, Fused {
    public override fun next(): Result<UByte?> = this.delegate.next()

    public override fun peek(): Result<UByte?> = this.delegate.peek()

    public override fun discard() {
        this.delegate.discard()
    }

    public override fun position(): Position = this.delegate.position()

    public override fun peekPosition(): Position = this.delegate.peekPosition()

    public override fun byteOffset(): Int = this.delegate.byteOffset()

    public override fun parseStr(scratch: Vec<UByte, Global>): Result<Reference<String>> =
        this.delegate.parseStrBytes(scratch, true, { _, bytes ->
            // The deserialization input came in as &str with a UTF-8 guarantee,
            // and the \u-escapes are checked along the way, so don't need to
            // check here.
            RustResult.Ok(fromUtf8Unchecked(bytes))
        })

    public override fun parseStrRaw(scratch: Vec<UByte, Global>): Result<Reference<List<UByte>>> = this.delegate.parseStrRaw(scratch)

    public override fun ignoreStr(): Result<Unit> = this.delegate.ignoreStr()

    public override fun decodeHexEscape(): Result<UShort> = this.delegate.decodeHexEscape()

    public override val SHOULD_EARLY_RETURN_IF_FAILED: Boolean
        get() = Companion.SHOULD_EARLY_RETURN_IF_FAILED

    public override fun setFailed(failed: RustMutableReference<Boolean>) {
        this.delegate.setFailed(failed)
    }

    public companion object {
        // /////////////////////////////////////////////////////////////////////////

        /**
         * Create a JSON input source to read from a UTF-8 string.
         */
        public fun new(s: String): StrRead = StrRead(delegate = SliceRead.new(s.encodeToByteArray().map { it.toUByte() }))

        public val SHOULD_EARLY_RETURN_IF_FAILED: Boolean = false
    }
}

// /////////////////////////////////////////////////////////////////////////

// /////////////////////////////////////////////////////////////////////////

/**
 * Marker for whether StreamDeserializer can implement FusedIterator.
 */
public interface Fused

internal fun isEscape(ch: UByte, includingControlCharacters: Boolean): Boolean = ch == 34u.toUByte() || ch == 92u.toUByte() || (includingControlCharacters && ch < 0x20u.toUByte())

internal fun <R> nextOrEof(read: R): Result<UByte> where R : Read {
    return when (val matchVal1 = run {
        val matchVal = read.next()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        null -> error(read, ErrorCode.EofWhileParsingString)
        else -> {
            val b = matchVal1
            RustResult.Ok(b)
        }
    }
}

internal fun <R> peekOrEof(read: R): Result<UByte> where R : Read {
    return when (val matchVal1 = run {
        val matchVal = read.peek()
        when (matchVal) { is RustResult.Ok -> {
            val value = matchVal.okValue()
            value
        }; is RustResult.Err -> {
            val err = matchVal.errValue()
            return Result.Result.Err(err)
        } }
    }) {
        null -> error(read, ErrorCode.EofWhileParsingString)
        else -> {
            val b = matchVal1
            RustResult.Ok(b)
        }
    }
}

internal fun <R, T> error(read: R, reason: ErrorCode): Result<T> where R : Read {
    val position = read.position()
    return RustResult.Err(Error.syntax(reason, position.line, position.column))
}

internal fun <R : Read> asStr(read: R, slice: List<UByte>): Result<String> = fromUtf8(slice).orElse({ error(read, ErrorCode.InvalidUnicodeCodePoint) })

/**
 * Parses a JSON escape sequence and appends it into the scratch space. Assumes
 * the previous byte read was a backslash.
 */
internal fun <R : Read> parseEscape(read: R, validate: Boolean, scratch: Vec<UByte, Global>): Result<Unit> {
    val ch =
        run {
            val matchVal = nextOrEof(read)
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    when (ch) {
        34u.toUByte() -> scratch.push(34u.toUByte())
        92u.toUByte() -> scratch.push(92u.toUByte())
        47u.toUByte() -> scratch.push(47u.toUByte())
        98u.toUByte() -> scratch.push(8u.toUByte())
        102u.toUByte() -> scratch.push(12u.toUByte())
        110u.toUByte() -> scratch.push(10u.toUByte())
        114u.toUByte() -> scratch.push(13u.toUByte())
        116u.toUByte() -> scratch.push(9u.toUByte())
        117u.toUByte() -> { return parseUnicodeEscape(read, validate, scratch) }
        else -> { return error(read, ErrorCode.InvalidEscape) }
    }
    return RustResult.Ok(Unit)
}

/**
 * Parses a JSON \u escape and appends it into the scratch space. Assumes `\u`
 * has just been read.
 */
internal fun <R : Read> parseUnicodeEscape(read: R, validate: Boolean, scratch: Vec<UByte, Global>): Result<Unit> {
    var n =
        run {
            val matchVal = read.decodeHexEscape()
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    // Non-BMP characters are encoded as a sequence of two hex escapes,
    // representing UTF-16 surrogates. If deserializing a utf-8 string the
    // surrogates are required to be paired, whereas deserializing a byte string
    // accepts lone surrogates.
    if (validate && n >= 0xDC00u.toUShort() && n <= 0xDFFFu.toUShort()) {
        // Note: This is actually a trailing surrogate.
        return error(read, ErrorCode.LoneLeadingSurrogateInHexEscape)
    }
    while (true) {
        if (n < 0xD800u.toUShort() || n > 0xDBFFu.toUShort()) {
            // Every u16 outside of the surrogate ranges is guaranteed to be a
            // legal char.
            pushWtf8Codepoint(n.toUInt(), scratch)
            return RustResult.Ok(Unit)
        }
        // n is a leading surrogate, we now expect a trailing surrogate.
        val n1 = n
        if (run {
            val matchVal1 = peekOrEof(read)
            when (matchVal1) { is RustResult.Ok -> {
                val value1 = matchVal1.okValue()
                value1
            }; is RustResult.Err -> {
                val err1 = matchVal1.errValue()
                return Result.Result.Err(err1)
            } }
        } == 92u.toUByte()) {
            read.discard()
        } else {
            return if (validate) {
                read.discard()
                error(read, ErrorCode.UnexpectedEndOfHexEscape)
            } else {
                pushWtf8Codepoint(n1.toUInt(), scratch)
                RustResult.Ok(Unit)
            }
        }
        if (run {
            val matchVal2 = peekOrEof(read)
            when (matchVal2) { is RustResult.Ok -> {
                val value2 = matchVal2.okValue()
                value2
            }; is RustResult.Err -> {
                val err2 = matchVal2.errValue()
                return Result.Result.Err(err2)
            } }
        } == 117u.toUByte()) {
            read.discard()
        } else {
            return if (validate) {
                read.discard()
                error(read, ErrorCode.UnexpectedEndOfHexEscape)
            } else {
                pushWtf8Codepoint(n1.toUInt(), scratch)
                // The \ prior to this byte started an escape sequence, so we
                // need to parse that now. This recursive call does not blow the
                // stack on malicious input because the escape is not \u, so it
                // will be handled by one of the easy nonrecursive cases.
                parseEscape(read, validate, scratch)
            }
        }
        val n2 =
            run {
                val matchVal3 = read.decodeHexEscape()
                when (matchVal3) { is RustResult.Ok -> {
                    val value3 = matchVal3.okValue()
                    value3
                }; is RustResult.Err -> {
                    val err3 = matchVal3.errValue()
                    return Result.Result.Err(err3)
                } }
            }
        if (n2 < 0xDC00u.toUShort() || n2 > 0xDFFFu.toUShort()) {
            if (validate) {
                return error(read, ErrorCode.LoneLeadingSurrogateInHexEscape)
            }
            pushWtf8Codepoint(n1.toUInt(), scratch)
            // If n2 is a leading surrogate, we need to restart.
            n = n2
            continue
        }
        // This value is in range U+10000..=U+10FFFF, which is always a valid
        // codepoint.
        val n3 = ((((n1 - 0xD800u.toUShort()).toUInt()) shl 10) or (n2 - 0xDC00u.toUShort()).toUInt()) + 0x10000u
        pushWtf8Codepoint(n3, scratch)
        return RustResult.Ok(Unit)
    }
}

/**
 * Adds a WTF-8 codepoint to the end of the buffer. This is a more efficient
 * implementation of String.push. The codepoint may be a surrogate.
 */
internal fun pushWtf8Codepoint(n: UInt, scratch: Vec<UByte, Global>) {
    if (n < 0x80u) {
        scratch.push(n.toUByte())
        return
    }
    scratch.reserve(4)
    // SAFETY: After the `reserve` call, `scratch` has at least 4 bytes of
    // allocated but uninitialized memory after its last initialized byte, which
    // is where `ptr` points. All reachable match arms write `encodedLen` bytes
    // to that region and update the length accordingly, and `encodedLen` is
    // always <= 4.
    run {
        val ptr = scratch.asMutPtr().add(scratch.len(), PrimitiveLayouts.U8)
        val encodedLen =
            when {
                n in 0u..0x7Fu -> kotlin.error("unreachable")
                n in 0x80u..0x7FFu -> {
                    ptr.write(((n shr 6) and 0x1Fu).toUByte() or 0xC0u.toUByte(), PrimitiveLayouts.U8)
                    2
                }
                n in 0x800u..0xFFFFu -> {
                    ptr.write(((n shr 12) and 0xFu).toUByte() or 0xE0u.toUByte(), PrimitiveLayouts.U8)
                    ptr.add(1, PrimitiveLayouts.U8).write(((n shr 6) and 0x3Fu).toUByte() or 0x80u.toUByte(), PrimitiveLayouts.U8)
                    3
                }
                n in 0x10000u..0x10FFFFu -> {
                    ptr.write(((n shr 18) and 0x7u).toUByte() or 0xF0u.toUByte(), PrimitiveLayouts.U8)
                    ptr.add(1, PrimitiveLayouts.U8).write(((n shr 12) and 0x3Fu).toUByte() or 0x80u.toUByte(), PrimitiveLayouts.U8)
                    ptr.add(2, PrimitiveLayouts.U8).write(((n shr 6) and 0x3Fu).toUByte() or 0x80u.toUByte(), PrimitiveLayouts.U8)
                    4
                }
                else -> kotlin.error("unreachable")
            }
        ptr.add((encodedLen - 1).toInt(), PrimitiveLayouts.U8).write((n and 0x3Fu).toUByte() or 0x80u.toUByte(), PrimitiveLayouts.U8)
        scratch.setLen(scratch.len() + encodedLen)
    }
}

/**
 * Parses a JSON escape sequence and discards the value. Assumes the previous
 * byte read was a backslash.
 */
internal fun <R> ignoreEscape(read: R): Result<Unit> where R : Read {
    val ch =
        run {
            val matchVal = nextOrEof(read)
            when (matchVal) { is RustResult.Ok -> {
                val value = matchVal.okValue()
                value
            }; is RustResult.Err -> {
                val err = matchVal.errValue()
                return Result.Result.Err(err)
            } }
        }
    when (ch) {
        34u.toUByte(), 92u.toUByte(), 47u.toUByte(), 98u.toUByte(), 102u.toUByte(), 110u.toUByte(), 114u.toUByte(), 116u.toUByte() -> {}
        117u.toUByte() -> {
            run {
                val matchVal1 = read.decodeHexEscape()
                when (matchVal1) { is RustResult.Ok -> {
                    val value1 = matchVal1.okValue()
                    value1
                }; is RustResult.Err -> {
                    val err1 = matchVal1.errValue()
                    return Result.Result.Err(err1)
                } }
            }
        }
        else -> {
            return error(read, ErrorCode.InvalidEscape)
        }
    }
    return RustResult.Ok(Unit)
}

internal fun decodeHexValSlow(value: UByte): UByte? =
    when (value) {
        in 48u.toUByte()..57u.toUByte() -> { (value - 48u.toUByte()).toUByte() }
        in 65u.toUByte()..70u.toUByte() -> { ((value - 65u.toUByte()).toUByte() + 10u.toUByte()).toUByte() }
        in 97u.toUByte()..102u.toUByte() -> ((value - 97u.toUByte()).toUByte() + 10u.toUByte()).toUByte()
        else -> null
    }

internal fun buildHexTable(shift: Int): ShortArray {
    val table = MutableList(256) { 0 }
    var ch = 0
    while (ch < 256) {
        table[ch] = when (val matchVal = decodeHexValSlow(ch.toUByte())) {
            null -> -1
            else -> {
                val value = matchVal
                ((value.toShort()).toInt() shl shift).toShort()
            }
        }
        ch += 1
    }
    return table
}

public var HEX0: ShortArray = buildHexTable(0)

public var HEX1: ShortArray = buildHexTable(4)

internal fun decodeFourHexDigits(a: UByte, b: UByte, c: UByte, d: UByte): UShort? {
    val a1 = HEX1[a.toInt()].toInt()
    val b1 = HEX0[b.toInt()].toInt()
    val c1 = HEX1[c.toInt()].toInt()
    val d1 = HEX0[d.toInt()].toInt()
    val codepoint = ((a1 or b1) shl 8) or c1 or d1
    // A single sign bit check.
    return if (codepoint >= 0) {
        codepoint.toUShort()
    } else {
        null
    }
}
