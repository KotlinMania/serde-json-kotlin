// port-lint: source error.rs
package io.github.kotlinmania.serdejson.error

import io.github.kotlinmania.rustlang.alloc.string.RustAllocString
import io.github.kotlinmania.rustlang.core.mem.get
import io.github.kotlinmania.rustlang.core.slice.len
import io.github.kotlinmania.rustlang.core.str.fromStr
import io.github.kotlinmania.rustlang.core.str.len
import io.github.kotlinmania.serdecore.de.Expected
import io.github.kotlinmania.serdecore.de.StdError
import io.github.kotlinmania.serdecore.de.Unexpected
import io.github.kotlinmania.zmij.Buffer
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

// When serializing or deserializing JSON goes wrong.

/**
 * This type represents all possible errors that can occur when serializing or
 * deserializing JSON data.
 */
public open class Error(
    /**
     * This `Holder` allows us to keep the size of `Error` as small as possible. A
     * larger `Error` type was substantially slower due to all the functions
     * that pass around `Result<T, Error>`.
     */
    public var err: ErrorImpl,
) : StdError, io.github.kotlinmania.serdecore.de.Error, io.github.kotlinmania.serdecore.ser.Error {
    /**
     * One-based line number at which the error was detected.
     *
     * Characters in the first line of the input (before the first newline
     * character) are in line 1.
     */
    public open fun line(): Int = this.err.line

    /**
     * One-based column number at which the error was detected.
     *
     * The first character in the input and any characters immediately
     * following a newline character are in column 1.
     *
     * Note that errors may occur in column 0, for example if a read from an
     * I/O stream fails immediately following a previously read newline
     * character.
     */
    public open fun column(): Int = this.err.column

    /**
     * Categorizes the cause of this error.
     *
     * - `Category.Io` - failure to read or write bytes on an I/O stream
     * - `Category.Syntax` - input that is not syntactically valid JSON
     * - `Category.Data` - input data that is semantically incorrect
     * - `Category.Eof` - unexpected end of the input data
     */
    public open fun classify(): Category =
        when (this.err.code) {
            is ErrorCode.Message -> Category.Data
            is ErrorCode.Io -> Category.Io
            ErrorCode.EofWhileParsingList, ErrorCode.EofWhileParsingObject, ErrorCode.EofWhileParsingString, ErrorCode.EofWhileParsingValue -> Category.Eof
            ErrorCode.ExpectedColon, ErrorCode.ExpectedListCommaOrEnd, ErrorCode.ExpectedObjectCommaOrEnd, ErrorCode.ExpectedSomeIdent, ErrorCode.ExpectedSomeValue, ErrorCode.ExpectedDoubleQuote, ErrorCode.InvalidEscape, ErrorCode.InvalidNumber, ErrorCode.NumberOutOfRange, ErrorCode.InvalidUnicodeCodePoint, ErrorCode.ControlCharacterWhileParsingString, ErrorCode.KeyMustBeAString, ErrorCode.ExpectedNumericKey, ErrorCode.FloatKeyMustBeFinite, ErrorCode.LoneLeadingSurrogateInHexEscape, ErrorCode.TrailingComma, ErrorCode.TrailingCharacters, ErrorCode.UnexpectedEndOfHexEscape, ErrorCode.RecursionLimitExceeded -> Category.Syntax
        }

    /**
     * Returns true if this error was caused by a failure to read or write
     * bytes on an I/O stream.
     */
    public open fun isIo(): Boolean = this.classify() == Category.Io

    /**
     * Returns true if this error was caused by input that was not
     * syntactically valid JSON.
     */
    public open fun isSyntax(): Boolean = this.classify() == Category.Syntax

    /**
     * Returns true if this error was caused by input data that was
     * semantically incorrect.
     *
     * For example, JSON containing a number is semantically incorrect when the
     * type being deserialized into holds a String.
     */
    public open fun isData(): Boolean = this.classify() == Category.Data

    /**
     * Returns true if this error was caused by prematurely reaching the end of
     * the input data.
     *
     * Callers that process streaming input may be interested in retrying the
     * deserialization once more data is available.
     */
    public open fun isEof(): Boolean = this.classify() == Category.Eof

    public open fun fixPosition(f: (ErrorCode) -> Error): Error =
        if (this.err.line == 0) {
            f(this.err.code)
        } else {}

    public open fun fmt(f: StringBuilder): io.github.kotlinmania.rustlang.core.result.Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { f.append((this.err).toString()); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    // Remove two layers of verbosity from the debug representation. Humans often
    // end up seeing this representation because it is what unwrap() shows.
    public open fun fmtDebug(f: StringBuilder): io.github.kotlinmania.rustlang.core.result.Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> = run { f.append("Error(${this.err.code.toString()}, line: ${this.err.line}, column: ${this.err.column})"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }

    public companion object {
        public fun syntax(code: ErrorCode, line: Int, column: Int): Error = Error(err = ErrorImpl(code = code, line = line, column = column))

        // Not public API. Should be pub(crate).
        //
        // Update `eagerJson` crate when this function changes.
        public fun io(error: Error): Error = Error(err = ErrorImpl(code = ErrorCode.Io(error), line = 0, column = 0))

        public fun <T> custom(msg: T): Error = makeError(msg.toString())

        public fun invalidType(unexp: Unexpected, exp: Expected): Error = Error.custom("invalid type: ${JsonUnexpected(unexp)}, expected $exp")

        public fun invalidValue(unexp: Unexpected, exp: Expected): Error = Error.custom("invalid value: ${JsonUnexpected(unexp)}, expected $exp")

        public fun <T> customError(msg: T): Error = makeError(msg.toString())
    }
}

/**
 * Alias for a `Result` with the error type `serdeJson.Error`.
 */
public typealias Result<T> = io.github.kotlinmania.rustlang.core.result.Result<T, Error>

/**
 * Categorizes the cause of a `serdeJson.Error`.
 */
public sealed class Category {
    /**
     * The error was caused by a failure to read or write bytes on an I/O
     * stream.
     */
    public data object Io : Category()
    /**
     * The error was caused by input that was not syntactically valid JSON.
     */
    public data object Syntax : Category()
    /**
     * The error was caused by input data that was semantically incorrect.
     *
     * For example, JSON containing a number is semantically incorrect when the
     * type being deserialized into holds a String.
     */
    public data object Data : Category()
    /**
     * The error was caused by prematurely reaching the end of the input data.
     *
     * Callers that process streaming input may be interested in retrying the
     * deserialization once more data is available.
     */
    public data object Eof : Category()

    public fun rustEquals(other: Category): Boolean = this == other

    private fun kmDiscriminant(): Int =
        when (this) {
        Io -> 0
        Syntax -> 1
        Data -> 2
        Eof -> 3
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

public open class ErrorImpl(
    public var code: ErrorCode,
    public var line: Int,
    public var column: Int,
) {
    public open fun fmt(f: StringBuilder): io.github.kotlinmania.rustlang.core.result.Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> =
        if (this.line == 0) {
            run { f.append((this.code).toString()); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
        } else {
            run { f.append("${this.code} at line ${this.line} column ${this.column}"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
        }

    public companion object
}

public sealed class ErrorCode {
    /**
     * Catchall for syntax error messages
     */
    public data class Message(public var value: String) : ErrorCode()
    /**
     * Some I/O error occurred while serializing or deserializing.
     */
    public data class Io(public var value: Error) : ErrorCode()
    /**
     * EOF while parsing a list.
     */
    public data object EofWhileParsingList : ErrorCode()
    /**
     * EOF while parsing an object.
     */
    public data object EofWhileParsingObject : ErrorCode()
    /**
     * EOF while parsing a string.
     */
    public data object EofWhileParsingString : ErrorCode()
    /**
     * EOF while parsing a JSON value.
     */
    public data object EofWhileParsingValue : ErrorCode()
    /**
     * Expected this character to be a `':'`.
     */
    public data object ExpectedColon : ErrorCode()
    /**
     * Expected this character to be either a `','` or a `']'`.
     */
    public data object ExpectedListCommaOrEnd : ErrorCode()
    /**
     * Expected this character to be either a `','` or a `')'`.
     */
    public data object ExpectedObjectCommaOrEnd : ErrorCode()
    /**
     * Expected to parse either a `true`, `false`, or a `null`.
     */
    public data object ExpectedSomeIdent : ErrorCode()
    /**
     * Expected this character to start a JSON value.
     */
    public data object ExpectedSomeValue : ErrorCode()
    /**
     * Expected this character to be a `"`.
     */
    public data object ExpectedDoubleQuote : ErrorCode()
    /**
     * Invalid hex escape code.
     */
    public data object InvalidEscape : ErrorCode()
    /**
     * Invalid number.
     */
    public data object InvalidNumber : ErrorCode()
    /**
     * Number is bigger than the maximum value of its type.
     */
    public data object NumberOutOfRange : ErrorCode()
    /**
     * Invalid unicode code point.
     */
    public data object InvalidUnicodeCodePoint : ErrorCode()
    /**
     * Control character found while parsing a string.
     */
    public data object ControlCharacterWhileParsingString : ErrorCode()
    /**
     * Object key is not a string.
     */
    public data object KeyMustBeAString : ErrorCode()
    /**
     * Contents of key were supposed to be a number.
     */
    public data object ExpectedNumericKey : ErrorCode()
    /**
     * Object key is a non-finite float value.
     */
    public data object FloatKeyMustBeFinite : ErrorCode()
    /**
     * Lone leading surrogate in hex escape.
     */
    public data object LoneLeadingSurrogateInHexEscape : ErrorCode()
    /**
     * JSON has a comma after the last value in an array or map.
     */
    public data object TrailingComma : ErrorCode()
    /**
     * JSON has non-whitespace trailing characters after the value.
     */
    public data object TrailingCharacters : ErrorCode()
    /**
     * Unexpected end of hex escape.
     */
    public data object UnexpectedEndOfHexEscape : ErrorCode()
    /**
     * Encountered nesting of JSON maps and arrays more than 128 layers deep.
     */
    public data object RecursionLimitExceeded : ErrorCode()

    public open fun fmt(f: StringBuilder): io.github.kotlinmania.rustlang.core.result.Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> =
        when (this) {
            is ErrorCode.Message -> {
                val (msg) = this
                run { f.append(msg); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            is ErrorCode.Io -> {
                val (err) = this
                run { f.append((err).toString()); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            ErrorCode.EofWhileParsingList -> run { f.append("EOF while parsing a list"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.EofWhileParsingObject -> run { f.append("EOF while parsing an object"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.EofWhileParsingString -> run { f.append("EOF while parsing a string"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.EofWhileParsingValue -> run { f.append("EOF while parsing a value"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.ExpectedColon -> run { f.append("expected `:`"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.ExpectedListCommaOrEnd -> run { f.append("expected `,` or `]`"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.ExpectedObjectCommaOrEnd -> run { f.append("expected `,` or `}`"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.ExpectedSomeIdent -> run { f.append("expected ident"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.ExpectedSomeValue -> run { f.append("expected value"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.ExpectedDoubleQuote -> run { f.append("expected `\"`"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.InvalidEscape -> run { f.append("invalid escape"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.InvalidNumber -> run { f.append("invalid number"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.NumberOutOfRange -> run { f.append("number out of range"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.InvalidUnicodeCodePoint -> run { f.append("invalid unicode code point"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.ControlCharacterWhileParsingString -> {
                run { f.append("control character (\\u0000-\\u001F) found while parsing a string"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            ErrorCode.KeyMustBeAString -> run { f.append("key must be a string"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.ExpectedNumericKey -> {
                run { f.append("invalid value: expected key to be a number in quotes"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            ErrorCode.FloatKeyMustBeFinite -> {
                run { f.append("float key must be finite (got NaN or +/-inf)"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            ErrorCode.LoneLeadingSurrogateInHexEscape -> {
                run { f.append("lone leading surrogate in hex escape"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            ErrorCode.TrailingComma -> run { f.append("trailing comma"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.TrailingCharacters -> run { f.append("trailing characters"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.UnexpectedEndOfHexEscape -> run { f.append("unexpected end of hex escape"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            ErrorCode.RecursionLimitExceeded -> run { f.append("recursion limit exceeded"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
        }
}

public open class JsonUnexpected(
    public var value: Unexpected,
) {
    public var field0: Unexpected
        get() = value
        set(v) {
            value = v
        }

    public open fun fmt(formatter: StringBuilder): io.github.kotlinmania.rustlang.core.result.Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> =
        when (val matchVal = this.value) {
            Unexpected.Unit -> run { formatter.append("null"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            is Unexpected.Float -> {
                val (value) = matchVal
                run { formatter.append("floating point `${Buffer.new().format(value)}`"); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
            else -> {
                val unexp = matchVal
                run { formatter.append((unexp).toString()); RustResult.Ok<Unit, io.github.kotlinmania.rustlang.core.fmt.Error>(Unit) }
            }
        }

    public companion object
}

// Parse our own error message that looks like "() at line () column ()" to work
// around erased-serde round-tripping the error through de.Error.custom.
internal fun makeError(msg: RustAllocString): Error {
    val (line, column) = (parseLineCol(msg) ?: Pair(0, 0))
    return Error(err = ErrorImpl(code = ErrorCode.Message(msg.intoBoxedStr()), line = line, column = column))
}

internal fun parseLineCol(msg: RustAllocString): Pair<Int, Int>? {
    val startOfSuffix =
        when (val matchVal = msg.rfind(" at line ")) {
            null -> { return null }
            else -> {
                val index = matchVal
                index
            }
        }
    // Find start and end of line number.
    val startOfLine = startOfSuffix + (" at line ").length
    var endOfLine = startOfLine
    while (startsWithDigit(msg[endOfLine until msg.size])) {
        endOfLine += 1
    }
    if (!msg[endOfLine until msg.size].startsWith(" column ")) {
        return null
    }
    // Find start and end of column number.
    val startOfColumn = endOfLine + (" column ").length
    var endOfColumn = startOfColumn
    while (startsWithDigit(msg[endOfColumn until msg.size])) {
        endOfColumn += 1
    }
    if (endOfColumn < msg.len()) {
        return null
    }
    // Parse numbers.
    val line1 =
        run {
            val matchVal1 = Int.fromStr(msg[startOfLine until endOfLine])
            when (matchVal1) { is RustResult.Ok -> {
                val line = matchVal1.okValue()
                line
            }; is RustResult.Err -> {
                return null
            } }
        }
    val column1 =
        run {
            val matchVal2 = Int.fromStr(msg[startOfColumn until endOfColumn])
            when (matchVal2) { is RustResult.Ok -> {
                val column = matchVal2.okValue()
                column
            }; is RustResult.Err -> {
                return null
            } }
        }
    msg.truncate(startOfSuffix)
    return Pair(line1, column1)
}

internal fun startsWithDigit(slice: String): Boolean =
    when (val matchVal = slice.encodeToByteArray().map { it.toUByte() }.first()) {
        null -> false
        else -> {
            val byte = matchVal
            byte >= 48u.toUByte() && byte <= 57u.toUByte()
        }
    }
