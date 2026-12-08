// port-lint: source io/core.rs
package io.github.kotlinmania.serdejson.io.core

import io.github.kotlinmania.rustlang.alloc.alloc.Global
import io.github.kotlinmania.rustlang.alloc.vec.Vec
import io.github.kotlinmania.rustlang.core.result.Result as RustResult

// Reimplements core logic and types from `std.io` in an `alloc`-friendly
// fashion.

public sealed class ErrorKind {
    public data object Other : ErrorKind()

    private fun kmDiscriminant(): Int =
        when (this) {
        Other -> 0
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

// I/O errors can never occur in no-std mode. All our no-std I/O implementations
// are infallible.
public open class Error {
    public open fun fmt(formatter: StringBuilder): io.github.kotlinmania.rustlang.core.result.Result<Unit, io.github.kotlinmania.rustlang.core.fmt.Error> {
        error("unreachable")
    }

    public companion object {
        public fun new(kind: ErrorKind, error: String): Error = Error()
    }
}

public typealias Result<T> = io.github.kotlinmania.rustlang.core.result.Result<T, Error>

public interface Write {
    public fun write(buf: List<UByte>): Result<Int>

    public fun writeAll(buf: List<UByte>): Result<Unit> {
        // All our Write impls in noStd mode always write the whole buffer in
        // one call infallibly.
        val result = this.write(buf)
        check(result.isOk())
        check(result.unwrapOr(0) == buf.size)
        return RustResult.Ok<Unit, Error>(Unit)
    }

    public fun flush(): Result<Unit>
}

public fun Vec<UByte, Global>.write(buf: List<UByte>): Result<Int> {
    this.extendFromSlice(buf)
    return RustResult.Ok<Int, Error>(buf.size)
}

public fun Vec<UByte, Global>.writeAll(buf: List<UByte>): Result<Unit> {
    this.extendFromSlice(buf)
    return RustResult.Ok<Unit, Error>(Unit)
}

public fun Vec<UByte, Global>.flush(): Result<Unit> = RustResult.Ok<Unit, Error>(Unit)
