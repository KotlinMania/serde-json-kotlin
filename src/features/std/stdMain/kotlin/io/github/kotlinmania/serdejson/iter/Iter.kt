// port-lint: source iter.rs
package io.github.kotlinmania.serdejson.iter

import io.github.kotlinmania.rustlang.core.result.Result

public open class LineColIterator<I>(
    public var iter: I,
    /**
     * Index of the current line. Characters in the first line of the input
     * (before the first newline character) are in line 1.
     */
    internal var line: Int,
    /**
     * Index of the current column. The first character in the input and any
     * characters immediately following a newline character are in column 1.
     * The column is 0 immediately after a newline character has been read.
     */
    internal var col: Int,
    /**
     * Byte offset of the start of the current line. This is the sum of lengths
     * of all previous lines. Keeping track of things this way allows efficient
     * computation of the current line, column, and byte offset while only
     * updating one of the counters in `next()` in the common case.
     */
    public var startOfLine: Int,
) : Iterable<io.github.kotlinmania.serdejson.error.Result<UByte>> {
    override fun iterator(): Iterator<io.github.kotlinmania.serdejson.error.Result<UByte>> = object : AbstractIterator<io.github.kotlinmania.serdejson.error.Result<UByte>>() {
        override fun computeNext() {
            when (val v = this@LineColIterator.next()) {
                null -> done()
                else -> setNext(v)
            }
        }
    }

    public open fun line(): Int = this.line

    public open fun col(): Int = this.col

    public open fun byteOffset(): Int = this.startOfLine + this.col

    public open fun next(): io.github.kotlinmania.serdejson.error.Result<UByte>? =
        run {
            val matchVal = if (this.iter.hasNext()) this.iter.next() else null
            when {
                matchVal == null -> null
                matchVal != null && matchVal is Result.Ok && matchVal.okValue() == 10u.toUByte() -> {
                    this.startOfLine += this.col + 1
                    this.line += 1
                    this.col = 0
                    Result.Ok(10u.toUByte())
                }
                matchVal != null && matchVal is Result.Ok -> {
                    val c = matchVal.okValue()
                    this.col += 1
                    Result.Ok(c)
                }
                else -> {
                    val e = matchVal.errValue()
                    Result.Err(e)
                }
            }
        }

    public companion object {
        public fun <I> new(iter: I): LineColIterator<I> where I : Iterator<io.github.kotlinmania.serdejson.error.Result<UByte>> = LineColIterator(iter = iter, line = 1, col = 0, startOfLine = 0)
    }
}
