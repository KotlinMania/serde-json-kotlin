// port-lint: tests tests/stream.rs
package io.github.kotlinmania.serdejson

import io.github.kotlinmania.serde.SerdeResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class StreamTest {
    private fun nextOrNull(stream: StreamDeserializer<Value>): SerdeResult<Value>? =
        if (stream.hasNext()) stream.next() else null

    private fun testStream(data: String, block: (StreamDeserializer<Value>) -> Unit) {
        val stream = streamDeserializer(data, ValueDeserialize)
        assertEquals(0, stream.byteOffset())
        block(stream)
    }

    @Test
    fun testJsonStreamNewlines() {
        val data = "{\"x\":39} {\"x\":40}{\"x\":41}\n{\"x\":42}"

        testStream(data) { stream ->
            assertEquals(Value.Number(JsonNumber.from(39)), nextOrNull(stream)!!.getOrThrow()["x"])
            assertEquals(8, stream.byteOffset())

            assertEquals(Value.Number(JsonNumber.from(40)), nextOrNull(stream)!!.getOrThrow()["x"])
            assertEquals(17, stream.byteOffset())

            assertEquals(Value.Number(JsonNumber.from(41)), nextOrNull(stream)!!.getOrThrow()["x"])
            assertEquals(25, stream.byteOffset())

            assertEquals(Value.Number(JsonNumber.from(42)), nextOrNull(stream)!!.getOrThrow()["x"])
            assertEquals(34, stream.byteOffset())

            assertEquals(null, nextOrNull(stream))
            assertEquals(34, stream.byteOffset())
        }
    }

    @Test
    fun testJsonStreamTrailingWhitespaces() {
        val data = "{\"x\":42} \t\n"

        testStream(data) { stream ->
            assertEquals(Value.Number(JsonNumber.from(42)), nextOrNull(stream)!!.getOrThrow()["x"])
            assertEquals(8, stream.byteOffset())

            assertEquals(null, nextOrNull(stream))
            assertEquals(11, stream.byteOffset())
        }
    }

    @Test
    fun testJsonStreamTruncated() {
        val data = "{\"x\":40}\n{\"x\":"

        testStream(data) { stream ->
            assertEquals(Value.Number(JsonNumber.from(40)), nextOrNull(stream)!!.getOrThrow()["x"])
            assertEquals(8, stream.byteOffset())

            val err = nextOrNull(stream)!!.exceptionOrNull()!!
            assertTrue(err.message.startsWith("EOF while parsing"), "Unexpected error: ${err.message}")
            assertEquals(9, stream.byteOffset())
        }
    }

    @Test
    fun testJsonStreamTruncatedDecimal() {
        val data = "{\"x\":4."

        testStream(data) { stream ->
            val err = nextOrNull(stream)!!.exceptionOrNull()!!
            assertTrue(err.message.startsWith("EOF while parsing"), "Unexpected error: ${err.message}")
            assertEquals(0, stream.byteOffset())
        }
    }

    @Test
    fun testJsonStreamTruncatedNegative() {
        val data = "{\"x\":-"

        testStream(data) { stream ->
            val err = nextOrNull(stream)!!.exceptionOrNull()!!
            assertTrue(err.message.startsWith("EOF while parsing"), "Unexpected error: ${err.message}")
            assertEquals(0, stream.byteOffset())
        }
    }

    @Test
    fun testJsonStreamTruncatedExponent() {
        val data = "{\"x\":4e"

        testStream(data) { stream ->
            val err = nextOrNull(stream)!!.exceptionOrNull()!!
            assertTrue(err.message.startsWith("EOF while parsing"), "Unexpected error: ${err.message}")
            assertEquals(0, stream.byteOffset())
        }
    }

    @Test
    fun testJsonStreamEmpty() {
        val data = ""

        testStream(data) { stream ->
            assertEquals(null, nextOrNull(stream))
            assertEquals(0, stream.byteOffset())
        }
    }

    @Test
    fun testJsonStreamPrimitive() {
        val data = "{} true{}1[]\nfalse\"hey\"2 "

        testStream(data) { stream ->
            assertEquals(Value.Object(JsonMap()), nextOrNull(stream)!!.getOrThrow())
            assertEquals(2, stream.byteOffset())

            assertEquals(Value.Bool(true), nextOrNull(stream)!!.getOrThrow())
            assertEquals(7, stream.byteOffset())

            assertEquals(Value.Object(JsonMap()), nextOrNull(stream)!!.getOrThrow())
            assertEquals(9, stream.byteOffset())

            assertEquals(Value.Number(JsonNumber.from(1)), nextOrNull(stream)!!.getOrThrow())
            assertEquals(10, stream.byteOffset())

            assertEquals(Value.Array(emptyList()), nextOrNull(stream)!!.getOrThrow())
            assertEquals(12, stream.byteOffset())

            assertEquals(Value.Bool(false), nextOrNull(stream)!!.getOrThrow())
            assertEquals(18, stream.byteOffset())

            assertEquals(Value.Str("hey"), nextOrNull(stream)!!.getOrThrow())
            assertEquals(23, stream.byteOffset())

            assertEquals(Value.Number(JsonNumber.from(2)), nextOrNull(stream)!!.getOrThrow())
            assertEquals(24, stream.byteOffset())

            assertEquals(null, nextOrNull(stream))
            assertEquals(25, stream.byteOffset())
        }
    }

    @Test
    fun testJsonStreamInvalidLiteral() {
        val data = "truefalse"

        testStream(data) { stream ->
            val err = nextOrNull(stream)!!.exceptionOrNull()!!
            assertEquals("trailing characters at line 1 column 5", err.message)
        }
    }

    @Test
    fun testJsonStreamInvalidNumber() {
        val data = "1true"

        testStream(data) { stream ->
            val err = nextOrNull(stream)!!.exceptionOrNull()!!
            assertEquals("trailing characters at line 1 column 2", err.message)
        }
    }

    @Test
    fun testError() {
        val data = "true wrong false"

        testStream(data) { stream ->
            assertEquals(Value.Bool(true), nextOrNull(stream)!!.getOrThrow())
            assertTrue(nextOrNull(stream)!!.isFailure)
            assertFalse(stream.hasNext())
        }
    }
}
